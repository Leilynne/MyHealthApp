package com.example.myhealth.ui.activity

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.myhealth.ui.diary.CatalogSession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class NewExerciseViewModel(
    private val saved: SavedStateHandle,
    private val session: CatalogSession,
    private val create: suspend (ExerciseDraft, String) -> Int,
    scope: CoroutineScope? = null,
) : ViewModel() {
    enum class Field { NAME, DESCRIPTION, KCAL }
    enum class Submission { IDLE, SAVING, FAILED, UNCERTAIN, SUCCEEDED }
    data class UiState(
        val fields: Map<Field, String> = emptyMap(),
        val errors: Set<Field> = emptySet(),
        val submission: Submission = Submission.IDLE,
        val resultId: Int? = null,
        val sessionValid: Boolean = true,
    ) {
        val editable get() = sessionValid && submission != Submission.SAVING && submission != Submission.SUCCEEDED
    }

    private val workScope = scope ?: viewModelScope
    private val owner: String? = if (saved.contains("owner")) saved["owner"] else session.currentId()
    private var submissionJob: Job? = null
    private val mutableState = MutableStateFlow(UiState(
        fields = Field.entries.associateWith { saved.get<String>(it.name).orEmpty() },
        submission = saved.get<String>("submission")?.let { value -> Submission.entries.find { it.name == value } }
            ?.let { if (it == Submission.SAVING) Submission.UNCERTAIN else it } ?: Submission.IDLE,
        resultId = saved["result"],
        sessionValid = owner != null && owner == session.currentId(),
    ))
    val state = mutableState.asStateFlow()

    init {
        saved["owner"] = owner
        saved["submission"] = state.value.submission.name
        if (!state.value.sessionValid) invalidate()
        workScope.launch { session.changes.collect { checkSession() } }
    }

    fun checkSession(): Boolean {
        if (!state.value.sessionValid) return false
        if (owner == null || owner != session.currentId()) { invalidate(); return false }
        return true
    }
    private fun invalidate() {
        mutableState.value = UiState(sessionValid = false)
        submissionJob?.cancel()
        Field.entries.forEach { saved.remove<String>(it.name) }
        saved.remove<Int>("result")
        saved["submission"] = Submission.IDLE.name
    }
    private fun accept() = workScope.isActive && checkSession()

    fun edit(field: Field, value: String) {
        if (!checkSession() || !state.value.editable || state.value.fields[field] == value) return
        saved[field.name] = value
        mutableState.value = state.value.copy(fields = state.value.fields + (field to value), errors = state.value.errors - field)
    }

    fun save() {
        if (!checkSession() || !state.value.editable) return
        val fields = state.value.fields
        val name = fields[Field.NAME].orEmpty().trim()
        val description = fields[Field.DESCRIPTION].orEmpty().trim()
        // Integer API: reject fractions, signs, exponent notation and overflow without rounding.
        val kcalText = fields[Field.KCAL].orEmpty().trim()
        val kcal = kcalText.takeIf { it.matches(Regex("[0-9]+")) }?.toIntOrNull()?.takeIf { it > 0 }
        val errors = buildSet {
            if (name.isEmpty() || name.length > 255) add(Field.NAME)
            if (description.isEmpty() || description.length > 255) add(Field.DESCRIPTION)
            if (kcal == null) add(Field.KCAL)
        }
        mutableState.value = state.value.copy(errors = errors)
        if (errors.isNotEmpty()) return
        submitState(Submission.SAVING)
        submissionJob = workScope.launch {
            try {
                val id = create(ExerciseDraft(name, description, kcal!!), owner!!)
                if (accept()) {
                    if (id <= 0) throw ExerciseCreationRepository.Failure.InvalidResponse()
                    saved["result"] = id
                    mutableState.value = state.value.copy(resultId = id)
                    submitState(Submission.SUCCEEDED)
                }
            } catch (error: CancellationException) { throw error
            } catch (error: ExerciseCreationRepository.Failure) {
                if (error is ExerciseCreationRepository.Failure.SessionChanged) invalidate()
                else if (accept()) {
                    // A lost response or server error can follow a committed POST. Never retry automatically.
                    val rejected = error is ExerciseCreationRepository.Failure.Http && error.code in 400..499 && error.code != 408
                    submitState(if (rejected) Submission.FAILED else Submission.UNCERTAIN)
                }
            }
        }
    }

    fun pendingResult(): Int? = if (checkSession() && state.value.submission == Submission.SUCCEEDED) state.value.resultId else null
    fun resultHandled() {
        if (!checkSession()) return
        saved.remove<Int>("result")
        mutableState.value = state.value.copy(resultId = null)
    }
    private fun submitState(value: Submission) {
        saved["submission"] = value.name
        mutableState.value = state.value.copy(submission = value)
    }
}
