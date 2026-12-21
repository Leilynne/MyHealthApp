package com.example.myhealth.ui.activity

import com.example.myhealth.ui.diary.CatalogSession

import androidx.lifecycle.SavedStateHandle
import java.io.Closeable
import kotlin.coroutines.Continuation
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test

class ExerciseCatalogViewModelTest {
    private class Session : CatalogSession {
        var id: String? = "A"
        override fun currentId() = id
        override val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 10)
        fun change(id: String?) { this.id = id; changes.tryEmit(Unit) }
    }
    private data class Request(val query: String, val page: Int, val account: String,
        val continuation: Continuation<ExerciseCatalogRepository.Page>) {
        fun success(total: Int = 61, name: String = query) {
            continuation.resume(ExerciseCatalogRepository.Page(listOf(ExerciseCatalogRepository.Item(42, name, "description")), page, total))
        }
        fun empty(total: Int) { continuation.resume(ExerciseCatalogRepository.Page(emptyList(), page, total)) }
        fun fail() { continuation.resumeWithException(ExerciseCatalogRepository.Failure.Http(503)) }
    }
    private class Fixture(saved: SavedStateHandle = SavedStateHandle(), val session: Session = Session()) : Closeable {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val requests = Channel<Request>(Channel.UNLIMITED)
        val model = ExerciseCatalogViewModel(saved, session, { query, page, account ->
            // Deliberately ignores cancellation: late completions still must not alter state.
            suspendCoroutine { requests.trySend(Request(query, page, account, it)) }
        }, scope)
        suspend fun request() = withTimeout(3000) { requests.receive() }
        override fun close() { scope.cancel() }
    }

    @Test fun searchDebouncesAndDiscardsStaleResponses() = runBlocking {
        Fixture().use { f ->
            val initial = f.request()
            f.model.setQuery("old")
            val old = f.request()
            f.model.setQuery("discard")
            f.model.setQuery("new")
            val fresh = f.request()
            assertEquals("new", fresh.query)
            fresh.success(name = "latest")
            old.success(name = "obsolete")
            initial.success(name = "initial")
            assertEquals("latest", f.model.state.value.items.single().name)
            assertFalse(f.model.state.value.loading)
            assertTrue(f.requests.tryReceive().isFailure)
        }
    }

    @Test fun pagesRetryAndRefreshPreserveQuery() = runBlocking {
        Fixture().use { f ->
            f.request().success()
            f.model.setQuery("rice")
            f.request().success()
            f.model.next()
            val second = f.request()
            assertEquals(2, second.page)
            assertEquals("rice", second.query)
            f.model.next() // A second click while loading cannot advance again.
            assertTrue(f.requests.tryReceive().isFailure)
            second.fail()
            assertTrue(f.model.state.value.error is ExerciseCatalogRepository.Failure.Http)
            f.model.retry()
            val retry = f.request()
            assertEquals(2, retry.page)
            retry.success()
            assertNull(f.model.state.value.error)
            f.model.previous()
            assertEquals(1, f.request().also { it.success() }.page)
            f.model.next()
            f.request().success()
            f.model.refresh()
            assertEquals(2, f.request().also { it.success() }.page)
        }
    }

    @Test fun emptyLastPageMovesBackAndKeepsFilters() = runBlocking {
        Fixture().use { f ->
            f.request().success()
            f.model.next()
            f.request().empty(30)
            val fallback = f.request()
            assertEquals(1, fallback.page)
            fallback.success(total = 30)
            assertEquals(1, f.model.state.value.page)
            assertFalse(f.model.state.value.hasNext)
        }
    }

    @Test fun savedQueryAndPageRestoreForSameSession() = runBlocking {
        val saved = SavedStateHandle()
        Fixture(saved).use { f ->
            f.request().success()
            f.model.setQuery("rice")
            f.request().success()
            f.model.next()
            f.request().success()
            assertEquals("rice", saved.get<String>("query"))
            assertEquals(2, saved.get<Int>("page"))
        }
        val restored = SavedStateHandle(saved.keys().associateWith { saved.get<Any?>(it) })
        Fixture(restored).use { f ->
            val request = f.request()
            assertEquals("rice", request.query)
            assertEquals(2, request.page)
            request.success()
        }
    }

    @Test fun accountChangeClearsRowsAndRejectsLateResult() = runBlocking {
        Fixture().use { f ->
            f.request().success(name = "private A")
            f.model.next()
            val old = f.request()
            f.session.change("B")
            assertTrue(f.model.state.value.items.isEmpty())
            assertEquals("", f.model.state.value.query)
            val fresh = f.request()
            assertEquals("B", fresh.account)
            assertEquals(1, fresh.page)
            fresh.success(name = "private B")
            old.fail()
            assertEquals("private B", f.model.state.value.items.single().name)
            assertNull(f.model.state.value.error)
        }
    }

    @Test fun logoutRejectsResponseEvenBeforeObserverNotification() = runBlocking {
        Fixture().use { f ->
            val old = f.request()
            f.session.id = null // No emitted notification yet.
            old.success(name = "private")
            assertNull(f.model.state.value.sessionId)
            assertTrue(f.model.state.value.items.isEmpty())
            assertFalse(f.model.state.value.loading)
            f.model.retry()
            f.model.next()
            assertTrue(f.requests.tryReceive().isFailure)
        }
    }

    @Test fun tokenRefreshWithSameIdentityDoesNotRestartSearch() = runBlocking {
        Fixture().use { f ->
            val request = f.request()
            f.session.change("A")
            assertTrue(f.requests.tryReceive().isFailure)
            request.success()
            assertEquals("A", f.model.state.value.sessionId)
        }
    }

    @Test fun restoredStateFromAnotherAccountIsDiscarded() = runBlocking {
        Fixture(SavedStateHandle(mapOf("session" to "old", "query" to "private", "page" to 5))).use { f ->
            val request = f.request()
            assertEquals("", request.query)
            assertEquals(1, request.page)
            request.success()
        }
    }

    @Test fun scopeCancellationPreventsLateCompletion() = runBlocking {
        Fixture().use { f ->
            val request = f.request()
            val before = f.model.state.value
            f.close()
            request.success(name = "late")
            assertEquals(before, f.model.state.value)
        }
    }
    @Test fun navigationRejectsStaleRowsAndPreviousAccount(): Unit = runBlocking {
        Fixture().use { f ->
            f.request().success()
            assertTrue(f.model.canOpenItem(42, "A"))
            assertFalse(f.model.canOpenItem(999, "A"))
            f.model.setQuery("new")
            assertFalse(f.model.canOpenItem(42, "A"))
            f.request().success()
            f.session.change("B")
            f.request().success()
            assertFalse(f.model.canOpenItem(42, "A"))
            assertFalse(f.model.canCreate("A"))
            assertTrue(f.model.canOpenItem(42, "B"))
            f.session.id = null
            assertFalse(f.model.canCreate("B"))
        }
    }
    @Test fun accountChangeDuringDebounceDoesNotSendOldSearch(): Unit = runBlocking {
        Fixture().use { f ->
            f.request().success()
            f.model.setQuery("private")
            f.session.change("B")
            val newAccount = f.request()
            assertEquals("B", newAccount.account); assertEquals("", newAccount.query)
            newAccount.success()
            f.model.setQuery("new")
            val next = f.request()
            assertEquals("new", next.query); assertEquals("B", next.account)
            next.success()
            assertTrue(f.requests.tryReceive().isFailure)
        }
    }

}
