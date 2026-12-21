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

class ExerciseDetailViewModel(
    private val saved: SavedStateHandle,
    private val session: CatalogSession,
    private val source: ExerciseDetailSource,
    exerciseId: Int,
    scope: CoroutineScope? = null,
) : ViewModel() {
    enum class Submission { IDLE, SAVING, FAILED, UNCERTAIN, SUCCEEDED }
    data class UiState(
        val exerciseId: Int? = null,
        val exercise: ExerciseDetailSource.Exercise? = null,
        val hours: Int = 0,
        val minutes: Int = 0,
        val durationError: Boolean = false,
        val loading: Boolean = false,
        val loadError: ExerciseDetailRepository.Failure? = null,
        val submission: Submission = Submission.IDLE,
        val sessionValid: Boolean = true,
    ) {
        val durationMinutes get() = hours * 60 + minutes
        // Match the server's integer totalKcal; use Long before multiplication to avoid overflow.
        val calories: Long? get() = exercise?.let { it.kcalPerHour.toLong() * durationMinutes / 60 }
        val editable get() = sessionValid && exerciseId != null && submission != Submission.SAVING && submission != Submission.SUCCEEDED
        val canSave get() = editable && !loading && exercise != null
    }
    private val workScope = scope ?: viewModelScope
    private val owner: String? = if (saved.contains("owner")) saved["owner"] else session.currentId()
    private val jobs = mutableListOf<Job>()
    private val mutableState = MutableStateFlow(UiState(
        exerciseId = (saved.get<Int>("exerciseId") ?: exerciseId).takeIf { it > 0 },
        hours = (saved.get<Int>("hours") ?: 0).coerceIn(0, 23),
        minutes = (saved.get<Int>("minutes") ?: 0).coerceIn(0, 59),
        submission = saved.get<String>("submission")?.let { value -> Submission.entries.find { it.name == value } }
            ?.let { if (it == Submission.SAVING) Submission.UNCERTAIN else it } ?: Submission.IDLE,
        sessionValid = owner != null && owner == session.currentId(),
    ))
    val state = mutableState.asStateFlow()

    init {
        saved["owner"] = owner
        saved["exerciseId"] = state.value.exerciseId
        saved["submission"] = state.value.submission.name
        if (!state.value.sessionValid) invalidate() else retry()
        workScope.launch { session.changes.collect { checkSession() } }
    }
    fun checkSession(): Boolean {
        if (!state.value.sessionValid) return false
        if (owner == null || owner != session.currentId()) { invalidate(); return false }
        return true
    }
    private fun invalidate() {
        mutableState.value = UiState(sessionValid = false)
        jobs.forEach { it.cancel() }
        listOf("exerciseId", "hours", "minutes", "submission").forEach { saved.remove<Any>(it) }
    }
    private fun accept() = workScope.isActive && checkSession()

    fun setDuration(hours: Int, minutes: Int) {
        if (!checkSession() || !state.value.editable || hours !in 0..23 || minutes !in 0..59) return
        saved["hours"] = hours; saved["minutes"] = minutes
        mutableState.value = state.value.copy(hours = hours, minutes = minutes, durationError = false)
    }
    fun retry() {
        if (!checkSession() || state.value.exerciseId == null || state.value.loading || state.value.submission == Submission.SAVING) return
        mutableState.value = state.value.copy(loading = true, loadError = null)
        jobs += workScope.launch {
            try {
                val exercise = source.load(state.value.exerciseId!!, owner!!)
                if (accept()) mutableState.value = state.value.copy(exercise = exercise, loading = false)
            } catch (error: CancellationException) { throw error
            } catch (error: ExerciseDetailRepository.Failure) {
                if (accept()) {
                    if (error is ExerciseDetailRepository.Failure.SessionChanged) invalidate()
                    else mutableState.value = state.value.copy(exercise = null, loading = false, loadError = error)
                }
            }
        }
    }
    fun save() {
        if (!checkSession() || !state.value.canSave) return
        if (state.value.durationMinutes <= 0) {
            mutableState.value = state.value.copy(durationError = true)
            return
        }
        val id = state.value.exerciseId!!
        val duration = state.value.durationMinutes
        submitState(Submission.SAVING)
        jobs += workScope.launch {
            try {
                source.save(id, duration, owner!!)
                if (accept()) submitState(Submission.SUCCEEDED)
            } catch (error: CancellationException) { throw error
            } catch (error: ExerciseDetailRepository.Failure) {
                if (accept()) {
                    if (error is ExerciseDetailRepository.Failure.SessionChanged) invalidate()
                    else {
                        val rejected = error is ExerciseDetailRepository.Failure.Http && error.code in 400..499 && error.code != 408
                        submitState(if (rejected) Submission.FAILED else Submission.UNCERTAIN)
                    }
                }
            }
        }
    }
    /** Keep the saved submission guard, but deliver its confirmation only once. */
    fun takeSuccessNotice(): Boolean {
        if (!checkSession() || state.value.submission != Submission.SUCCEEDED || saved.get<Boolean>("successNotified") == true) return false
        saved["successNotified"] = true
        return true
    }
    private fun submitState(value: Submission) {
        if (value == Submission.SAVING) saved["successNotified"] = false
        saved["submission"] = value.name
        mutableState.value = state.value.copy(submission = value)
    }
}
