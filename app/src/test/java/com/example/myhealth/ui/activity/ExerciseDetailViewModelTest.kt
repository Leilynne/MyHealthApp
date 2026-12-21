package com.example.myhealth.ui.activity

import androidx.lifecycle.SavedStateHandle
import com.example.myhealth.ui.activity.ExerciseDetailViewModel.Submission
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

class ExerciseDetailViewModelTest {
    private class Session : CatalogSession {
        var id: String? = "A"
        override fun currentId() = id
        override val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 10)
        fun change(id: String?) { this.id = id; changes.tryEmit(Unit) }
    }
    private data class Load(val id: Int, val owner: String, val continuation: Continuation<ExerciseDetailSource.Exercise>)
    private data class Save(val id: Int, val duration: Int, val owner: String, val continuation: Continuation<Unit>)
    private class Fixture(val saved: SavedStateHandle = SavedStateHandle(), val session: Session = Session(), id: Int = 42) : Closeable {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val loads = Channel<Load>(Channel.UNLIMITED)
        val saves = Channel<Save>(Channel.UNLIMITED)
        val model = ExerciseDetailViewModel(saved, session, object : ExerciseDetailSource {
            override suspend fun load(id: Int, session: String): ExerciseDetailSource.Exercise = suspendCoroutine {
                loads.trySend(Load(id, session, it))
            }
            override suspend fun save(id: Int, durationMinutes: Int, session: String): Unit = suspendCoroutine {
                saves.trySend(Save(id, durationMinutes, session, it))
            }
        }, id, scope)
        suspend fun load() = withTimeout(2000) { loads.receive() }
        suspend fun request() = withTimeout(2000) { saves.receive() }
        suspend fun ready(kcal: Int = 121) { load().continuation.resume(ExerciseDetailSource.Exercise(42, "Run", "Details", kcal)) }
        fun snapshot() = SavedStateHandle(saved.keys().associateWith { saved.get<Any?>(it) })
        override fun close() { scope.cancel() }
    }

    @Test fun successNoticeIsDeliveredOnceAndRestorationNeverReplaysConsumedNotice(): Unit = runBlocking {
        Fixture().use { f ->
            f.ready(); assertFalse(f.model.takeSuccessNotice())
            f.model.setDuration(0, 30); f.model.save(); assertFalse(f.model.takeSuccessNotice())
            f.request().continuation.resume(Unit)
            Fixture(f.snapshot()).use { restored ->
                assertTrue(restored.model.takeSuccessNotice()); assertFalse(restored.model.takeSuccessNotice())
                Fixture(restored.snapshot()).use { consumed -> assertFalse(consumed.model.takeSuccessNotice()) }
            }
            assertTrue(f.model.takeSuccessNotice()); assertFalse(f.model.takeSuccessNotice())
            f.session.change("B"); assertFalse(f.model.takeSuccessNotice())
        }
    }
    @Test fun loadingBlocksSaveAndRetryKeepsDuration() = runBlocking {
        Fixture().use { f ->
            val load = f.load()
            assertEquals(42, load.id); assertEquals("A", load.owner)
            f.model.setDuration(1, 30); f.model.save(); f.model.retry()
            assertTrue(f.saves.tryReceive().isFailure); assertTrue(f.loads.tryReceive().isFailure)
            load.continuation.resumeWithException(ExerciseDetailRepository.Failure.Http(503))
            assertFalse(f.model.state.value.loading)
            assertNotNull(f.model.state.value.loadError)
            assertFalse(f.model.state.value.canSave)
            f.model.retry(); f.ready()
            assertEquals(90, f.model.state.value.durationMinutes)
            assertTrue(f.model.state.value.canSave)
            assertNull(f.model.state.value.loadError)
        }
    }
    @Test fun durationValidationAndCaloriesUseMinutesAndLongArithmetic() = runBlocking {
        Fixture().use { f ->
            f.ready(); f.model.save()
            assertTrue(f.model.state.value.durationError)
            assertTrue(f.saves.tryReceive().isFailure)
            f.model.setDuration(1, 30)
            assertEquals(90, f.model.state.value.durationMinutes)
            assertEquals(181L, f.model.state.value.calories) // Server truncates 181.5.
            assertFalse(f.model.state.value.durationError)
            for ((h, m) in listOf(-1 to 0, 24 to 0, 1 to -1, 0 to 60)) {
                f.model.setDuration(h, m); assertEquals(90, f.model.state.value.durationMinutes)
            }
            f.model.setDuration(23, 59); f.model.retry(); f.ready(Int.MAX_VALUE)
            assertEquals(Int.MAX_VALUE.toLong() * 1439 / 60, f.model.state.value.calories)
            f.model.save(); val save = f.request()
            assertEquals(1439, save.duration)
            save.continuation.resume(Unit)
        }
    }
    @Test fun postSnapshotSurvivesRepeatedClickAndSuccessCannotResubmit() = runBlocking {
        Fixture().use { f ->
            f.ready(); f.model.setDuration(1, 5); f.model.save()
            val save = f.request()
            assertEquals(42, save.id); assertEquals(65, save.duration); assertEquals("A", save.owner)
            f.model.setDuration(2, 0); f.model.save()
            assertEquals(65, f.model.state.value.durationMinutes)
            assertTrue(f.saves.tryReceive().isFailure)
            save.continuation.resume(Unit)
            assertEquals(Submission.SUCCEEDED, f.model.state.value.submission)
            f.model.save(); assertTrue(f.saves.tryReceive().isFailure)
            assertFalse(f.model.state.value.editable)
        }
    }
    @Test fun explicitRetryAfterRejectionKeepsDuration() = runBlocking {
        Fixture().use { f ->
            f.ready(); f.model.setDuration(0, 30); f.model.save()
            f.request().continuation.resumeWithException(ExerciseDetailRepository.Failure.Http(422))
            assertEquals(Submission.FAILED, f.model.state.value.submission)
            assertTrue(f.saves.tryReceive().isFailure)
            f.model.save(); val save = f.request()
            assertEquals(30, save.duration)
            save.continuation.resume(Unit)
            assertEquals(Submission.SUCCEEDED, f.model.state.value.submission)
        }
    }
    @Test fun unknownPostResultsDoNotRetryAutomatically() = runBlocking {
        for (failure in listOf(ExerciseDetailRepository.Failure.Network(IOException("offline")),
            ExerciseDetailRepository.Failure.Http(503), ExerciseDetailRepository.Failure.Http(408),
            ExerciseDetailRepository.Failure.InvalidResponse())) {
            Fixture().use { f ->
                f.ready(); f.model.setDuration(0, 1); f.model.save()
                f.request().continuation.resumeWithException(failure)
                assertEquals(Submission.UNCERTAIN, f.model.state.value.submission)
                assertEquals(1, f.model.state.value.durationMinutes)
                assertTrue(f.saves.tryReceive().isFailure)
            }
        }
    }
    @Test fun restorationReloadsCardWithoutResendingPostAndKeepsSuccessfulState() = runBlocking {
        Fixture().use { f ->
            f.ready(); f.model.setDuration(2, 15); f.model.save(); val save = f.request()
            Fixture(f.snapshot()).use { next ->
                assertEquals(Submission.UNCERTAIN, next.model.state.value.submission)
                next.ready()
                assertEquals(135, next.model.state.value.durationMinutes)
                assertTrue(next.saves.tryReceive().isFailure)
            }
            save.continuation.resume(Unit)
            Fixture(f.snapshot()).use { next ->
                next.ready()
                assertEquals(Submission.SUCCEEDED, next.model.state.value.submission)
                next.model.save(); assertTrue(next.saves.tryReceive().isFailure)
            }
        }
    }
    @Test fun sessionChangeClearsAndRejectsLateLoadAndSave() = runBlocking {
        Fixture().use { f ->
            val load = f.load(); f.model.setDuration(1, 0)
            f.session.change("B"); load.continuation.resume(ExerciseDetailSource.Exercise(42, "Private", "Details", 120))
            assertFalse(f.model.state.value.sessionValid)
            assertNull(f.model.state.value.exercise)
            assertEquals(0, f.model.state.value.durationMinutes)
            assertNull(f.saved.get<Int>("hours"))
        }
        Fixture().use { f ->
            f.ready(); f.model.setDuration(1, 0); f.model.save(); val save = f.request()
            f.session.change("B"); save.continuation.resume(Unit)
            assertFalse(f.model.state.value.sessionValid)
            assertNull(f.model.state.value.exercise)
            assertEquals(Submission.IDLE, f.model.state.value.submission)
            f.model.save(); f.model.retry(); assertTrue(f.saves.tryReceive().isFailure)
        }
    }
    @Test fun logoutIsCheckedBeforeActionsAndResponsesButRefreshKeepsPost() = runBlocking {
        Fixture().use { f ->
            f.ready(); f.model.setDuration(0, 30); f.session.id = null; f.model.save()
            assertFalse(f.model.state.value.sessionValid)
            assertTrue(f.saves.tryReceive().isFailure)
        }
        Fixture().use { f ->
            f.ready(); f.model.setDuration(0, 30); f.model.save(); val save = f.request()
            f.session.change("A")
            assertEquals(Submission.SAVING, f.model.state.value.submission)
            f.session.id = null; save.continuation.resume(Unit)
            assertFalse(f.model.state.value.sessionValid)
            assertEquals(Submission.IDLE, f.model.state.value.submission)
        }
    }
    @Test fun invalidIdAndForeignSavedContextNeverLoadOrSave() {
        Fixture(id = 0).use { f ->
            assertNull(f.model.state.value.exerciseId)
            assertFalse(f.model.state.value.canSave)
            assertTrue(f.loads.tryReceive().isFailure)
        }
        Fixture(SavedStateHandle(mapOf("owner" to "B", "hours" to 2, "exerciseId" to 42, "submission" to "SAVING"))).use { f ->
            assertFalse(f.model.state.value.sessionValid)
            assertEquals(0, f.model.state.value.durationMinutes)
            assertTrue(f.loads.tryReceive().isFailure)
            assertNull(f.saved.get<Int>("exerciseId"))
        }
    }
    @Test fun cancelledScopeRejectsLateLoadAndSuccessfulPost() = runBlocking {
        val loading = Fixture()
        val load = loading.load(); loading.close()
        load.continuation.resume(ExerciseDetailSource.Exercise(42, "Run", "Details", 120))
        assertNull(loading.model.state.value.exercise)
        val saving = Fixture()
        saving.ready(); saving.model.setDuration(0, 30); saving.model.save(); val save = saving.request()
        saving.close(); save.continuation.resume(Unit)
        assertEquals(Submission.SAVING, saving.model.state.value.submission)
    }
}
