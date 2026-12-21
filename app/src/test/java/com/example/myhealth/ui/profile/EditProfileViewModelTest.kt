package com.example.myhealth.ui.profile

import androidx.lifecycle.SavedStateHandle
import com.example.myhealth.ui.diary.CatalogSession
import com.example.myhealth.ui.profile.EditProfileViewModel.Field
import com.example.myhealth.ui.profile.EditProfileViewModel.Submission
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

class EditProfileViewModelTest {
    private class Session : CatalogSession {
        var id: String? = "A"
        override fun currentId() = id
        override val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 10)
        fun change(value: String?) { id = value; changes.tryEmit(Unit) }
    }
    private data class Load(val owner: String, val continuation: Continuation<ProfileSource.Profile>) {
        fun success() = continuation.resume(ProfileSource.Profile("Fixture", "fixture@example.com", LocalDate.of(2000, 2, 29), 180, 72.5))
        fun fail() = continuation.resumeWithException(ProfileRepository.Failure.Http(503))
    }
    private data class Save(val update: ProfileEditSource.Update, val owner: String, val continuation: Continuation<Unit>)
    private class Fixture(val saved: SavedStateHandle = SavedStateHandle(), val session: Session = Session()) : Closeable {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val loads = Channel<Load>(Channel.UNLIMITED)
        val saves = Channel<Save>(Channel.UNLIMITED)
        val model = EditProfileViewModel(saved, session, object : ProfileEditSource {
            override suspend fun load(session: String): ProfileSource.Profile = suspendCoroutine { loads.trySend(Load(session, it)) }
            override suspend fun save(update: ProfileEditSource.Update, session: String): Unit = suspendCoroutine { saves.trySend(Save(update, session, it)) }
        }, scope, { LocalDate.of(2024, 2, 29) })
        suspend fun load() = withTimeout(2000) { loads.receive() }
        suspend fun save() = withTimeout(2000) { saves.receive() }
        fun snapshot() = SavedStateHandle(saved.keys().associateWith { saved.get<Any?>(it) })
        override fun close() { scope.cancel() }
    }
    @Test fun loadFailureCanRetryAndEditingWaitsForProfile(): Unit = runBlocking {
        Fixture().use { f ->
            val load = f.load(); f.model.edit(Field.NAME, "Changed"); f.model.save(); f.model.retryLoad()
            assertFalse(f.model.state.value.editable); assertTrue(f.loads.tryReceive().isFailure); assertTrue(f.saves.tryReceive().isFailure)
            load.fail(); assertNotNull(f.model.state.value.loadError)
            f.model.retryLoad(); f.load().success()
            assertTrue(f.model.state.value.editable); assertEquals("Fixture", f.model.state.value.name)
        }
    }
    @Test fun draftAndCalendarRestoreButPasswordNeverEntersSavedState(): Unit = runBlocking {
        Fixture().use { f ->
            f.load().success(); f.model.edit(Field.NAME, "Changed"); f.model.edit(Field.WEIGHT, "73,25")
            f.model.edit(Field.PASSWORD, "Fixture-password"); f.model.selectDate(LocalDate.of(2001, 3, 4), "A")
            assertTrue(f.saved.keys().none { it.contains("password", ignoreCase = true) && it != "passwordChanged" })
            assertFalse(f.saved.keys().map { f.saved.get<Any?>(it) }.contains("Fixture-password"))
            Fixture(f.snapshot()).use { restored ->
                assertEquals("Changed", restored.model.state.value.name); assertEquals("73,25", restored.model.state.value.weight)
                assertEquals(LocalDate.of(2001, 3, 4), restored.model.state.value.date)
                assertEquals("", restored.model.state.value.password); assertTrue(restored.loads.tryReceive().isFailure)
            }
        }
    }
    @Test fun validationBlocksInvalidFieldsAndLocaleDecimalIsSentExactly(): Unit = runBlocking {
        Fixture().use { f ->
            f.load().success(); f.model.edit(Field.NAME, "x"); f.model.edit(Field.HEIGHT, "180.5"); f.model.edit(Field.WEIGHT, "0")
            f.model.edit(Field.PASSWORD, "short"); f.model.selectDate(LocalDate.of(2024, 3, 1), "A"); f.model.save()
            assertEquals(setOf(Field.NAME, Field.HEIGHT, Field.WEIGHT, Field.PASSWORD, Field.DATE), f.model.state.value.errors.keys)
            assertTrue(f.saves.tryReceive().isFailure)
            f.model.edit(Field.NAME, "  Changed  "); f.model.edit(Field.HEIGHT, "181"); f.model.edit(Field.WEIGHT, "72,55")
            f.model.edit(Field.PASSWORD, ""); f.model.selectDate(LocalDate.of(2000, 2, 29), "A"); f.model.save()
            val request = f.save(); assertEquals("Changed", request.update.name); assertEquals(181, request.update.height)
            assertEquals(72.55, request.update.targetWeight, 0.0); assertNull(request.update.password)
            request.continuation.resume(Unit)
        }
    }
    @Test fun missingBirthDateMustBeSelectedBeforeSaving(): Unit = runBlocking {
        Fixture().use { f ->
            f.load().continuation.resume(ProfileSource.Profile("Fixture", "mail", null, 180, 72.5))
            f.model.save(); assertEquals("date_required", f.model.state.value.errors[Field.DATE]); assertTrue(f.saves.tryReceive().isFailure)
        }
    }
    @Test fun patchCannotDuplicateWhileSavingOrAfterSuccessAndCompletionIsClaimedOnce(): Unit = runBlocking {
        Fixture().use { f ->
            f.load().success(); f.model.save(); val request = f.save()
            f.model.save(); f.model.edit(Field.NAME, "Other"); assertTrue(f.saves.tryReceive().isFailure)
            assertEquals("Fixture", f.model.state.value.name)
            request.continuation.resume(Unit)
            assertEquals(Submission.SUCCEEDED, f.model.state.value.submission)
            assertEquals(EditProfileViewModel.Completion("A", false), f.model.takeCompletion()); assertNull(f.model.takeCompletion())
            f.model.save(); assertTrue(f.saves.tryReceive().isFailure)
        }
    }
    @Test fun restoredInFlightPatchIsUncertainWithoutResendingOrPersistingPassword(): Unit = runBlocking {
        Fixture().use { f ->
            f.load().success(); f.model.edit(Field.PASSWORD, "Fixture-password"); f.model.save(); val request = f.save()
            Fixture(f.snapshot()).use { restored ->
                assertEquals(Submission.UNCERTAIN, restored.model.state.value.submission)
                assertEquals("", restored.model.state.value.password); assertTrue(restored.model.state.value.passwordChanged)
                assertTrue(restored.saves.tryReceive().isFailure); assertTrue(restored.loads.tryReceive().isFailure)
            }
            request.continuation.resume(Unit)
            assertTrue(f.model.takeCompletion()!!.passwordChanged); assertEquals("", f.model.state.value.password)
        }
    }
    @Test fun httpRejectionAndAmbiguousFailureKeepDraftForExplicitRetry(): Unit = runBlocking {
        for (code in listOf(400, 401, 408, 503)) Fixture().use { f ->
            f.load().success(); f.model.edit(Field.HEIGHT, "181"); f.model.save()
            f.save().continuation.resumeWithException(ProfileRepository.Failure.Http(code))
            assertEquals(if (code == 400 || code == 401) Submission.FAILED else Submission.UNCERTAIN, f.model.state.value.submission)
            assertEquals("181", f.model.state.value.height); assertTrue(f.model.state.value.editable)
            assertNull(f.model.takeCompletion()); f.model.save(); f.save().continuation.resume(Unit)
        }
    }
    @Test fun accountChangeInvalidatesFormAndLateLoadAndPatchCannotProduceCompletion(): Unit = runBlocking {
        Fixture().use { f ->
            val old = f.load(); f.session.change("B"); old.success()
            assertFalse(f.model.state.value.sessionValid); assertEquals("", f.model.state.value.name)
            assertTrue(f.loads.tryReceive().isFailure); f.model.save(); assertTrue(f.saves.tryReceive().isFailure)
        }
        Fixture().use { f ->
            f.load().success(); f.model.edit(Field.PASSWORD, "Fixture-password"); f.model.save(); val old = f.save()
            f.session.change("B"); old.continuation.resume(Unit)
            assertFalse(f.model.state.value.sessionValid); assertNull(f.model.takeCompletion())
            assertEquals("", f.model.state.value.password); assertNull(f.saved.get<String>("name"))
        }
    }
    @Test fun ownerIsCheckedForPickerSaveAndRestoreEvenWithoutObserver(): Unit = runBlocking {
        Fixture().use { f ->
            f.load().success(); f.model.selectDate(LocalDate.of(2001, 1, 1), "B")
            assertEquals(LocalDate.of(2000, 2, 29), f.model.state.value.date)
            val snapshot = f.snapshot(); f.session.id = "B"; f.model.save()
            assertTrue(f.saves.tryReceive().isFailure); assertFalse(f.model.state.value.sessionValid)
            Fixture(snapshot, Session().apply { id = "B" }).use { restored ->
                assertFalse(restored.model.state.value.sessionValid); assertEquals("", restored.model.state.value.name)
                assertTrue(restored.loads.tryReceive().isFailure)
            }
        }
    }
    @Test fun tokenRefreshDoesNotReloadAndClearedScopeRejectsLatePatch(): Unit = runBlocking {
        val f = Fixture(); f.load().success(); f.session.change("A"); assertTrue(f.loads.tryReceive().isFailure)
        f.model.save(); val late = f.save(); f.close(); late.continuation.resume(Unit)
        assertEquals(Submission.SAVING, f.model.state.value.submission)
        assertNull(f.model.takeCompletion())
    }
}
