package com.example.myhealth.ui.activity

import androidx.lifecycle.SavedStateHandle
import com.example.myhealth.ui.activity.NewExerciseViewModel.Field
import com.example.myhealth.ui.activity.NewExerciseViewModel.Submission
import com.example.myhealth.ui.diary.CatalogSession
import java.io.Closeable
import java.io.IOException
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

class NewExerciseViewModelTest {
    private class Session : CatalogSession {
        var id: String? = "A"
        override fun currentId() = id
        override val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 10)
        fun change(id: String?) { this.id = id; changes.tryEmit(Unit) }
    }
    private data class Request(val draft: ExerciseDraft, val owner: String, val continuation: Continuation<Int>)
    private class Fixture(val saved: SavedStateHandle = SavedStateHandle(), val session: Session = Session()) : Closeable {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val requests = Channel<Request>(Channel.UNLIMITED)
        val model = NewExerciseViewModel(saved, session, { draft, owner ->
            suspendCoroutine { requests.trySend(Request(draft, owner, it)) }
        }, scope)
        fun fill() {
            model.edit(Field.NAME, " Run "); model.edit(Field.DESCRIPTION, " Details "); model.edit(Field.KCAL, "120")
        }
        suspend fun request() = withTimeout(2000) { requests.receive() }
        fun snapshot() = SavedStateHandle(saved.keys().associateWith { saved.get<Any?>(it) })
        override fun close() { scope.cancel() }
    }

    @Test fun validatesRequiredFieldsAndStrictPositiveIntegerWithoutPost() {
        Fixture().use { f ->
            f.model.save()
            assertEquals(Field.entries.toSet(), f.model.state.value.errors)
            f.fill()
            for (invalid in listOf("", "0", "-1", "+1", "1.5", "1,0", "1e2", "2147483648", "99999999999999999999")) {
                f.model.edit(Field.KCAL, invalid); f.model.save()
                assertEquals(setOf(Field.KCAL), f.model.state.value.errors)
                assertTrue(f.requests.tryReceive().isFailure)
            }
            f.model.edit(Field.NAME, " "); f.model.edit(Field.DESCRIPTION, " "); f.model.edit(Field.KCAL, "120")
            f.model.save()
            assertEquals(setOf(Field.NAME, Field.DESCRIPTION), f.model.state.value.errors)
        }
    }
    @Test fun submitsTrimmedDraftOnceAndDeliversResultOnce() = runBlocking {
        Fixture().use { f ->
            f.fill(); f.model.save()
            val request = f.request()
            assertEquals(ExerciseDraft("Run", "Details", 120), request.draft)
            assertEquals("A", request.owner)
            f.model.save(); f.model.edit(Field.NAME, "changed")
            assertTrue(f.requests.tryReceive().isFailure)
            assertEquals(" Run ", f.model.state.value.fields[Field.NAME])
            request.continuation.resume(42)
            assertEquals(42, f.model.pendingResult())
            f.model.resultHandled()
            assertNull(f.model.pendingResult())
            Fixture(f.snapshot()).use { restored ->
                assertEquals(Submission.SUCCEEDED, restored.model.state.value.submission)
                assertNull(restored.model.pendingResult())
                restored.model.save()
                assertTrue(restored.requests.tryReceive().isFailure)
            }
        }
    }
    @Test fun explicitRetryAfterHttpRejectionKeepsDraft() = runBlocking {
        Fixture().use { f ->
            f.fill(); f.model.save()
            f.request().continuation.resumeWithException(ExerciseCreationRepository.Failure.Http(422))
            assertEquals(Submission.FAILED, f.model.state.value.submission)
            assertEquals(" Run ", f.model.state.value.fields[Field.NAME])
            assertTrue(f.requests.tryReceive().isFailure)
            f.model.save(); f.request().continuation.resume(43)
            assertEquals(43, f.model.pendingResult())
        }
    }
    @Test fun uncertainResponsesNeverRetryAutomatically() = runBlocking {
        for (failure in listOf(ExerciseCreationRepository.Failure.Network(IOException("offline")),
            ExerciseCreationRepository.Failure.InvalidResponse(), ExerciseCreationRepository.Failure.Http(503),
            ExerciseCreationRepository.Failure.Http(408))) {
            Fixture().use { f ->
                f.fill(); f.model.save(); f.request().continuation.resumeWithException(failure)
                assertEquals(Submission.UNCERTAIN, f.model.state.value.submission)
                assertTrue(f.requests.tryReceive().isFailure)
                assertTrue(f.model.state.value.editable)
            }
        }
    }
    @Test fun restorationKeepsDraftAndDoesNotResendInterruptedPost() = runBlocking {
        Fixture().use { f ->
            f.fill(); f.model.save(); val request = f.request()
            Fixture(f.snapshot()).use { restored ->
                assertEquals(f.model.state.value.fields, restored.model.state.value.fields)
                assertEquals(Submission.UNCERTAIN, restored.model.state.value.submission)
                assertTrue(restored.requests.tryReceive().isFailure)
            }
            request.continuation.resume(42)
            Fixture(f.snapshot()).use { restored -> assertEquals(42, restored.model.pendingResult()) }
        }
    }
    @Test fun sessionChangeClearsDraftAndRejectsLateSuccessAndFurtherActions() = runBlocking {
        Fixture().use { f ->
            f.fill(); f.model.save(); val request = f.request()
            f.session.change("B"); request.continuation.resume(42)
            assertFalse(f.model.state.value.sessionValid)
            assertTrue(f.model.state.value.fields.isEmpty())
            assertNull(f.saved.get<String>(Field.NAME.name))
            assertNull(f.model.pendingResult())
            f.model.edit(Field.NAME, "new"); f.model.save()
            assertTrue(f.requests.tryReceive().isFailure)
        }
    }
    @Test fun checksLogoutBeforeActionAndBeforeResultDelivery() = runBlocking {
        Fixture().use { f ->
            f.fill(); f.session.id = null; f.model.save()
            assertFalse(f.model.state.value.sessionValid)
            assertTrue(f.requests.tryReceive().isFailure)
        }
        Fixture().use { f ->
            f.fill(); f.model.save(); f.request().continuation.resume(42)
            f.session.id = "B"
            assertNull(f.model.pendingResult())
            assertFalse(f.model.state.value.sessionValid)
        }
    }
    @Test fun foreignSavedStateIsErasedAndTokenRefreshKeepsSubmission() = runBlocking {
        Fixture(SavedStateHandle(mapOf("owner" to "old", "NAME" to "private", "result" to 42, "submission" to "SUCCEEDED"))).use { f ->
            assertFalse(f.model.state.value.sessionValid)
            assertTrue(f.model.state.value.fields.isEmpty())
            assertNull(f.model.pendingResult())
        }
        Fixture().use { f ->
            f.fill(); f.model.save(); val request = f.request()
            f.session.change("A")
            assertEquals(Submission.SAVING, f.model.state.value.submission)
            request.continuation.resume(42)
            assertEquals(42, f.model.pendingResult())
        }
    }
    @Test fun clearedScopeRejectsLateResponse() = runBlocking {
        val f = Fixture()
        f.fill(); f.model.save(); val request = f.request()
        f.close(); request.continuation.resume(42)
        assertNull(f.model.pendingResult())
        assertEquals(Submission.SAVING, f.model.state.value.submission)
    }
}
