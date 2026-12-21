package com.example.myhealth.ui.heart

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.myhealth.ui.activity.ActivityDiaryViewModel.Period
import com.example.myhealth.ui.charts.ChartDateRange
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

class HeartViewModel(
    private val saved: SavedStateHandle,
    private val session: CatalogSession,
    private val source: HeartOverviewSource,
    scope: CoroutineScope? = null,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
    private val today: () -> LocalDate = { LocalDate.now(zone()) },
) : ViewModel() {
    enum class Submission { IDLE, SAVING, FAILED, UNCERTAIN, SUCCEEDED }
    enum class Validation { REQUIRED, NUMBER }
    data class UiState(
        val sessionId: String?, val period: Period,
        val watch: Boolean = false, val metric: Int = 0, val widthDp: Int = 240,
        val arm: Int = 0, val pulse: String = "", val systolic: String = "", val diastolic: String = "",
        val showWarnings: Boolean = false, val validation: Validation? = null,
        val submission: Submission = Submission.IDLE,
        val chart: HeartOverviewSource.Chart? = null, val chartLoading: Boolean = false,
        val chartError: HeartOverviewRepository.Failure? = null,
    ) {
        val editable get() = sessionId != null && submission != Submission.SAVING
        val displayedMetric get() = if (watch) 1 else metric
    }
    private val workScope = scope ?: viewModelScope
    private var chartJob: Job? = null
    private var saveJob: Job? = null
    private var chartGeneration = 0L
    private var saveGeneration = 0L
    private val sameOwner = !saved.contains("owner") || saved.get<String>("owner") == session.currentId()
    private fun defaultPeriod(): Period { val day = today(); return Period(day, day, zone(), 0, true) }
    private val restored = if (sameOwner) runCatching {
        val from = saved.get<String>("from") ?: return@runCatching defaultPeriod()
        Period(LocalDate.parse(from), LocalDate.parse(saved.get<String>("to")), zone(),
            saved.get<Int>("preset") ?: 0, saved.get<Boolean>("followToday") ?: false).refreshed(today(), zone())
    }.getOrDefault(defaultPeriod()) else defaultPeriod()
    private val mutableState = MutableStateFlow(if (sameOwner) UiState(
        session.currentId(), restored, watch = saved.get<Boolean>("watch") ?: false,
        metric = (saved.get<Int>("metric") ?: 0).coerceIn(0, 1), widthDp = (saved.get<Int>("width") ?: 240).coerceAtLeast(1),
        arm = (saved.get<Int>("arm") ?: 0).coerceIn(0, 1), pulse = saved.get<String>("pulse").orEmpty(),
        systolic = saved.get<String>("systolic").orEmpty(), diastolic = saved.get<String>("diastolic").orEmpty(),
        showWarnings = saved.get<Boolean>("warnings") ?: false,
        submission = saved.get<String>("submission")?.let { value -> Submission.entries.find { it.name == value } }
            ?.let { if (it == Submission.SAVING) Submission.UNCERTAIN else it } ?: Submission.IDLE,
    ) else UiState(session.currentId(), restored))
    val state = mutableState.asStateFlow()
    init { persist(); retryChart(); workScope.launch { session.changes.collect { checkSession() } } }
    private fun persist() {
        val s = state.value
        saved["owner"] = s.sessionId; saved["from"] = s.period.from.toString(); saved["to"] = s.period.to.toString()
        saved["preset"] = s.period.preset; saved["followToday"] = s.period.followsToday
        saved["watch"] = s.watch; saved["metric"] = s.metric; saved["width"] = s.widthDp
        saved["arm"] = s.arm; saved["pulse"] = s.pulse; saved["systolic"] = s.systolic; saved["diastolic"] = s.diastolic
        saved["warnings"] = s.showWarnings; saved["submission"] = s.submission.name
    }
    fun checkSession(): Boolean {
        val owner = session.currentId()
        if (owner != state.value.sessionId) {
            chartGeneration++; saveGeneration++; chartJob?.cancel(); saveJob?.cancel()
            mutableState.value = UiState(owner, defaultPeriod(), widthDp = state.value.widthDp)
            persist()
            if (owner != null) retryChart()
            return false
        }
        return owner != null
    }
    private fun accept(owner: String) = workScope.isActive && checkSession() && state.value.sessionId == owner
    fun retryChart() {
        if (!checkSession()) return
        chartJob?.cancel()
        val generation = ++chartGeneration
        val snapshot = state.value
        val owner = snapshot.sessionId!!
        mutableState.value = snapshot.copy(chart = null, chartLoading = true, chartError = null)
        chartJob = workScope.launch {
            try {
                val value = source.chart(snapshot.watch, snapshot.period.range(), snapshot.widthDp, owner)
                if (accept(owner) && generation == chartGeneration) mutableState.value = state.value.copy(chart = value, chartLoading = false)
            } catch (error: CancellationException) { throw error
            } catch (error: HeartOverviewRepository.Failure) {
                if (accept(owner) && generation == chartGeneration) mutableState.value = state.value.copy(chartLoading = false, chartError = error)
            }
        }
    }
    fun setWatch(watch: Boolean) {
        if (!checkSession() || watch == state.value.watch) return
        mutableState.value = state.value.copy(watch = watch); persist(); retryChart()
    }
    fun setMetric(metric: Int) {
        if (!checkSession() || state.value.watch || metric !in 0..1 || metric == state.value.metric) return
        mutableState.value = state.value.copy(metric = metric, showWarnings = false); persist()
    }
    fun setWidth(widthDp: Int) {
        if (widthDp <= 0 || widthDp == state.value.widthDp) return
        mutableState.value = state.value.copy(widthDp = widthDp); persist()
        if (state.value.watch) retryChart()
    }
    fun selectPreset(preset: Int) {
        if (!checkSession() || preset !in 0..2 || preset == state.value.period.preset) return
        val range = ChartDateRange.preset(state.value.period.to, preset, zone())
        period(Period(range.from, range.to, range.zone, preset, range.to == today()))
    }
    fun selectRange(from: LocalDate, to: LocalDate, account: String?) {
        if (!checkSession() || account != state.value.sessionId || to.isBefore(from)) return
        period(Period(from, to, zone()))
    }
    private fun period(value: Period) { mutableState.value = state.value.copy(period = value); persist(); retryChart() }
    fun calendarChanged() {
        if (!checkSession()) return
        val next = state.value.period.refreshed(today(), zone())
        if (next != state.value.period) period(next)
    }
    fun edit(pulse: String, systolic: String, diastolic: String, arm: Int) {
        if (!checkSession() || !state.value.editable || arm !in 0..1) return
        val s = state.value
        if (s.pulse == pulse && s.systolic == systolic && s.diastolic == diastolic && s.arm == arm) return
        mutableState.value = s.copy(pulse = pulse, systolic = systolic, diastolic = diastolic, arm = arm, showWarnings = false, validation = null,
            submission = if (s.submission == Submission.UNCERTAIN) Submission.UNCERTAIN else Submission.IDLE)
        persist()
    }
    fun save() {
        if (!checkSession() || !state.value.editable || state.value.submission == Submission.SUCCEEDED) return
        val s = state.value
        val inputs = listOf(s.pulse.trim(), s.systolic.trim(), s.diastolic.trim())
        val values = inputs.map { it.toIntOrNull() }
        val invalid = if (inputs.any { it.isEmpty() }) Validation.REQUIRED else if (values.any { it == null || it <= 0 }) Validation.NUMBER else null
        mutableState.value = s.copy(showWarnings = true, validation = invalid); persist()
        if (invalid != null) return
        val owner = s.sessionId!!
        val generation = ++saveGeneration
        submission(Submission.SAVING)
        saveJob = workScope.launch {
            try {
                source.save(HeartOverviewSource.Measurement(if (s.arm == 0) "left" else "right", values[0]!!, values[1]!!, values[2]!!), owner)
                if (accept(owner) && generation == saveGeneration) { submission(Submission.SUCCEEDED); if (!state.value.watch) retryChart() }
            } catch (error: CancellationException) { throw error
            } catch (error: HeartOverviewRepository.Failure) {
                if (accept(owner) && generation == saveGeneration) {
                    val rejected = error is HeartOverviewRepository.Failure.Http && error.code in 400..499 && error.code != 408
                    submission(if (rejected) Submission.FAILED else Submission.UNCERTAIN)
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
    private fun submission(value: Submission) {
        if (value == Submission.SAVING) saved["successNotified"] = false
        mutableState.value = state.value.copy(submission = value)
        persist()
    }
    fun navigation(account: String?): Period? = if (checkSession() && account == state.value.sessionId) state.value.period else null
}
