package com.example.myhealth.ui.notification

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.myhealth.ui.diary.CatalogSession
import java.util.Collections
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class MedicationScheduleViewModel(
    private val saved: SavedStateHandle,
    private val session: CatalogSession,
    private val source: MedicationScheduleSource,
    private val legacy: LegacyMedicineStore,
    scope: CoroutineScope? = null,
) : ViewModel() {
    data class Key(val id: Int? = null, val legacySlot: MedicationTimeSlot? = null)
    data class Row(val key: Key, val slot: MedicationTimeSlot, val name: String, val description: String?)
    data class Target(val row: Row, val owner: String, val revision: Long)
    enum class Notice { DELETE_FAILED, DELETE_UNCERTAIN }
    data class UiState(
        val owner: String?, val rows: List<Row> = emptyList(), val loading: Boolean = false,
        val loaded: Boolean = false, val error: MedicationScheduleRepository.Failure? = null,
        val deleting: Key? = null, val notice: Notice? = null, val revision: Long = 0,
    ) {
        val controlsEnabled get() = owner != null && deleting == null
    }
    private val workScope = scope ?: viewModelScope
    private var readJob: Job? = null
    private var deleteJob: Job? = null
    private var readGeneration = 0L
    private var server: List<MedicationScheduleSource.Item> = emptyList()
    private val mutableState = MutableStateFlow(UiState(session.currentId(), notice =
        if (saved.get<String>("owner") == session.currentId() && saved.get<Boolean>("deleting") == true) Notice.DELETE_UNCERTAIN else null))
    val state = mutableState.asStateFlow()
    init {
        saved.remove<Boolean>("deleting")
        saved["owner"] = state.value.owner
        publishRows()
        load()
        workScope.launch { session.changes.collect { checkSession() } }
        workScope.launch { legacy.changes.collect { if (checkSession()) publishRows() } }
    }
    fun checkSession(): Boolean {
        val owner = session.currentId()
        if (owner != state.value.owner) {
            readGeneration++; readJob?.cancel(); deleteJob?.cancel()
            server = emptyList(); saved.remove<Boolean>("deleting"); saved["owner"] = owner
            mutableState.value = UiState(owner, revision = state.value.revision + 1)
            publishRows(); load()
        }
        return owner != null
    }
    private fun accept(owner: String, generation: Long? = null) = workScope.isActive && checkSession() &&
        state.value.owner == owner && (generation == null || generation == readGeneration)
    private fun publishRows() {
        val owner = state.value.owner
        val rows = if (owner == null) emptyList() else server.map { Row(Key(id = it.id), it.slot, it.name, it.description) } +
            legacy.read(owner).map { Row(Key(legacySlot = it.slot), it.slot, it.name, it.description) }
        if (rows != state.value.rows) mutableState.value = state.value.copy(rows = Collections.unmodifiableList(rows), revision = state.value.revision + 1)
    }
    fun refresh() {
        if (checkSession() && state.value.controlsEnabled && !state.value.loading) {
            mutableState.value = state.value.copy(notice = null)
            load()
        }
    }
    private fun load(reconcile: Boolean = false) {
        val owner = state.value.owner ?: return
        readJob?.cancel()
        val generation = ++readGeneration
        if (!reconcile) server = emptyList()
        mutableState.value = state.value.copy(loading = true, loaded = false, error = null, revision = state.value.revision + 1)
        publishRows()
        readJob = workScope.launch {
            try {
                val rows = source.load(owner)
                if (accept(owner, generation)) {
                    server = rows.toList()
                    mutableState.value = state.value.copy(loading = false, loaded = true)
                    publishRows()
                }
            } catch (error: CancellationException) { throw error
            } catch (error: MedicationScheduleRepository.Failure) {
                if (accept(owner, generation)) mutableState.value = state.value.copy(loading = false, error = error)
            }
        }
    }
    fun target(key: Key, owner: String?, revision: Long): Target? {
        if (!checkSession() || state.value.owner != owner || state.value.revision != revision ||
            !state.value.controlsEnabled || state.value.loading) return null
        return state.value.rows.find { it.key == key }?.let { Target(it, owner!!, revision) }
    }
    fun delete(target: Target) {
        if (target(target.row.key, target.owner, target.revision) != target) return
        val row = target.row
        if (row.key.legacySlot != null) {
            legacy.remove(LegacyMedicineStore.Item(row.slot, row.name, row.description), target.owner)
            publishRows()
            return
        }
        readGeneration++; readJob?.cancel()
        saved["deleting"] = true
        mutableState.value = state.value.copy(deleting = row.key, notice = null, revision = state.value.revision + 1)
        deleteJob = workScope.launch {
            try {
                source.delete(row.key.id!!, target.owner)
                if (accept(target.owner)) {
                    saved.remove<Boolean>("deleting")
                    mutableState.value = state.value.copy(deleting = null)
                    load()
                }
            } catch (error: CancellationException) { throw error
            } catch (error: MedicationScheduleRepository.Failure) {
                if (accept(target.owner)) {
                    saved.remove<Boolean>("deleting")
                    val rejected = error is MedicationScheduleRepository.Failure.Http && error.code in 400..499 && error.code != 408
                    mutableState.value = state.value.copy(deleting = null, notice = if (rejected) Notice.DELETE_FAILED else Notice.DELETE_UNCERTAIN)
                    if (!rejected) load(reconcile = true)
                }
            }
        }
    }
}
