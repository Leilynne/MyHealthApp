package com.example.myhealth.ui.registration

import androidx.lifecycle.SavedStateHandle
import com.example.myhealth.models.RegisterRequest
import com.example.myhealth.ui.login.LoginSession
import com.example.myhealth.ui.login.LoginSource
import com.example.myhealth.ui.registration.RegistrationViewModel.Field
import com.example.myhealth.ui.registration.RegistrationViewModel.Issue
import java.io.Closeable
import java.io.IOException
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

class RegistrationViewModelTest {
    private class Session : LoginSession {
        var id: String? = null
        var version = 0L
        var commits = 0
        var fail = false
        var partial = false
        var race = false
        override val epoch get() = version
        override fun currentId() = id
        override val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 10)
        fun change(value: String?) { version++; id = value; changes.tryEmit(Unit) }
        override fun establish(expected: String?, credentials: LoginSource.Credentials): String? {
            if (race) { change("other"); return null }
            if (id != expected) return null
            if (fail) { if (partial) change("partial"); throw IOException("storage") }
            commits++; change("new-$commits"); return id
        }
        override fun clearIfCurrent(expected: String?): Boolean {
            if (id != expected) return false
            change(null); return true
        }
    }
    private class Create(val body: RegisterRequest, val continuation: Continuation<LoginSource.Credentials>) {
        fun success() = continuation.resume(LoginSource.Credentials("fixture-access", "fixture-refresh"))
        fun fail(code: Int) = continuation.resumeWithException(RegistrationRepository.Failure.Http(code))
    }
    private class Fixture(val saved: SavedStateHandle = SavedStateHandle(), val session: Session = Session(), screen: String? = null) : Closeable {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val requests = Channel<Create>(Channel.UNLIMITED)
        val model = RegistrationViewModel(saved, session, object : RegistrationSource {
            override suspend fun create(request: RegisterRequest): LoginSource.Credentials = suspendCoroutine { requests.trySend(Create(request, it)) }
        }, screen, scope, { LocalDate.of(2024, 2, 29) })
        fun fill() {
            model.edit(Field.NAME, "  Fixture User  "); model.edit(Field.EMAIL, " fixture@example.com ")
            model.edit(Field.HEIGHT, "180"); model.edit(Field.WEIGHT, "72,55"); model.edit(Field.PASSWORD, "  Fixture-password  ")
            model.selectDate(LocalDate.of(2000, 2, 29))
        }
        suspend fun request() = withTimeout(2000) { requests.receive() }
        fun snapshot() = SavedStateHandle(saved.keys().associateWith { saved.get<Any?>(it) })
        override fun close() { scope.cancel() }
    }
    @Test fun validationRejectsInvalidFieldsAndPreservesExactSubmissionValues(): Unit = runBlocking {
        Fixture().use { f ->
            f.model.register(); assertEquals(Field.entries.toSet(), f.model.state.value.errors.keys); assertTrue(f.requests.tryReceive().isFailure)
            f.fill(); f.model.edit(Field.HEIGHT, "180.5"); f.model.edit(Field.WEIGHT, "0"); f.model.selectDate(LocalDate.of(2024, 3, 1)); f.model.register()
            assertEquals(setOf(Field.HEIGHT, Field.WEIGHT, Field.DATE), f.model.state.value.errors.keys)
            f.fill(); f.model.register(); val request = f.request()
            assertEquals("Fixture User", request.body.name); assertEquals("fixture@example.com", request.body.email)
            assertEquals(72.55, request.body.targetWeight, 0.0); assertEquals("2000-02-29", request.body.dateOfBirth)
            assertEquals("  Fixture-password  ", request.body.password); request.fail(409)
        }
    }
    @Test fun draftDateAndScreenRestoreWithoutPasswordOrAutomaticPost(): Unit = runBlocking {
        Fixture(screen = "notification").use { f ->
            f.fill(); f.model.register(); val old = f.request()
            Fixture(f.snapshot()).use { restored ->
                assertEquals("72,55", restored.model.state.value.fields[Field.WEIGHT]); assertEquals(LocalDate.of(2000, 2, 29), restored.model.state.value.date)
                assertEquals("", restored.model.state.value.password); assertEquals(Issue.UNCERTAIN, restored.model.state.value.issue)
                assertEquals("notification", restored.model.screen); assertTrue(restored.requests.tryReceive().isFailure)
            }
            assertFalse(f.saved.keys().map { f.saved.get<Any?>(it) }.contains("  Fixture-password  ")); old.fail(503)
        }
    }
    @Test fun sendingAndSuccessfulRegistrationCannotDuplicateAndNavigationIsSingle(): Unit = runBlocking {
        Fixture(screen = "notification").use { f ->
            f.fill(); f.model.register(); val request = f.request()
            f.model.register(); f.model.edit(Field.NAME, "Other"); assertTrue(f.requests.tryReceive().isFailure)
            assertEquals("  Fixture User  ", f.model.state.value.fields[Field.NAME])
            request.success(); assertEquals(1, f.session.commits); assertEquals("", f.model.state.value.password)
            assertEquals("notification", f.model.takeDestination()); assertNull(f.model.takeDestination())
            f.model.register(); assertTrue(f.requests.tryReceive().isFailure)
            Fixture(f.snapshot(), f.session).use { restored -> assertEquals("notification", restored.model.takeDestination()); assertTrue(restored.requests.tryReceive().isFailure) }
        }
    }
    @Test fun conflictRateLimitRejectedAndUnknownOutcomesAllowOnlyExplicitRetry(): Unit = runBlocking {
        for ((code, issue) in listOf(409 to Issue.CONFLICT, 429 to Issue.RATE_LIMITED, 422 to Issue.REJECTED, 408 to Issue.UNCERTAIN, 503 to Issue.UNCERTAIN)) Fixture().use { f ->
            f.fill(); f.model.register(); f.request().fail(code)
            assertEquals(issue, f.model.state.value.issue); assertTrue(f.model.state.value.editable); assertEquals(0, f.session.commits)
            f.model.register(); f.request().success(); assertEquals(1, f.session.commits)
        }
    }
    @Test fun createdAccountWithStorageFailureDoesNotPostAgainAndCanGoToLogin(): Unit = runBlocking {
        Fixture().use { f ->
            f.fill(); f.session.fail = true; f.model.register(); f.request().success()
            assertEquals(Issue.STORAGE, f.model.state.value.issue); assertTrue(f.model.state.value.created)
            assertFalse(f.model.state.value.editable); f.model.register(); assertTrue(f.requests.tryReceive().isFailure)
            Fixture(f.snapshot()).use { restored -> assertEquals(Issue.STORAGE, restored.model.state.value.issue); assertFalse(restored.model.state.value.editable); assertTrue(restored.requests.tryReceive().isFailure) }
            assertTrue(f.model.recoverLogin()); assertFalse(f.model.state.value.sessionValid)
        }
    }
    @Test fun partialStorageFailureNeverClearsAChangedSession(): Unit = runBlocking {
        Fixture().use { f ->
            f.fill(); f.session.fail = true; f.session.partial = true; f.model.register(); f.request().success()
            assertEquals(Issue.STORAGE, f.model.state.value.issue); assertNull(f.model.takeDestination())
            assertFalse(f.model.recoverLogin()); assertEquals("partial", f.session.id)
        }
    }
    @Test fun otherSessionDuringPostInvalidatesDraftAndLateCredentialsCannotReplaceIt(): Unit = runBlocking {
        Fixture().use { f ->
            f.fill(); f.model.register(); val old = f.request(); f.session.change("other"); old.success()
            assertFalse(f.model.state.value.sessionValid); assertEquals("other", f.session.id); assertEquals(0, f.session.commits)
            assertEquals("", f.model.state.value.password); assertNull(f.model.takeDestination()); assertFalse(f.model.recoverLogin())
        }
    }
    @Test fun epochAndAtomicCommitRaceProtectAnonymousSession(): Unit = runBlocking {
        Fixture().use { f ->
            f.fill(); f.model.register(); val old = f.request(); f.session.version += 2; old.success()
            assertEquals(0, f.session.commits); assertFalse(f.model.state.value.sessionValid)
        }
        Fixture().use { f ->
            f.fill(); f.session.race = true; f.model.register(); f.request().success()
            assertEquals("other", f.session.id); assertFalse(f.model.state.value.sessionValid); assertEquals(0, f.session.commits)
        }
    }
    @Test fun knownExistingOwnerMayRegisterAndTokenRotationDoesNotInvalidateForm(): Unit = runBlocking {
        Fixture(session = Session().apply { id = "existing" }).use { f ->
            f.fill(); f.session.change("existing"); assertTrue(f.model.state.value.sessionValid)
            f.model.register(); f.request().success(); assertEquals("new-1", f.session.id); assertEquals("heart", f.model.takeDestination())
        }
    }
    @Test fun savedDraftCannotMoveToAnotherOwnerAndClearedScopeIgnoresReply(): Unit = runBlocking {
        Fixture().use { f ->
            f.fill(); Fixture(f.snapshot(), Session().apply { id = "other" }).use { restored ->
                assertFalse(restored.model.state.value.sessionValid); assertTrue(restored.model.state.value.fields.isEmpty())
                assertTrue(restored.requests.tryReceive().isFailure)
            }
        }
        val f = Fixture(); f.fill(); f.model.register(); val old = f.request(); f.close(); old.success()
        assertEquals(0, f.session.commits); assertNull(f.model.takeDestination())
    }
}
