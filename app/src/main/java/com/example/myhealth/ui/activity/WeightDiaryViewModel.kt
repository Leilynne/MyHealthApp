package com.example.myhealth.ui.activity

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.myhealth.ui.activity.ActivityDiaryViewModel.Period
import com.example.myhealth.ui.diary.CatalogSession
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class WeightDiaryViewModel(
    private val saved: SavedStateHandle,
    private val session: CatalogSession,
    private val source: WeightDiarySource,
    initialPeriod: Period? = null,
    scope: CoroutineScope? = null,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
    private val today: () -> LocalDate = { LocalDate.now(zone()) },
) : ViewModel() {
    enum class Notice { DELETE_FAILED, DELETE_UNCERTAIN }
    data class DeleteTarget(val id: Int, val session: String, val revision: Long)
    data class ExportSnapshot(val period: Period, val session: String)
    data class UiState(
        val period: Period,
        val sessionId: String?,
        val page: Int = 1,
        val total: Int = 0,
        val items: List<WeightDiarySource.Item> = emptyList(),
        val loading: Boolean = false,
        val error: WeightDiaryRepository.Failure? = null,
        val deleting: Int? = null,
        val notice: Notice? = null,
        val revision: Long = 0,
    ) {
        val pages get() = ((total.toLong() + WeightDiaryRepository.SIZE - 1) / WeightDiaryRepository.SIZE).coerceAtLeast(1).toInt()
        val controlsEnabled get() = sessionId != null && deleting == null
        val canPrevious get() = controlsEnabled && !loading && page > 1
        val canNext get() = controlsEnabled && !loading && page.toLong() * WeightDiaryRepository.SIZE < total
    }
    private val workScope = scope ?: viewModelScope
    private var readJob: Job? = null
    private var deleteJob: Job? = null
    private var generation = 0L
    private val sameOwner = !saved.contains("owner") || saved.get<String>("owner") == session.currentId()
    private fun defaultPeriod(): Period { val day = today(); return Period(day, day, zone(), 0, true) }
    private val restoredPeriod = if (sameOwner) runCatching {
        val from = saved.get<String>("from") ?: return@runCatching initialPeriod ?: defaultPeriod()
        Period(LocalDate.parse(from), LocalDate.parse(saved.get<String>("to")), zone(),
            saved.get<Int>("preset") ?: 3, saved.get<Boolean>("followToday") ?: false)
    }.getOrDefault(defaultPeriod()).refreshed(today(), zone()) else defaultPeriod()
    private val mutableState = MutableStateFlow(UiState(
        period = restoredPeriod, sessionId = session.currentId(),
        page = if (sameOwner) (saved.get<Int>("page") ?: 1).coerceAtLeast(1) else 1,
        notice = if (sameOwner && saved.contains("deletingId")) Notice.DELETE_UNCERTAIN else null,
    ))
    val state = mutableState.asStateFlow()
    init {
        clearPendingDelete()
        persist()
        if (state.value.sessionId != null) load()
        workScope.launch { session.changes.collect { checkSession() } }
    }
    fun checkSession(): Boolean {
        val owner = session.currentId()
        if (owner != state.value.sessionId) {
            generation++
            readJob?.cancel(); deleteJob?.cancel()
            clearPendingDelete()
            mutableState.value = UiState(defaultPeriod(), owner, revision = generation)
            persist()
            if (owner != null) load()
            return false
        }
        return owner != null
    }
    private fun accept(owner: String, revision: Long? = null): Boolean =
        workScope.isActive && checkSession() && state.value.sessionId == owner && (revision == null || generation == revision)
    private fun persist() {
        val s = state.value
        saved["owner"] = s.sessionId
        saved["from"] = s.period.from.toString(); saved["to"] = s.period.to.toString()
        saved["preset"] = s.period.preset; saved["followToday"] = s.period.followsToday
        saved["page"] = s.page
    }
    fun selectRange(from: LocalDate, to: LocalDate, account: String?) {
        if (!checkSession() || account != state.value.sessionId || !state.value.controlsEnabled || to.isBefore(from)) return
        changePeriod(Period(from, to, zone()))
    }
    fun calendarChanged() {
        if (!checkSession()) return
        val next = state.value.period.refreshed(today(), zone())
        if (next != state.value.period) changePeriod(next)
    }
    private fun changePeriod(period: Period) {
        mutableState.value = state.value.copy(period = period, page = 1, notice = null)
        persist(); load()
    }
    fun previous() { if (checkSession() && state.value.canPrevious) move(state.value.page - 1) }
    fun next() { if (checkSession() && state.value.canNext) move(state.value.page + 1) }
    private fun move(page: Int) { mutableState.value = state.value.copy(page = page, notice = null); persist(); load() }
    fun retry() {
        if (checkSession() && state.value.controlsEnabled && !state.value.loading) {
            mutableState.value = state.value.copy(notice = null)
            load()
        }
    }
    private fun load() {
        val owner = state.value.sessionId ?: return
        readJob?.cancel()
        val revision = ++generation
        val page = state.value.page
        val range = state.value.period.range()
        mutableState.value = state.value.copy(items = emptyList(), loading = true, error = null, revision = revision)
        readJob = workScope.launch {
            try {
                val result = source.load(range, page, owner)
                if (accept(owner, revision)) {
                    if (result.items.isEmpty() && page > 1) {
                        val last = ((result.total.toLong() + WeightDiaryRepository.SIZE - 1) / WeightDiaryRepository.SIZE).coerceAtLeast(1).toInt()
                        move(minOf(page - 1, last))
                    } else mutableState.value = state.value.copy(items = result.items, total = result.total, loading = false)
                }
            } catch (error: CancellationException) { throw error
            } catch (error: WeightDiaryRepository.Failure) {
                if (accept(owner, revision)) mutableState.value = state.value.copy(loading = false, error = error)
            }
        }
    }
    fun deleteTarget(id: Int, account: String?, revision: Long): DeleteTarget? {
        if (!checkSession() || account != state.value.sessionId || revision != state.value.revision ||
            !state.value.controlsEnabled || state.value.loading || state.value.items.none { it.id == id }) return null
        return DeleteTarget(id, account!!, revision)
    }
    fun delete(target: DeleteTarget) {
        if (deleteTarget(target.id, target.session, target.revision) == null) return
        saved["deletingId"] = target.id
        mutableState.value = state.value.copy(deleting = target.id, notice = null)
        deleteJob = workScope.launch {
            try {
                source.delete(target.id, target.session)
                if (accept(target.session)) {
                    clearPendingDelete()
                    mutableState.value = state.value.copy(deleting = null)
                    load()
                }
            } catch (error: CancellationException) { throw error
            } catch (error: WeightDiaryRepository.Failure) {
                if (accept(target.session)) {
                    clearPendingDelete()
                    mutableState.value = state.value.copy(deleting = null, notice = Notice.DELETE_FAILED)
                }
            }
        }
    }
    private fun clearPendingDelete() { saved.remove<Int>("deletingId") }
    fun exportSnapshot(account: String?, revision: Long): ExportSnapshot? {
        if (!checkSession() || account != state.value.sessionId || revision != state.value.revision || !state.value.controlsEnabled) return null
        return ExportSnapshot(state.value.period, account!!)
    }
}
