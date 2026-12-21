package com.example.myhealth.ui.login

import androidx.lifecycle.SavedStateHandle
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

class LoginViewModelTest {
    private class Session : LoginSession {
        var id: String? = null
        var changesSeen = 0L
        override val epoch get() = changesSeen
        var commits = 0
        var stored: LoginSource.Credentials? = null
        var fail = false
        var partial = false
        var race = false
        override fun currentId() = id
        override val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 10)
        fun change(value: String?) { changesSeen++; id = value; changes.tryEmit(Unit) }
        override fun establish(expected: String?, credentials: LoginSource.Credentials): String? {
            if (race) { change("external"); return null }
            if (expected != id) return null
            if (fail) { if (partial) change("partial"); throw IOException("storage failed") }
            stored = credentials; commits++; change("session-$commits"); return id
        }
    }
    private data class Login(val email: String, val password: String, val continuation: Continuation<LoginSource.Credentials>) {
        fun success() = continuation.resume(LoginSource.Credentials("fixture-access", "fixture-refresh"))
        fun fail(code: Int = 401) = continuation.resumeWithException(LoginRepository.Failure.Http(code))
    }
    private class Fixture(val saved: SavedStateHandle = SavedStateHandle(), val session: Session = Session(), screen: String? = null) : Closeable {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val requests = Channel<Login>(Channel.UNLIMITED)
        val model = LoginViewModel(saved, session, object : LoginSource {
            override suspend fun authenticate(email: String, password: String): LoginSource.Credentials = suspendCoroutine { requests.trySend(Login(email, password, it)) }
        }, screen, scope)
        suspend fun request() = withTimeout(2000) { requests.receive() }
        fun fill() { model.editEmail("  fixture@example.com  "); model.editPassword("  Fixture-password  ") }
        fun snapshot() = SavedStateHandle(saved.keys().associateWith { saved.get<Any?>(it) })
        override fun close() { scope.cancel() }
    }
    @Test fun invalidFieldsDoNotAuthenticateAndPasswordIsNotTrimmedOrLengthRestricted(): Unit = runBlocking {
        Fixture().use { f ->
            f.model.login(); assertTrue(f.model.state.value.emailError); assertTrue(f.model.state.value.passwordError)
            f.model.editEmail("invalid"); f.model.editPassword("x"); f.model.login(); assertTrue(f.requests.tryReceive().isFailure)
            f.fill(); f.model.login(); val request = f.request()
            assertEquals("fixture@example.com", request.email); assertEquals("  Fixture-password  ", request.password)
            request.fail()
        }
    }
    @Test fun pendingLoginBlocksDuplicatesEditingAndRegistrationAndSuccessCommitsOnce(): Unit = runBlocking {
        Fixture(screen = "notification").use { f ->
            f.fill(); f.model.login(); val request = f.request()
            f.model.login(); f.model.editPassword("other"); assertFalse(f.model.canRegister()); assertTrue(f.requests.tryReceive().isFailure)
            request.success(); assertEquals(1, f.session.commits); assertEquals("", f.model.state.value.password)
            assertEquals("fixture-access", f.session.stored!!.access)
            assertEquals("notification", f.model.takeDestination()); assertNull(f.model.takeDestination())
            f.model.login(); assertTrue(f.requests.tryReceive().isFailure)
            assertFalse(f.saved.keys().map { f.saved.get<Any?>(it) }.any { it == "fixture-access" || it == "fixture-refresh" || it == "  Fixture-password  " })
        }
    }
    @Test fun restoreKeepsEmailAndScreenButClearsPasswordAndDoesNotResendInterruptedLogin(): Unit = runBlocking {
        Fixture(screen = "notification").use { f ->
            f.fill(); f.model.login(); val old = f.request()
            Fixture(f.snapshot(), screen = "heart").use { restored ->
                assertEquals("  fixture@example.com  ", restored.model.state.value.email)
                assertEquals("", restored.model.state.value.password)
                assertEquals(LoginViewModel.Issue.INTERRUPTED, restored.model.state.value.issue)
                assertEquals("notification", restored.model.screen); assertTrue(restored.requests.tryReceive().isFailure)
            }
            old.fail()
        }
    }
    @Test fun rejectedRateLimitedServerNetworkAndInvalidReplyExposeRetry(): Unit = runBlocking {
        val cases = listOf(401 to LoginViewModel.Issue.REJECTED, 403 to LoginViewModel.Issue.REJECTED,
            429 to LoginViewModel.Issue.RATE_LIMITED, 503 to LoginViewModel.Issue.SERVER)
        for ((code, issue) in cases) Fixture().use { f ->
            f.fill(); f.model.login(); f.request().fail(code)
            assertEquals(issue, f.model.state.value.issue); assertTrue(f.model.state.value.editable); assertEquals(0, f.session.commits)
            f.model.login(); f.request().success(); assertEquals(1, f.session.commits)
        }
        for ((error, issue) in listOf(LoginRepository.Failure.Network(IOException("offline")) to LoginViewModel.Issue.NETWORK,
            LoginRepository.Failure.InvalidResponse() to LoginViewModel.Issue.INVALID_RESPONSE)) Fixture().use { f ->
            f.fill(); f.model.login(); f.request().continuation.resumeWithException(error)
            assertEquals(issue, f.model.state.value.issue); assertEquals(0, f.session.commits)
        }
    }
    @Test fun externalSessionCancelsPendingLoginAndLateCredentialsCannotReplaceIt(): Unit = runBlocking {
        Fixture(screen = "notification").use { f ->
            f.fill(); f.model.login(); val old = f.request()
            f.session.change("external"); old.success()
            assertEquals(0, f.session.commits); assertEquals("external", f.session.id)
            assertEquals("", f.model.state.value.password); assertEquals("notification", f.model.takeDestination())
        }
    }
    @Test fun ownerIsRecheckedAfterResponseEvenWithoutObserverNotification(): Unit = runBlocking {
        Fixture().use { f ->
            f.fill(); f.model.login(); val old = f.request(); f.session.id = "external"; old.success()
            assertEquals(0, f.session.commits); assertEquals("heart", f.model.takeDestination())
        }
    }
    @Test fun atomicCommitRaceKeepsExternalAccountAndStillOpensItsDestination(): Unit = runBlocking {
        Fixture().use { f ->
            f.fill(); f.session.race = true; f.model.login(); f.request().success()
            assertEquals("external", f.session.id); assertEquals(0, f.session.commits); assertEquals("heart", f.model.takeDestination())
        }
    }
    @Test fun storageErrorDoesNotNavigateEvenIfPreferencesChangedInMemoryAndCanRetry(): Unit = runBlocking {
        for (partial in listOf(false, true)) Fixture().use { f ->
            f.fill(); f.session.fail = true; f.session.partial = partial; f.model.login(); f.request().success()
            assertEquals(LoginViewModel.Issue.STORAGE, f.model.state.value.issue); assertNull(f.model.takeDestination())
            f.model.editPassword("another-password"); f.model.checkSession(); assertNull(f.model.takeDestination())
            f.session.fail = false; f.model.login(); f.request().success(); assertEquals("heart", f.model.takeDestination())
        }
    }
    @Test fun existingSessionFastPathAndLogoutClearOldLoginDraft(): Unit = runBlocking {
        Fixture(SavedStateHandle(mapOf("email" to "private@example.com")), Session().apply { id = "existing" }, "notification").use { f ->
            assertTrue(f.requests.tryReceive().isFailure); assertEquals("", f.model.state.value.email)
            assertEquals("notification", f.model.takeDestination()); assertNull(f.model.takeDestination())
            f.session.change(null); assertEquals("", f.model.state.value.email); assertTrue(f.model.state.value.editable)
        }
        Fixture(screen = "unexpected").use { assertEquals("heart", it.model.screen) }
    }
    @Test fun interveningLoginAndLogoutCannotReviveAnOldAnonymousAttempt(): Unit = runBlocking {
        Fixture().use { f ->
            f.fill(); f.model.login(); val old = f.request()
            // Preferences may already contain the final value when queued notifications arrive.
            f.session.id = null; f.session.changesSeen += 2
            old.success()
            assertEquals(0, f.session.commits); assertEquals(LoginViewModel.Issue.INTERRUPTED, f.model.state.value.issue)
            assertNull(f.model.takeDestination()); assertEquals("", f.model.state.value.password)
        }
    }
    @Test fun clearedScopeIgnoresLateSuccessWithoutCommittingTokens(): Unit = runBlocking {
        val f = Fixture(); f.fill(); f.model.login(); val old = f.request(); f.close(); old.success()
        assertEquals(0, f.session.commits); assertNull(f.model.takeDestination())
    }
}
