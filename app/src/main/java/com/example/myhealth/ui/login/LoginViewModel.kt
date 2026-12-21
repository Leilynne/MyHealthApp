package com.example.myhealth.ui.login

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class LoginViewModel(
    private val saved: SavedStateHandle,
    private val session: LoginSession,
    private val source: LoginSource,
    initialScreen: String? = null,
    scope: CoroutineScope? = null,
    initialEmail: String? = null,
) : ViewModel() {
    enum class Issue { REJECTED, NETWORK, SERVER, INVALID_RESPONSE, STORAGE, INTERRUPTED, RATE_LIMITED }
    // A regular class prevents the password from appearing in generated diagnostic strings.
    class UiState(val email: String = "", val password: String = "", val sending: Boolean = false,
        val emailError: Boolean = false, val passwordError: Boolean = false, val issue: Issue? = null, val destinationSession: String? = null) {
        val editable get() = !sending && destinationSession == null
        fun copy(email: String = this.email, password: String = this.password, sending: Boolean = this.sending,
            emailError: Boolean = this.emailError, passwordError: Boolean = this.passwordError,
            issue: Issue? = this.issue, destinationSession: String? = this.destinationSession) =
            UiState(email, password, sending, emailError, passwordError, issue, destinationSession)
    }
    private val workScope = scope ?: viewModelScope
    private var request: Job? = null
    private var generation = 0L
    private var attemptEpoch = 0L
    private var committing = false
    private var failedCommitSession: String? = null
    private var navigationTaken = false
    val screen: String = (saved.get<String>("screen") ?: initialScreen).let { if (it == "notification") it else "heart" }
    private val existing = session.currentId()
    private val mutableState = MutableStateFlow(if (existing != null) UiState(destinationSession = existing) else UiState(
        email = saved.get<String>("email") ?: initialEmail.orEmpty(), issue = if (saved.get<Boolean>("sending") == true) Issue.INTERRUPTED else null))
    val state = mutableState.asStateFlow()
    init {
        saved["screen"] = screen; saved["sending"] = false
        if (state.value.destinationSession != null) clearDraft()
        workScope.launch { session.changes.collect { checkSession() } }
    }
    private fun clearDraft() { saved.remove<String>("email"); saved["sending"] = false }
    fun checkSession() {
        if (committing) return
        val current = session.currentId()
        if (current != null && current == failedCommitSession) return
        val interrupted = state.value.sending && session.epoch != attemptEpoch
        if (current == state.value.destinationSession && !interrupted) return
        generation++; request?.cancel(); failedCommitSession = null; navigationTaken = false
        clearDraft()
        mutableState.value = UiState(destinationSession = current, issue = if (interrupted && current == null) Issue.INTERRUPTED else null)
    }
    fun editEmail(value: String) {
        checkSession()
        if (!state.value.editable || value == state.value.email) return
        saved["email"] = value
        mutableState.value = state.value.copy(email = value, emailError = false, issue = null)
    }
    fun editPassword(value: String) {
        checkSession()
        if (!state.value.editable || value == state.value.password) return
        mutableState.value = state.value.copy(password = value, passwordError = false, issue = null)
    }
    fun login() {
        checkSession()
        val s = state.value
        if (!s.editable) return
        val email = s.email.trim()
        val emailInvalid = !EMAIL.matches(email)
        val passwordInvalid = s.password.isEmpty()
        mutableState.value = s.copy(emailError = emailInvalid, passwordError = passwordInvalid, issue = null)
        if (emailInvalid || passwordInvalid) return
        val expected = session.currentId()
        val expectedEpoch = session.epoch
        attemptEpoch = expectedEpoch
        val revision = ++generation
        saved["sending"] = true
        mutableState.value = state.value.copy(sending = true)
        request = workScope.launch {
            try {
                val credentials = source.authenticate(email, s.password)
                if (!workScope.isActive || revision != generation) return@launch
                if (session.currentId() != expected || session.epoch != expectedEpoch) { checkSession(); return@launch }
                committing = true
                try {
                    val owner = session.establish(expected, credentials)
                    if (owner == null) { checkSessionAfterCommit(); return@launch }
                    failedCommitSession = null; navigationTaken = false; clearDraft()
                    mutableState.value = UiState(destinationSession = owner)
                } catch (_: IOException) {
                    failedCommitSession = session.currentId()
                    failed(Issue.STORAGE)
                } finally { committing = false }
            } catch (error: CancellationException) { throw error
            } catch (error: LoginRepository.Failure) {
                if (workScope.isActive && revision == generation) {
                    checkSession()
                    if (revision == generation) failed(when (error) {
                        is LoginRepository.Failure.Network -> Issue.NETWORK
                        is LoginRepository.Failure.InvalidResponse -> Issue.INVALID_RESPONSE
                        is LoginRepository.Failure.Http -> when (error.code) { 400, 401, 403 -> Issue.REJECTED; 429 -> Issue.RATE_LIMITED; else -> Issue.SERVER }
                    })
                }
            }
        }
    }
    private fun checkSessionAfterCommit() {
        committing = false; checkSession()
        if (state.value.sending) failed(Issue.INTERRUPTED)
    }
    private fun failed(issue: Issue) {
        saved["sending"] = false
        mutableState.value = state.value.copy(sending = false, issue = issue)
    }
    fun takeDestination(): String? {
        checkSession()
        if (state.value.destinationSession == null || navigationTaken || !workScope.isActive) return null
        navigationTaken = true
        return screen
    }
    fun canRegister(): Boolean { checkSession(); return state.value.editable }
    companion object { private val EMAIL = Regex("[^\\s@]+@[^\\s@]+\\.[^\\s@]+") }
}
