package com.example.myhealth.ui.registration

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.myhealth.models.RegisterRequest
import com.example.myhealth.ui.login.LoginSession
import com.example.myhealth.validation.DecimalInput
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class RegistrationViewModel(
    private val saved: SavedStateHandle,
    private val session: LoginSession,
    private val source: RegistrationSource,
    initialScreen: String? = null,
    scope: CoroutineScope? = null,
    private val today: () -> LocalDate = { LocalDate.now() },
) : ViewModel() {
    enum class Field { NAME, EMAIL, HEIGHT, WEIGHT, PASSWORD, DATE }
    enum class Issue { CONFLICT, REJECTED, RATE_LIMITED, UNCERTAIN, STORAGE }
    // No generated toString with the password. Credentials never enter UI or saved state.
    class UiState(val sessionValid: Boolean = true, val fields: Map<Field, String> = emptyMap(), val password: String = "",
        val date: LocalDate? = null, val errors: Map<Field, String> = emptyMap(), val sending: Boolean = false,
        val issue: Issue? = null, val created: Boolean = false, val destinationSession: String? = null) {
        val editable get() = sessionValid && !sending && !created && destinationSession == null
        val canLogin get() = sessionValid && !sending && destinationSession == null
        fun copy(sessionValid: Boolean = this.sessionValid, fields: Map<Field, String> = this.fields, password: String = this.password,
            date: LocalDate? = this.date, errors: Map<Field, String> = this.errors, sending: Boolean = this.sending,
            issue: Issue? = this.issue, created: Boolean = this.created, destinationSession: String? = this.destinationSession) =
            UiState(sessionValid, fields, password, date, errors, sending, issue, created, destinationSession)
    }
    private val workScope = scope ?: viewModelScope
    private val owner = if (saved.contains("owner")) saved.get<String>("owner") else session.currentId()
    private var request: Job? = null
    private var generation = 0L
    private val anonymousEpoch = session.epoch
    private var committing = false
    private var navigationTaken = false
    private var failedCommitSession: String? = null
    val screen = (saved.get<String>("screen") ?: initialScreen).let { if (it == "notification") it else "heart" }
    private val restoredDestination = saved.get<String>("destination")
    private val mutableState = MutableStateFlow(UiState(sessionValid = (restoredDestination ?: owner) == session.currentId(),
        fields = listOf(Field.NAME, Field.EMAIL, Field.HEIGHT, Field.WEIGHT).associateWith { saved.get<String>(it.name).orEmpty() },
        date = saved.get<String>("date")?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
        issue = if (restoredDestination != null) null else if (saved.get<Boolean>("created") == true) Issue.STORAGE
            else if (saved.get<Boolean>("sending") == true) Issue.UNCERTAIN else saved.get<String>("issue")?.let { name -> Issue.entries.find { it.name == name } },
        created = saved.get<Boolean>("created") ?: false, destinationSession = restoredDestination))
    val state = mutableState.asStateFlow()
    init {
        saved["owner"] = owner; saved["screen"] = screen
        if (!state.value.sessionValid) invalidate() else persist()
        workScope.launch { session.changes.collect { checkSession() } }
    }
    private fun persist() {
        val s = state.value
        s.fields.forEach { (field, value) -> if (field != Field.PASSWORD) saved[field.name] = value }
        saved["date"] = s.date?.toString(); saved["sending"] = s.sending; saved["created"] = s.created; saved["issue"] = s.issue?.name
    }
    private fun clearDraft() {
        listOf(Field.NAME, Field.EMAIL, Field.HEIGHT, Field.WEIGHT).forEach { saved.remove<String>(it.name) }
        listOf("date", "sending", "created", "destination", "issue").forEach { saved.remove<Any>(it) }
    }
    private fun invalidate() {
        generation++; request?.cancel(); clearDraft()
        mutableState.value = UiState(sessionValid = false)
    }
    fun checkSession(): Boolean {
        if (!state.value.sessionValid) return false
        if (committing) return true
        val current = session.currentId()
        if (current != null && current == failedCommitSession && state.value.issue == Issue.STORAGE) return true
        val expected = state.value.destinationSession ?: owner
        if (current != expected || state.value.destinationSession == null && owner == null && session.epoch != anonymousEpoch) {
            invalidate(); return false
        }
        return true
    }
    fun edit(field: Field, value: String) {
        if (!checkSession() || !state.value.editable || field == Field.DATE) return
        val s = state.value
        val issue = if (s.issue == Issue.UNCERTAIN) s.issue else null
        mutableState.value = if (field == Field.PASSWORD) s.copy(password = value, errors = s.errors - field, issue = issue)
            else s.copy(fields = s.fields + (field to value), errors = s.errors - field, issue = issue)
        persist()
    }
    fun selectDate(value: LocalDate) {
        if (!checkSession() || !state.value.editable) return
        mutableState.value = state.value.copy(date = value, errors = state.value.errors - Field.DATE)
        persist()
    }
    fun register() {
        if (!checkSession() || !state.value.editable) return
        val s = state.value; val errors = mutableMapOf<Field, String>()
        val name = s.fields[Field.NAME].orEmpty().trim(); val email = s.fields[Field.EMAIL].orEmpty().trim()
        if (name.length < 2) errors[Field.NAME] = "name"
        if (!EMAIL.matches(email)) errors[Field.EMAIL] = "email"
        if (s.password.length < 8) errors[Field.PASSWORD] = "password"
        if (s.date == null) errors[Field.DATE] = "date_required" else if (s.date.isAfter(today())) errors[Field.DATE] = "date_future"
        val height = try { DecimalInput.positiveInt(s.fields[Field.HEIGHT].orEmpty()) } catch (error: IllegalArgumentException) { errors[Field.HEIGHT] = error.message.orEmpty(); null }
        val weight = try { DecimalInput.parse(s.fields[Field.WEIGHT].orEmpty()) } catch (error: IllegalArgumentException) { errors[Field.WEIGHT] = error.message.orEmpty(); null }
        mutableState.value = s.copy(errors = errors.toMap())
        if (errors.isNotEmpty()) return
        val revision = ++generation
        mutableState.value = state.value.copy(sending = true, issue = null); persist()
        val body = RegisterRequest(email, name, height!!, weight!!, s.date.toString(), s.password)
        request = workScope.launch {
            try {
                val credentials = source.create(body)
                if (!workScope.isActive || revision != generation || !checkSession()) return@launch
                // Persist only the fact that account creation was acknowledged, never its credentials.
                mutableState.value = state.value.copy(created = true); persist()
                committing = true
                try {
                    val next = session.establish(owner, credentials)
                    if (next == null) { invalidate(); return@launch }
                    clearDraft(); saved["destination"] = next; saved["created"] = true; navigationTaken = false
                    mutableState.value = UiState(created = true, destinationSession = next)
                } catch (_: IOException) {
                    failedCommitSession = session.currentId()
                    mutableState.value = state.value.copy(sending = false, password = "", issue = Issue.STORAGE); persist()
                } finally { committing = false }
            } catch (error: CancellationException) { throw error
            } catch (error: RegistrationRepository.Failure) {
                if (!workScope.isActive || revision != generation || !checkSession()) return@launch
                val issue = if (error is RegistrationRepository.Failure.Http) when (error.code) {
                    409 -> Issue.CONFLICT
                    429 -> Issue.RATE_LIMITED
                    in 400..499 -> if (error.code == 408) Issue.UNCERTAIN else Issue.REJECTED
                    else -> Issue.UNCERTAIN
                } else Issue.UNCERTAIN
                mutableState.value = state.value.copy(sending = false, issue = issue); persist()
            }
        }
    }
    fun takeDestination(): String? {
        if (!checkSession() || state.value.destinationSession == null || navigationTaken || !workScope.isActive) return null
        navigationTaken = true; return screen
    }
    fun recoverLogin(): Boolean {
        if (!checkSession() || !state.value.canLogin) return false
        committing = true
        return try {
            if (!session.clearIfCurrent(owner)) { invalidate(); false } else { invalidate(); true }
        } finally { committing = false }
    }
    companion object { private val EMAIL = Regex("[^\\s@]+@[^\\s@]+\\.[^\\s@]+") }
}
