package com.example.myhealth.ui.profile

import com.example.myhealth.ui.diary.CatalogSession
import java.io.Closeable
import java.time.LocalDate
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

class ProfileViewModelTest {
    private class Session : CatalogSession {
        var id: String? = "A"
        override fun currentId() = id
        override val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 10)
        fun change(value: String?) { id = value; changes.tryEmit(Unit) }
    }
    private data class Load(val owner: String, val continuation: Continuation<ProfileSource.Profile>) {
        fun success(name: String = owner) = continuation.resume(ProfileSource.Profile(name, "$owner@example.com", LocalDate.of(2000, 2, 29), 180, 72.5))
        fun fail() = continuation.resumeWithException(ProfileRepository.Failure.Http(503))
    }
    private class Fixture(val session: Session = Session()) : Closeable {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val loads = Channel<Load>(Channel.UNLIMITED)
        val model = ProfileViewModel(session, object : ProfileSource {
            override suspend fun load(session: String): ProfileSource.Profile = suspendCoroutine { loads.trySend(Load(session, it)) }
        }, scope)
        suspend fun load() = withTimeout(2000) { loads.receive() }
        override fun close() { scope.cancel() }
    }
    @Test fun initialReadBlocksEditingAndRetryDoesNotDuplicatePendingRequest(): Unit = runBlocking {
        Fixture().use { f ->
            val pending = f.load(); assertTrue(f.model.state.value.loading); assertFalse(f.model.state.value.canEdit)
            f.model.retry(); assertTrue(f.loads.tryReceive().isFailure)
            pending.success(); assertTrue(f.model.state.value.canEdit); assertEquals("A", f.model.state.value.profile!!.name)
        }
    }
    @Test fun retryAfterFailureAndRefreshOnReturnUseLatestResultAndKeepSameAccountDisplay(): Unit = runBlocking {
        Fixture().use { f ->
            f.load().fail(); assertNotNull(f.model.state.value.error); assertFalse(f.model.state.value.loading)
            f.model.retry(); f.load().success("before")
            f.model.refresh(); val old = f.load()
            assertEquals("before", f.model.state.value.profile!!.name); assertFalse(f.model.state.value.canEdit)
            f.model.refresh(); val fresh = f.load(); fresh.success("after"); old.fail()
            assertEquals("after", f.model.state.value.profile!!.name); assertNull(f.model.state.value.error)
        }
    }
    @Test fun failureAfterRefreshKeepsSameAccountTextButDisablesEdit(): Unit = runBlocking {
        Fixture().use { f ->
            f.load().success(); f.model.refresh(); f.load().fail()
            assertEquals("A", f.model.state.value.profile!!.name)
            assertFalse(f.model.authorize("A", editing = true)); assertTrue(f.model.authorize("A"))
        }
    }
    @Test fun sessionSwitchClearsSensitiveDataAndRejectsLateSuccessAndFailure(): Unit = runBlocking {
        Fixture().use { f ->
            f.load().success(); f.model.refresh(); val old = f.load()
            f.session.change("B"); val next = f.load(); assertEquals("B", next.owner)
            assertNull(f.model.state.value.profile); assertFalse(f.model.state.value.canEdit)
            next.success(); old.success()
            assertEquals("B", f.model.state.value.profile!!.name)
            f.model.refresh(); val oldB = f.load(); f.session.change("C"); f.load().success(); oldB.fail()
            assertEquals("C", f.model.state.value.profile!!.name); assertNull(f.model.state.value.error)
        }
    }
    @Test fun actionsCheckOwnerEvenWithoutSessionNotification(): Unit = runBlocking {
        Fixture().use { f ->
            f.load().success(); f.session.id = "B"
            assertFalse(f.model.authorize("A", editing = true)); assertFalse(f.model.authorize("A"))
            assertNull(f.model.state.value.profile); f.load().success()
            assertTrue(f.model.authorize("B", editing = true))
        }
    }
    @Test fun logoutClearsDataAndTokenRefreshDoesNotReadAgain(): Unit = runBlocking {
        Fixture().use { f ->
            f.load().success(); f.session.change("A"); assertTrue(f.loads.tryReceive().isFailure)
            f.session.change(null); assertNull(f.model.state.value.profile); assertNull(f.model.state.value.sessionId)
            f.model.retry(); f.model.refresh(); assertTrue(f.loads.tryReceive().isFailure)
            assertFalse(f.model.authorize("A"))
        }
    }
    @Test fun newModelReadsInsteadOfPersistingProfileAndClearedScopeIgnoresLateResult(): Unit = runBlocking {
        val f = Fixture(); val old = f.load(); f.close(); old.success()
        assertNull(f.model.state.value.profile)
        Fixture().use { fresh -> assertNull(fresh.model.state.value.profile); fresh.load().success() }
    }
}
