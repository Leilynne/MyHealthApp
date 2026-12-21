package com.example.myhealth.ui.notification

import androidx.lifecycle.SavedStateHandle
import com.example.myhealth.ui.diary.CatalogSession
import com.example.myhealth.ui.notification.MedicationEntryViewModel.Submission
import java.io.Closeable
import java.io.IOException
import kotlin.coroutines.Continuation
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test

class MedicationEntryViewModelTest {
    private class Session : CatalogSession {
        var id: String? = "A"
        override fun currentId() = id
        override val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 10)
        fun change(value: String?) { id = value; changes.tryEmit(Unit) }
    }
    private data class Request(val medicine: Int, val slot: String, val owner: String, val continuation: Continuation<Int>)
    private class Fixture(val saved: SavedStateHandle = SavedStateHandle(), val session: Session = Session(),
        id: Int = 12, name: String? = "Medicine", description: String? = "Details", slot: String? = "dinner", owner: String? = "A") : Closeable {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val requests = Channel<Request>(Channel.UNLIMITED)
        val model = MedicationEntryViewModel(saved, session, { medicine, time, account ->
            suspendCoroutine { requests.trySend(Request(medicine, time, account, it)) }
        }, id, name, description, slot, owner, scope)
        suspend fun request() = withTimeout(2000) { requests.receive() }
        suspend fun settle() { withTimeout(2000) { model.state.first { it.submission != Submission.SAVING } } }
        fun snapshot() = SavedStateHandle(saved.keys().associateWith { saved.get<Any?>(it) })
        override fun close() { scope.cancel() }
    }

    @Test fun invalidContextNeverPosts() {
        for (id in listOf(0, -1)) Fixture(id = id).use { it.model.save(); assertNull(it.model.state.value.entry); assertTrue(it.requests.tryReceive().isFailure) }
        for (name in listOf(null, "", " ")) Fixture(name = name).use { it.model.save(); assertFalse(it.model.state.value.canSave) }
        for (slot in listOf(null, "", "night")) Fixture(slot = slot).use { it.model.save(); assertNull(it.model.state.value.entry) }
    }
    @Test fun canonicalizesFiveSlotsAndPreservesNullableDescription() = runBlocking {
        for ((raw, expected) in mapOf("morning" to "morning", "noon" to "noon", "evening" to "evening", "lunch" to "noon", "dinner" to "evening")) {
            Fixture(slot = raw, description = null).use { f ->
                assertNull(f.model.state.value.entry!!.description)
                f.model.save(); val request = f.request()
                assertEquals(12, request.medicine); assertEquals(expected, request.slot); assertEquals("A", request.owner)
                request.continuation.resume(42); f.settle()
            }
        }
    }
    @Test fun sendsOnceAndConsumesSuccessOnceAcrossRestoration() = runBlocking {
        Fixture().use { f ->
            f.model.save(); val request = f.request(); f.model.save()
            assertTrue(f.requests.tryReceive().isFailure); assertFalse(f.model.state.value.canSave)
            request.continuation.resume(42); f.settle()
            assertEquals(42, f.model.pendingResult())
            Fixture(f.snapshot()).use { assertEquals(42, it.model.pendingResult()); assertTrue(it.requests.tryReceive().isFailure) }
            f.model.resultHandled(); assertNull(f.model.pendingResult()); f.model.save()
            Fixture(f.snapshot()).use { assertNull(it.model.pendingResult()); assertEquals(Submission.SUCCEEDED, it.model.state.value.submission) }
            assertTrue(f.requests.tryReceive().isFailure)
        }
    }
    @Test fun rejectionAllowsExplicitRetryWithSameContext() = runBlocking {
        Fixture().use { f ->
            f.model.save(); f.request().continuation.resumeWithException(MedicationEntryRepository.Failure.Http(422)); f.settle()
            assertEquals(Submission.FAILED, f.model.state.value.submission)
            assertEquals("Details", f.model.state.value.entry!!.description)
            assertTrue(f.requests.tryReceive().isFailure)
            f.model.save(); f.request().continuation.resume(43); f.settle(); assertEquals(43, f.model.pendingResult())
        }
    }
    @Test fun uncertainResponsesNeverAutomaticallyRetry() = runBlocking {
        for (failure in listOf(MedicationEntryRepository.Failure.Network(IOException("lost")), MedicationEntryRepository.Failure.Http(503),
            MedicationEntryRepository.Failure.Http(408), MedicationEntryRepository.Failure.InvalidResponse())) {
            Fixture().use { f ->
                f.model.save(); f.request().continuation.resumeWithException(failure); f.settle()
                assertEquals(Submission.UNCERTAIN, f.model.state.value.submission)
                assertTrue(f.requests.tryReceive().isFailure)
                assertTrue(f.model.state.value.canSave)
            }
        }
    }
    @Test fun restoresContextInsteadOfNewIntentAndDoesNotResendInterruptedPost() = runBlocking {
        Fixture().use { f ->
            f.model.save(); val request = f.request()
            Fixture(f.snapshot(), id = 99, name = "Other", description = null, slot = "morning").use { restored ->
                assertEquals(f.model.state.value.entry, restored.model.state.value.entry)
                assertEquals(Submission.UNCERTAIN, restored.model.state.value.submission)
                assertTrue(restored.requests.tryReceive().isFailure)
            }
            request.continuation.resume(42); f.settle()
        }
    }
    @Test fun ownerFromCatalogAndSavedStateCannotBeReboundToNewAccount() {
        for (owner in listOf(null, "", "B")) Fixture(owner = owner).use { f ->
            assertFalse(f.model.state.value.sessionValid); assertNull(f.model.state.value.entry)
            f.model.save(); assertTrue(f.requests.tryReceive().isFailure)
        }
        Fixture(SavedStateHandle(mapOf("owner" to "B", "medicineId" to 1, "name" to "Private", "description" to "Private", "slot" to "morning", "result" to 42, "submission" to "SUCCEEDED"))).use {
            assertFalse(it.model.state.value.sessionValid); assertNull(it.saved.get<String>("name")); assertNull(it.saved.get<String>("description")); assertNull(it.model.pendingResult())
        }
    }
    @Test fun sessionChangeCancelsAndClearsContextAndRejectsLateSuccess() = runBlocking {
        Fixture().use { f ->
            f.model.save(); val request = f.request(); f.session.change("B")
            request.continuation.resume(42)
            assertFalse(f.model.state.value.sessionValid); assertNull(f.model.state.value.entry)
            assertNull(f.saved.get<Int>("medicineId")); assertNull(f.model.pendingResult())
            f.session.change("A"); f.model.save(); assertTrue(f.requests.tryReceive().isFailure)
        }
    }
    @Test fun synchronousLogoutChecksProtectSaveAndResultDelivery() = runBlocking {
        Fixture().use { f -> f.session.id = null; f.model.save(); assertTrue(f.requests.tryReceive().isFailure); assertFalse(f.model.state.value.sessionValid) }
        Fixture().use { f ->
            f.model.save(); f.request().continuation.resume(42); f.settle(); f.session.id = "B"
            assertNull(f.model.pendingResult()); assertFalse(f.model.state.value.sessionValid)
        }
    }
    @Test fun tokenRefreshKeepsInFlightSubmissionAndClearedScopeIgnoresLateResponse() = runBlocking {
        Fixture().use { f ->
            f.model.save(); val request = f.request(); f.session.change("A")
            assertEquals(Submission.SAVING, f.model.state.value.submission)
            request.continuation.resume(42); f.settle(); assertEquals(42, f.model.pendingResult())
        }
        val f = Fixture(); f.model.save(); val request = f.request(); f.close(); request.continuation.resume(42)
        assertNull(f.model.pendingResult()); assertEquals(Submission.SAVING, f.model.state.value.submission)
    }
    @Test fun repositorySessionFailureInvalidatesForm() = runBlocking {
        Fixture().use { f ->
            f.model.save(); f.request().continuation.resumeWithException(MedicationEntryRepository.Failure.SessionChanged()); f.settle()
            assertFalse(f.model.state.value.sessionValid); assertNull(f.model.state.value.entry)
        }
    }
}
