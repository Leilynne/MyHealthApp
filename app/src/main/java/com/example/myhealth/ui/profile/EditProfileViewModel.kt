package com.example.myhealth.ui.profile

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.myhealth.ui.diary.CatalogSession
import com.example.myhealth.validation.DecimalInput
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class EditProfileViewModel(
    private val saved: SavedStateHandle,
    private val session: CatalogSession,
    private val source: ProfileEditSource,
    scope: CoroutineScope? = null,
    private val today: () -> LocalDate = { LocalDate.now() },
) : ViewModel() {
    enum class Field { NAME, HEIGHT, WEIGHT, PASSWORD, DATE }
    enum class Submission { IDLE, SAVING, FAILED, UNCERTAIN, SUCCEEDED }
    data class Completion(val owner: String, val passwordChanged: Boolean)
    // Password lives only in this in-memory state; never in SavedStateHandle or View state.
    class UiState(
        val sessionValid: Boolean, val loaded: Boolean = false, val loading: Boolean = false,
        val name: String = "", val height: String = "", val weight: String = "", val password: String = "",
        val date: LocalDate? = null, val errors: Map<Field, String> = emptyMap(),
        val loadError: ProfileRepository.Failure? = null, val submission: Submission = Submission.IDLE,
        val passwordChanged: Boolean = false,
    ) {
        val editable get() = sessionValid && loaded && submission != Submission.SAVING && submission != Submission.SUCCEEDED
        fun copy(sessionValid: Boolean = this.sessionValid, loaded: Boolean = this.loaded, loading: Boolean = this.loading,
            name: String = this.name, height: String = this.height, weight: String = this.weight, password: String = this.password,
            date: LocalDate? = this.date, errors: Map<Field, String> = this.errors, loadError: ProfileRepository.Failure? = this.loadError,
            submission: Submission = this.submission, passwordChanged: Boolean = this.passwordChanged) =
            UiState(sessionValid, loaded, loading, name, height, weight, password, date, errors, loadError, submission, passwordChanged)
    }
    private val workScope = scope ?: viewModelScope
    private val owner = if (saved.contains("owner")) saved.get<String>("owner") else session.currentId()
    private var readJob: Job? = null
    private var saveJob: Job? = null
    private var generation = 0L
    private var completionTaken = false
    private val mutableState = MutableStateFlow(UiState(owner != null && owner == session.currentId(),
        loaded = saved.get<Boolean>("loaded") ?: false,
        name = saved.get<String>("name").orEmpty(), height = saved.get<String>("height").orEmpty(), weight = saved.get<String>("weight").orEmpty(),
        date = saved.get<String>("date")?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
        submission = saved.get<String>("submission")?.let { value -> Submission.entries.find { it.name == value } }
            ?.let { if (it == Submission.SAVING) Submission.UNCERTAIN else it } ?: Submission.IDLE,
        passwordChanged = saved.get<Boolean>("passwordChanged") ?: false,
    ))
    val state = mutableState.asStateFlow()
    init {
        saved["owner"] = owner
        if (!checkSession()) invalidate() else { persist(); if (!state.value.loaded) retryLoad() }
        workScope.launch { session.changes.collect { checkSession() } }
    }
    fun checkSession(): Boolean {
        if (!state.value.sessionValid) return false
        if (owner == null || owner != session.currentId()) { invalidate(); return false }
        return true
    }
    private fun invalidate() {
        generation++; readJob?.cancel(); saveJob?.cancel()
        mutableState.value = UiState(false)
        listOf("name", "height", "weight", "date", "loaded", "submission", "passwordChanged").forEach { saved.remove<Any>(it) }
    }
    private fun accept(revision: Long) = workScope.isActive && checkSession() && generation == revision
    private fun persist() {
        val s = state.value
        saved["name"] = s.name; saved["height"] = s.height; saved["weight"] = s.weight; saved["date"] = s.date?.toString()
        saved["loaded"] = s.loaded; saved["submission"] = s.submission.name; saved["passwordChanged"] = s.passwordChanged
    }
    fun retryLoad() {
        if (!checkSession() || state.value.loaded || state.value.loading) return
        val revision = ++generation
        mutableState.value = state.value.copy(loading = true, loadError = null)
        readJob = workScope.launch {
            try {
                val profile = source.load(owner!!)
                if (accept(revision)) {
                    mutableState.value = state.value.copy(loaded = true, loading = false, name = profile.name.orEmpty(), height = profile.height.toString(),
                        weight = DecimalInput.format(profile.targetWeight), date = profile.birthDate)
                    persist()
                }
            } catch (error: CancellationException) { throw error
            } catch (error: ProfileRepository.Failure) {
                if (accept(revision)) mutableState.value = state.value.copy(loading = false, loadError = error)
            }
        }
    }
    fun edit(field: Field, value: String) {
        if (!checkSession() || !state.value.editable) return
        val s = state.value
        val next = when (field) {
            Field.NAME -> s.copy(name = value)
            Field.HEIGHT -> s.copy(height = value)
            Field.WEIGHT -> s.copy(weight = value)
            Field.PASSWORD -> s.copy(password = value)
            Field.DATE -> return
        }
        mutableState.value = next.copy(errors = s.errors - field, submission = if (s.submission == Submission.UNCERTAIN) s.submission else Submission.IDLE)
        persist()
    }
    fun selectDate(date: LocalDate, account: String?) {
        if (!checkSession() || account != owner || !state.value.editable) return
        mutableState.value = state.value.copy(date = date, errors = state.value.errors - Field.DATE,
            submission = if (state.value.submission == Submission.UNCERTAIN) Submission.UNCERTAIN else Submission.IDLE)
        persist()
    }
    fun account(): String? = if (checkSession()) owner else null
    fun save() {
        if (!checkSession() || !state.value.editable) return
        val s = state.value; val errors = mutableMapOf<Field, String>()
        val name = s.name.trim()
        if (name.length < 2) errors[Field.NAME] = "name"
        if (s.date == null) errors[Field.DATE] = "date_required" else if (s.date.isAfter(today())) errors[Field.DATE] = "date_future"
        val height = try { DecimalInput.positiveInt(s.height) } catch (error: IllegalArgumentException) { errors[Field.HEIGHT] = error.message.orEmpty(); null }
        val weight = try { DecimalInput.parse(s.weight) } catch (error: IllegalArgumentException) { errors[Field.WEIGHT] = error.message.orEmpty(); null }
        if (s.password.isNotEmpty() && s.password.length < 8) errors[Field.PASSWORD] = "password"
        mutableState.value = s.copy(errors = errors.toMap())
        if (errors.isNotEmpty()) return
        val revision = ++generation
        val update = ProfileEditSource.Update(name, s.date!!, height!!, weight!!, s.password.takeUnless { it.isEmpty() })
        mutableState.value = state.value.copy(submission = Submission.SAVING, passwordChanged = update.password != null)
        persist()
        saveJob = workScope.launch {
            try {
                source.save(update, owner!!)
                if (accept(revision)) { mutableState.value = state.value.copy(submission = Submission.SUCCEEDED, password = ""); persist() }
            } catch (error: CancellationException) { throw error
            } catch (error: ProfileRepository.Failure) {
                if (accept(revision)) {
                    val rejected = error is ProfileRepository.Failure.Http && error.code in 400..499 && error.code != 408
                    mutableState.value = state.value.copy(submission = if (rejected) Submission.FAILED else Submission.UNCERTAIN)
                    persist()
                }
            }
        }
    }
    fun takeCompletion(): Completion? {
        if (!checkSession() || state.value.submission != Submission.SUCCEEDED || completionTaken) return null
        completionTaken = true
        return Completion(owner!!, state.value.passwordChanged)
    }
}
