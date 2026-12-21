package com.example.myhealth.ui.diary

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class DiaryViewModel(
    private val saved: SavedStateHandle,
    private val session: CatalogSession,
    private val source: FoodDiarySource,
    scope: CoroutineScope? = null,
    private val today: () -> LocalDate = { LocalDate.now() },
    private val zone: () -> String = { ZoneId.systemDefault().id },
) : ViewModel() {
    enum class Notice { DELETED, DELETE_FAILED }
    data class UiState(
        val date: LocalDate,
        val today: LocalDate,
        val followsToday: Boolean = true,
        val zone: String,
        val preset: Int = 0,
        val customFrom: LocalDate = date,
        val customTo: LocalDate = date,
        val sessionId: String? = null,
        val entries: List<FoodDiarySource.Entry> = emptyList(),
        val loading: Boolean = false,
        val error: FoodDiaryRepository.Failure? = null,
        val meals: Map<String, FoodDiarySource.MealTotal> = emptyMap(),
        val mealsLoading: Boolean = false,
        val nutrients: FoodDiarySource.Nutrients? = null,
        val nutrientsLoading: Boolean = false,
        val nutrientsError: FoodDiaryRepository.Failure? = null,
        val deleting: Set<Int> = emptySet(),
        val notice: Notice? = null,
    ) {
        val from: LocalDate get() = if (preset == 3) customFrom else DiaryDates.rangeStart(date, preset)
        val to: LocalDate get() = if (preset == 3) customTo else date
    }
    private val workScope = scope ?: viewModelScope
    private var owner = session.currentId()
    private var entriesGeneration = 0L
    private var nutrientsGeneration = 0L
    private var entriesJob: Job? = null
    private var nutrientsJob: Job? = null
    private val deletes = mutableListOf<Job>()
    private fun initial(): UiState {
        val now = today()
        if (saved.contains("owner") && saved.get<String>("owner") != owner) return UiState(now, now, zone = zone(), sessionId = owner)
        val follows = saved.get<Boolean>("followsToday") ?: true
        return UiState(
            date = if (follows) now else saved.get<String>("date")?.let(LocalDate::parse) ?: now,
            today = now, followsToday = follows, zone = zone(),
            preset = (saved.get<Int>("preset") ?: 0).coerceIn(0, 3),
            customFrom = saved.get<String>("from")?.let(LocalDate::parse) ?: now,
            customTo = saved.get<String>("to")?.let(LocalDate::parse) ?: now,
            sessionId = owner,
        )
    }
    private val mutableState = MutableStateFlow(initial())
    val state = mutableState.asStateFlow()
    init {
        if (saved.get<String>("owner") != owner) saved.remove<String>("pendingAddSession")
        persist()
        refresh()
        workScope.launch { session.changes.collect { checkSession() } }
    }
    private fun persist() {
        val current = state.value
        saved["owner"] = owner
        saved["date"] = current.date.toString(); saved["followsToday"] = current.followsToday
        saved["preset"] = current.preset; saved["from"] = current.customFrom.toString(); saved["to"] = current.customTo.toString()
    }
    fun checkSession(): Boolean {
        val current = session.currentId()
        if (current != owner) {
            owner = current
            entriesGeneration++; nutrientsGeneration++
            entriesJob?.cancel(); nutrientsJob?.cancel(); deletes.forEach { it.cancel() }; deletes.clear()
            val now = today()
            mutableState.value = UiState(now, now, zone = zone(), sessionId = current)
            saved.remove<String>("pendingAddSession")
            persist()
            refresh()
            return false
        }
        return current != null
    }
    private fun accept(account: String) = workScope.isActive && checkSession() && account == owner
    fun calendarChanged(day: LocalDate = today(), zoneId: String = zone()) {
        if (!checkSession()) return
        val old = state.value
        val date = if (old.followsToday) day else old.date
        mutableState.value = old.copy(date = date, today = day, zone = zoneId)
        persist()
        if (zoneId != old.zone) refresh()
        else if (date != old.date) { retryEntries(); if (old.preset != 3) retryNutrients() }
    }
    fun selectDate(date: LocalDate) {
        if (!checkSession()) return
        val old = state.value
        val now = today()
        mutableState.value = old.copy(date = date, today = now, followsToday = date == now)
        persist()
        if (date != old.date) { retryEntries(); if (old.preset != 3) retryNutrients() }
    }
    fun selectPreset(preset: Int) {
        if (!checkSession() || preset !in 0..2 || preset == state.value.preset) return
        mutableState.value = state.value.copy(preset = preset); persist(); retryNutrients()
    }
    fun selectRange(from: LocalDate, to: LocalDate) {
        if (!checkSession() || to < from) return
        mutableState.value = state.value.copy(preset = 3, customFrom = from, customTo = to)
        persist(); retryNutrients()
    }
    fun beginAdd(): LocalDate? {
        if (!checkSession()) return null
        saved["pendingAddSession"] = owner
        return state.value.date
    }
    fun added(success: Boolean) {
        val expected = saved.remove<String>("pendingAddSession")
        if (checkSession() && success && expected == owner) refresh()
    }
    fun refresh() { if (checkSession()) { retryEntries(); retryNutrients() } }
    fun retryEntries() {
        if (!checkSession()) return
        val id = ++entriesGeneration
        entriesJob?.cancel()
        val account = owner!!; val date = state.value.date
        mutableState.value = state.value.copy(entries = emptyList(), loading = true, error = null, meals = emptyMap(), mealsLoading = true)
        entriesJob = workScope.launch {
            try {
                val rows = source.entries(date, account)
                if (!accept(account) || id != entriesGeneration) return@launch
                mutableState.value = state.value.copy(entries = rows.toList(), loading = false)
                val meals = source.meals(rows, account)
                if (!accept(account) || id != entriesGeneration) return@launch
                mutableState.value = state.value.copy(meals = meals.toMap(), mealsLoading = false)
            } catch (error: CancellationException) { throw error
            } catch (error: FoodDiaryRepository.Failure) {
                if (accept(account) && id == entriesGeneration) mutableState.value = state.value.copy(loading = false, error = error, mealsLoading = false)
            }
        }
    }
    fun retryNutrients() {
        if (!checkSession()) return
        val id = ++nutrientsGeneration
        nutrientsJob?.cancel()
        val account = owner!!; val from = state.value.from; val to = state.value.to
        mutableState.value = state.value.copy(nutrients = null, nutrientsLoading = true, nutrientsError = null)
        nutrientsJob = workScope.launch {
            try {
                val totals = source.nutrients(from, to, account)
                if (accept(account) && id == nutrientsGeneration) mutableState.value = state.value.copy(nutrients = totals, nutrientsLoading = false)
            } catch (error: CancellationException) { throw error
            } catch (error: FoodDiaryRepository.Failure) {
                if (accept(account) && id == nutrientsGeneration) mutableState.value = state.value.copy(nutrientsLoading = false, nutrientsError = error)
            }
        }
    }
    fun delete(id: Int, expectedSession: String?) {
        if (!checkSession() || expectedSession != owner || id in state.value.deleting || state.value.entries.none { it.id == id }) return
        val account = owner!!
        mutableState.value = state.value.copy(deleting = state.value.deleting + id, notice = null)
        deletes += workScope.launch {
            try {
                source.delete(id, account)
                if (accept(account)) {
                    mutableState.value = state.value.copy(deleting = state.value.deleting - id, notice = Notice.DELETED)
                    refresh()
                }
            } catch (error: CancellationException) { throw error
            } catch (_: FoodDiaryRepository.Failure) {
                if (accept(account)) mutableState.value = state.value.copy(deleting = state.value.deleting - id, notice = Notice.DELETE_FAILED)
            }
        }
    }
    fun consumeNotice() { mutableState.value = state.value.copy(notice = null) }
}
