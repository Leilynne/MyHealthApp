package com.example.myhealth.ui.notification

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

class MedicationEntryViewModel(
    private val saved: SavedStateHandle,
    private val session: CatalogSession,
    private val create: suspend (Int, String, String) -> Int,
    medicineId: Int,
    name: String?,
    description: String?,
    slot: String?,
    initialOwner: String?,
    scope: CoroutineScope? = null,
) : ViewModel() {
    data class Entry(val medicineId: Int, val name: String, val description: String?, val slot: String)
    enum class Submission { IDLE, SAVING, FAILED, UNCERTAIN, SUCCEEDED }
    data class UiState(
        val entry: Entry? = null,
        val submission: Submission = Submission.IDLE,
        val resultId: Int? = null,
        val sessionValid: Boolean = true,
    ) {
        val canSave get() = sessionValid && entry != null && submission != Submission.SAVING && submission != Submission.SUCCEEDED
    }
    private val workScope = scope ?: viewModelScope
    private val owner: String? = if (saved.contains("owner")) saved["owner"] else initialOwner
    private var job: Job? = null
    private val entry = runCatching {
        val restored = saved.contains("owner")
        val id = if (restored) saved.get<Int>("medicineId") ?: 0 else medicineId
        val title = if (restored) saved.get<String>("name") else name
        val details = if (restored) saved.get<String>("description") else description
        val time = MedicationTimeSlot.fromExtra(if (restored) saved.get<String>("slot") else slot)
        require(id > 0 && !title.isNullOrBlank() && time != null)
        Entry(id, title, details, time.apiValue)
    }.getOrNull()
    private val mutableState = MutableStateFlow(UiState(
        entry = entry,
        submission = saved.get<String>("submission")?.let { name -> Submission.entries.find { it.name == name } }
            ?.let { if (it == Submission.SAVING) Submission.UNCERTAIN else it } ?: Submission.IDLE,
        resultId = saved["result"],
        sessionValid = !owner.isNullOrBlank() && owner == session.currentId(),
    ))
    val state = mutableState.asStateFlow()

    init {
        saved["owner"] = owner
        if (!state.value.sessionValid) invalidate() else {
            entry?.let {
                saved["medicineId"] = it.medicineId; saved["name"] = it.name
                saved["description"] = it.description; saved["slot"] = it.slot
            }
            saved["submission"] = state.value.submission.name
        }
        workScope.launch { session.changes.collect { checkSession() } }
    }

    fun checkSession(): Boolean {
        if (!state.value.sessionValid) return false
        if (owner == null || owner != session.currentId()) { invalidate(); return false }
        return true
    }
    private fun invalidate() {
        job?.cancel()
        mutableState.value = UiState(sessionValid = false)
        listOf("medicineId", "name", "description", "slot", "result").forEach { saved.remove<Any>(it) }
        saved["submission"] = Submission.IDLE.name
    }
    private fun accept() = workScope.isActive && checkSession()

    fun save() {
        if (!checkSession() || !state.value.canSave) return
        val value = state.value.entry!!
        submitState(Submission.SAVING)
        job = workScope.launch {
            try {
                val id = create(value.medicineId, value.slot, owner!!)
                if (accept()) {
                    if (id <= 0) throw MedicationEntryRepository.Failure.InvalidResponse()
                    saved["result"] = id
                    mutableState.value = state.value.copy(resultId = id)
                    submitState(Submission.SUCCEEDED)
                }
            } catch (error: CancellationException) { throw error
            } catch (error: MedicationEntryRepository.Failure) {
                if (error is MedicationEntryRepository.Failure.SessionChanged) invalidate()
                else if (accept()) {
                    val rejected = error is MedicationEntryRepository.Failure.Http && error.code in 400..499 && error.code != 408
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
