package com.example.myhealth.ui.diary

import androidx.lifecycle.SavedStateHandle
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

class PortionViewModelTest {
    private class Session : CatalogSession {
        var id: String? = "A"
        override fun currentId() = id
        override val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 10)
        fun change(id: String?) { this.id = id; changes.tryEmit(Unit) }
    }
    private data class Save(val body: AddFoodIntakeRequest, val session: String, val continuation: Continuation<Unit>)
    private class Fixture(val saved: SavedStateHandle = SavedStateHandle(), val session: Session = Session(),
        date: String? = "2026-12-18", type: String? = "dinner", foodId: Int = 42, failLoad: Boolean = false,
        holdLoad: Boolean = false) : Closeable {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val saves = Channel<Save>(Channel.UNLIMITED)
        var loadFails = failLoad
        var loads = 0
        var foodContinuation: Continuation<PortionSource.Food>? = null
        val food = PortionSource.Food(42, "Rice", 123, 2.5, 1.0, 10.25)
        val source = object : PortionSource {
            override suspend fun food(id: Int, session: String): PortionSource.Food {
                loads++
                if (loadFails) throw PortionRepository.Failure.Http(503)
                if (holdLoad) return suspendCoroutine { foodContinuation = it }
                return food
            }
            override suspend fun save(request: AddFoodIntakeRequest, session: String): Unit = suspendCoroutine {
                saves.trySend(Save(request, session, it))
            }
        }
        val model = PortionViewModel(saved, session, source, foodId, type, date, scope) { LocalDate.of(2026, 12, 19) }
        suspend fun request() = withTimeout(2000) { saves.receive() }
        override fun close() { scope.cancel() }
    }

    @Test fun validatesGramsCalculatesTotalsAndSendsExactContextOnlyOnce() = runBlocking {
        Fixture().use { f ->
            for (input in listOf("", "0", "-1", "1.5", "2147483648")) {
                f.model.edit(input); f.model.save()
                assertFalse(f.model.state.value.canSave)
                assertTrue(f.saves.tryReceive().isFailure)
            }
            f.model.edit("150")
            assertEquals(184.5, f.model.state.value.nutrition!!.calories, 0.0)
            assertEquals(3.75, f.model.state.value.nutrition!!.proteins, 0.0)
            f.model.save()
            val request = f.request()
            assertEquals(150, request.body.amount)
            assertEquals(42, request.body.foodId)
            assertEquals("dinner", request.body.type)
            assertEquals("2026-12-18", request.body.date)
            assertEquals("A", request.session)
            f.model.save(); f.model.edit("200")
            assertEquals("150", f.model.state.value.input)
            assertTrue(f.saves.tryReceive().isFailure)
            request.continuation.resume(Unit)
            assertEquals(PortionViewModel.Submission.SUCCEEDED, f.model.state.value.submission)
        }
    }

    @Test fun loadAndSaveErrorsAllowExplicitRetryWithoutLosingInput() = runBlocking {
        Fixture(failLoad = true).use { f ->
            assertNotNull(f.model.state.value.loadError)
            f.model.edit("150")
            f.loadFails = false; f.model.retryFood()
            assertEquals(2, f.loads)
            assertTrue(f.model.state.value.canSave)
            f.model.save()
            f.request().continuation.resumeWithException(PortionRepository.Failure.Http(503))
            assertEquals("150", f.model.state.value.input)
            assertEquals(PortionViewModel.Submission.FAILED, f.model.state.value.submission)
            f.model.save(); f.request().continuation.resume(Unit)
            assertEquals(PortionViewModel.Submission.SUCCEEDED, f.model.state.value.submission)
        }
    }

    @Test fun restoredDraftPinsDateAndTypeAndDoesNotRepeatInterruptedPost() = runBlocking {
        Fixture(date = null).use { f ->
            f.model.edit("150"); f.model.save()
            val request = f.request()
            val restored = SavedStateHandle(f.saved.keys().associateWith { f.saved.get<Any?>(it) })
            Fixture(restored, date = "2027-01-01", type = "breakfast", foodId = 99).use { next ->
                assertEquals("150", next.model.state.value.input)
                assertEquals("2026-12-19", next.model.state.value.meal!!.date.toString())
                assertEquals("dinner", next.model.state.value.meal!!.type)
                assertEquals(42, next.model.state.value.meal!!.foodId)
                assertEquals(PortionViewModel.Submission.UNCERTAIN, next.model.state.value.submission)
                assertTrue(next.saves.tryReceive().isFailure)
            }
            request.continuation.resume(Unit)
        }
    }

    @Test fun invalidContextDoesNotLoadOrSave() = runBlocking {
        for ((date, type, id) in listOf(Triple("bad", "dinner", 42), Triple("2026-12-19", "invalid", 42),
            Triple("2026-12-19", "dinner", -1))) {
            Fixture(date = date, type = type, foodId = id).use { f ->
                assertNull(f.model.state.value.meal)
                assertEquals(0, f.loads)
                f.model.save()
                assertTrue(f.saves.tryReceive().isFailure)
            }
        }
    }

    @Test fun accountChangeRejectsLatePostAndClearsDraft() = runBlocking {
        Fixture().use { f ->
            f.model.edit("150"); f.model.save()
            val old = f.request()
            f.session.change("B")
            old.continuation.resume(Unit)
            assertFalse(f.model.state.value.sessionValid)
            assertEquals("", f.model.state.value.input)
            assertNull(f.model.state.value.meal)
            assertNull(f.saved.get<String>("input"))
            assertNotEquals(PortionViewModel.Submission.SUCCEEDED, f.model.state.value.submission)
        }
    }

    @Test fun logoutBeforeNotificationRejectsActionAndLateLoad() = runBlocking {
        Fixture(holdLoad = true).use { f ->
            f.session.id = null
            f.foodContinuation!!.resume(f.food)
            assertFalse(f.model.state.value.sessionValid)
            assertNull(f.model.state.value.food)
            f.model.edit("100"); f.model.save()
            assertTrue(f.saves.tryReceive().isFailure)
        }
    }

    @Test fun refreshKeepsSendingButForeignRestorationIsRejected() = runBlocking {
        Fixture().use { f ->
            f.model.edit("100"); f.model.save()
            val request = f.request()
            f.session.change("A")
            assertEquals(PortionViewModel.Submission.SAVING, f.model.state.value.submission)
            request.continuation.resume(Unit)
        }
        Fixture(SavedStateHandle(mapOf("owner" to "old", "input" to "150"))).use { f ->
            assertFalse(f.model.state.value.sessionValid)
            assertEquals(0, f.loads)
            assertEquals("", f.model.state.value.input)
        }
    }

    @Test fun cancelledScopeRejectsLatePost() = runBlocking {
        Fixture().use { f ->
            f.model.edit("100"); f.model.save()
            val request = f.request()
            f.close()
            request.continuation.resume(Unit)
            assertNotEquals(PortionViewModel.Submission.SUCCEEDED, f.model.state.value.submission)
        }
    }
}
