package com.example.myhealth.ui.activity

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.myhealth.ui.diary.CatalogSession
import com.example.myhealth.validation.DecimalInput
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class ActivityOverviewViewModel(
    private val saved: SavedStateHandle,
    private val session: CatalogSession,
    private val source: ActivityOverviewSource,
    scope: CoroutineScope? = null,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
    private val today: () -> LocalDate = { LocalDate.now(zone()) },
) : ViewModel() {
    enum class Submission { IDLE, SAVING, FAILED, UNCERTAIN, SUCCEEDED }
    data class UiState(
        val sessionId: String?, val period: ActivityDiaryViewModel.Period, val today: LocalDate,
        val mode: Int = 0, val input: String = "", val inputError: String? = null,
        val profile: ActivityOverviewSource.Profile? = null, val profileLoading: Boolean = false, val profileError: Boolean = false,
        val energy: ActivityOverviewSource.Energy? = null, val energyLoading: Boolean = false, val energyError: Boolean = false,
        val chart: ActivityOverviewSource.Chart? = null, val chartLoading: Boolean = false, val chartError: Boolean = false,
        val submission: Submission = Submission.IDLE,
    ) {
        val editable get() = sessionId != null && submission != Submission.SAVING
        val bmi: Double? get() = runCatching { Bmi.calculate(DecimalInput.parse(input), profile?.height ?: 0) }.getOrNull()
    }
    private val workScope = scope ?: viewModelScope
    private val jobs = mutableMapOf<String, Job>()
    private val generations = mutableMapOf<String, Long>()
    private val sameOwner = !saved.contains("owner") || saved.get<String>("owner") == session.currentId()
    private fun defaultPeriod(): ActivityDiaryViewModel.Period { val day = today(); return ActivityDiaryViewModel.Period(day, day, zone(), 0, true) }
    private val restored = if (sameOwner) runCatching {
        val from = saved.get<String>("from") ?: return@runCatching defaultPeriod()
        ActivityDiaryViewModel.Period(LocalDate.parse(from), LocalDate.parse(saved.get<String>("to")), zone(),
            saved.get<Int>("preset") ?: 0, saved.get<Boolean>("followToday") ?: false).refreshed(today(), zone())
    }.getOrDefault(defaultPeriod()) else defaultPeriod()
    private val mutableState = MutableStateFlow(UiState(session.currentId(), restored, today(),
        mode = if (sameOwner) (saved.get<Int>("mode") ?: 0).coerceIn(0, 1) else 0,
        input = if (sameOwner) saved.get<String>("input").orEmpty() else "",
        submission = if (sameOwner) saved.get<String>("submission")?.let { value -> Submission.entries.find { it.name == value } }
            ?.let { if (it == Submission.SAVING) Submission.UNCERTAIN else it } ?: Submission.IDLE else Submission.IDLE))
    val state = mutableState.asStateFlow()
    init { persist(); refresh(); workScope.launch { session.changes.collect { checkSession() } } }
    private fun persist() {
        val s = state.value
        saved["owner"] = s.sessionId; saved["input"] = s.input; saved["submission"] = s.submission.name
        saved["mode"] = s.mode; saved["from"] = s.period.from.toString(); saved["to"] = s.period.to.toString()
        saved["preset"] = s.period.preset; saved["followToday"] = s.period.followsToday
    }
    fun checkSession(): Boolean {
        val owner = session.currentId()
        if (owner != state.value.sessionId) {
            jobs.values.toList().forEach { it.cancel() }; jobs.clear()
            generations.keys.toList().forEach { generations[it] = generations.getValue(it) + 1 }
            mutableState.value = UiState(owner, defaultPeriod(), today())
            persist()
            if (owner != null) { retryProfile(); retryEnergy(); retryChart() }
            return false
        }
        return owner != null
    }
    private fun accept(owner: String, kind: String, generation: Long) =
        workScope.isActive && checkSession() && state.value.sessionId == owner && generations[kind] == generation
    private fun operation(kind: String, body: suspend (String) -> Unit, failed: (ActivityOverviewRepository.Failure) -> Unit) {
        val owner = state.value.sessionId ?: return
        jobs[kind]?.cancel()
        val generation = (generations[kind] ?: 0) + 1; generations[kind] = generation
        jobs[kind] = workScope.launch {
            try { body(owner) }
            catch (error: CancellationException) { throw error }
            catch (error: ActivityOverviewRepository.Failure) { if (accept(owner, kind, generation)) failed(error) }
        }
    }
    fun refresh() { if (checkSession()) { retryProfile(); retryEnergy(); retryChart() } }
    fun retryProfile() {
        if (!checkSession() || state.value.profileLoading) return
        mutableState.value = state.value.copy(profileLoading = true, profileError = false)
        operation("profile", { owner ->
            val generation = generations.getValue("profile")
            val profile = source.profile(owner)
            if (accept(owner, "profile", generation)) mutableState.value = state.value.copy(profile = profile, profileLoading = false)
        }, { mutableState.value = state.value.copy(profile = null, profileLoading = false, profileError = true) })
    }
    fun retryEnergy() {
        if (!checkSession()) return
        val day = state.value.today; val selectedZone = state.value.period.zone
        mutableState.value = state.value.copy(energy = null, energyLoading = true, energyError = false)
        operation("energy", { owner ->
            val generation = generations.getValue("energy")
            val value = source.energy(day, selectedZone, owner)
            if (accept(owner, "energy", generation)) mutableState.value = state.value.copy(energy = value, energyLoading = false)
        }, { mutableState.value = state.value.copy(energyLoading = false, energyError = true) })
    }
    fun retryChart() {
        if (!checkSession()) return
        val range = state.value.period.range(); val weight = state.value.mode == 1
        mutableState.value = state.value.copy(chart = null, chartLoading = true, chartError = false)
        operation("chart", { owner ->
            val generation = generations.getValue("chart")
            val chart = source.chart(weight, range, owner)
            if (accept(owner, "chart", generation)) mutableState.value = state.value.copy(chart = chart, chartLoading = false)
        }, { mutableState.value = state.value.copy(chartLoading = false, chartError = true) })
    }
    fun setMode(mode: Int) {
        if (!checkSession() || mode !in 0..1 || mode == state.value.mode) return
        mutableState.value = state.value.copy(mode = mode); persist(); retryChart()
    }
    fun selectPreset(preset: Int) {
        if (!checkSession() || preset !in 0..2 || preset == state.value.period.preset) return
        val range = com.example.myhealth.ui.charts.ChartDateRange.preset(state.value.period.to, preset, zone())
        period(ActivityDiaryViewModel.Period(range.from, range.to, range.zone, preset, range.to == today()))
    }
    fun selectRange(from: LocalDate, to: LocalDate, account: String?) {
        if (!checkSession() || account != state.value.sessionId || to.isBefore(from)) return
        period(ActivityDiaryViewModel.Period(from, to, zone()))
    }
    private fun period(value: ActivityDiaryViewModel.Period) { mutableState.value = state.value.copy(period = value); persist(); retryChart() }
    fun calendarChanged() {
        if (!checkSession()) return
        val old = state.value; val day = today(); val currentZone = zone()
        val next = old.period.refreshed(day, currentZone)
        mutableState.value = old.copy(period = next, today = day); persist()
        if (next != old.period) retryChart()
        if (day != old.today || currentZone != old.period.zone) retryEnergy()
    }
    fun edit(value: String) {
        if (!checkSession() || !state.value.editable || value == state.value.input) return
        mutableState.value = state.value.copy(input = value, inputError = null,
            submission = if (state.value.submission == Submission.UNCERTAIN) Submission.UNCERTAIN else Submission.IDLE)
        persist()
    }
    fun saveWeight() {
        if (!checkSession() || !state.value.editable || state.value.submission == Submission.SUCCEEDED) return
        val weight = try { DecimalInput.parse(state.value.input).also { require(it <= Int.MAX_VALUE) { "Слишком большое значение" } } }
        catch (error: IllegalArgumentException) { mutableState.value = state.value.copy(inputError = error.message); return }
        submission(Submission.SAVING)
        operation("save", { owner ->
            val generation = generations.getValue("save")
            source.saveWeight(weight, owner)
            if (accept(owner, "save", generation)) { submission(Submission.SUCCEEDED); if (state.value.mode == 1) retryChart() }
        }, { error ->
            val rejected = error is ActivityOverviewRepository.Failure.Http && error.code in 400..499 && error.code != 408
            submission(if (rejected) Submission.FAILED else Submission.UNCERTAIN)
        })
    }
    /** Keep the saved submission guard, but deliver its confirmation only once. */
    fun takeSuccessNotice(): Boolean {
        if (!checkSession() || state.value.submission != Submission.SUCCEEDED || saved.get<Boolean>("successNotified") == true) return false
        saved["successNotified"] = true
        return true
    }
    private fun submission(value: Submission) {
        if (value == Submission.SAVING) saved["successNotified"] = false
        mutableState.value = state.value.copy(submission = value)
        persist()
    }
    fun navigation(account: String?): ActivityDiaryViewModel.Period? =
        if (checkSession() && account == state.value.sessionId) state.value.period else null
}
