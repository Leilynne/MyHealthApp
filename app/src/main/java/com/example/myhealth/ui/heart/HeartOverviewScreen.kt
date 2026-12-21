package com.example.myhealth.ui.heart

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.FrameLayout
import android.widget.Spinner
import androidx.appcompat.widget.AppCompatSpinner
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.myhealth.R
import com.example.myhealth.ui.compose.*
import com.example.myhealth.ui.diary.DiaryDates
import com.example.myhealth.validation.NumericText
import com.github.mikephil.charting.charts.BarChart
import com.github.mikephil.charting.charts.LineChart

enum class HeartInput { PULSE, SYSTOLIC, DIASTOLIC }

object HeartTags {
    const val CONTENT = "heartContent"
    const val PULSE = "heartPulse"
    const val SYSTOLIC = "heartSystolic"
    const val DIASTOLIC = "heartDiastolic"
    const val PRESSURE_WARNING = "heartPressureWarning"
    const val ARM = "heartArm"
    const val SAVE = "heartSave"
    const val STATUS = "heartStatus"
    const val DIARY = "heartDiary"
    const val SOURCE = "heartSource"
    const val METRIC = "heartMetric"
    const val PERIOD = "heartPeriod"
    const val RANGE = "heartRange"
    const val CONNECTION = "heartConnection"
    const val CHART = "heartChart"
    const val DETAILS = "heartDetails"
    const val PLACEHOLDER = "heartPlaceholder"
    const val RETRY = "heartRetry"
}

/** Keeps the original Spinner popup and pending custom-period selection until the calendar closes. */
class HeartPickers {
    internal var period: Spinner? = null
    fun resetPeriod(value: Int) { period?.setSelection(value) }
    fun release() { period = null }
}

private class HeartSpinner(context: Context) : AppCompatSpinner(context) {
    var applied: Int? = null
    var onSelect: (Int) -> Unit = {}
}

@Composable
private fun HeartSpinner(id: Int, labels: List<Int>, selected: Int, enabled: Boolean, tag: String,
    pickers: HeartPickers, onSelect: (Int) -> Unit) {
    val strings = labels.map { stringResource(it) }
    AndroidView(modifier = Modifier.fillMaxWidth().height(56.dp).padding(bottom = 0.dp).testTag(tag), factory = { context ->
        HeartSpinner(context).apply {
            this.id = id
            isSaveEnabled = false
            contentDescription = context.getString(when (id) {
                R.id.armEnum -> R.string.ui_arm
                R.id.heartChartMode -> R.string.watch_heart_source
                R.id.heartParameterEnum -> R.string.ui_metric
                else -> R.string.ui_period
            })
            setBackgroundResource(R.drawable.bg_edittext_rounded)
            val pad = (12 * resources.displayMetrics.density).toInt()
            setPadding(pad, 0, pad, 0)
            adapter = ArrayAdapter(context, android.R.layout.simple_spinner_item, strings).apply {
                setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            }
            // Apply the model before the initial layout can deliver a selection callback.
            applied = selected
            setSelection(selected)
            if (id == R.id.dayWeekMonthEnum) pickers.period = this
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, itemId: Long) {
                    if (selectedItemPosition == position && applied != position) this@apply.onSelect(position)
                }
                override fun onNothingSelected(parent: AdapterView<*>?) {}
            }
        }
    }, update = {
        it.onSelect = onSelect
        it.isEnabled = enabled
        if (it.applied != selected) { it.applied = selected; it.setSelection(selected) }
    }, onRelease = { if (pickers.period === it) pickers.period = null })
}


/** Keeps chart series, axes, gaps and selection in the existing native renderers. */
private class HeartChartView(context: Context) : FrameLayout(context) {
    val manual = BarChart(context).apply { id = R.id.heartChart; contentDescription = context.getString(R.string.ui_chart_description) }
    val watch = LineChart(context).apply { id = R.id.watchHeartChart; contentDescription = context.getString(R.string.ui_chart_description) }
    var onDetails: (String?) -> Unit = {}
    var onPlaceholder: (String?) -> Unit = {}
    private val renderer = HeartChartRenderer(context, manual) { onDetails(it) }
    private var last: HeartViewModel.UiState? = null
    init { addView(manual, LayoutParams(-1, -1)); addView(watch, LayoutParams(-1, -1)) }
    fun render(s: HeartViewModel.UiState) {
        val old = last
        if (old != null && old.chart === s.chart && old.chartLoading == s.chartLoading && old.chartError === s.chartError &&
            old.watch == s.watch && old.metric == s.metric && old.period == s.period && old.sessionId == s.sessionId) return
        last = s
        manual.clear(); watch.clear()
        manual.visibility = if (s.watch) View.GONE else View.VISIBLE
        watch.visibility = if (s.watch) View.VISIBLE else View.GONE
        onPlaceholder(null)
        val message = context.getString(if (s.sessionId == null) R.string.product_session_changed else if (s.chartError != null) R.string.activity_chart_failed else R.string.activity_chart_loading)
        manual.setNoDataText(message); watch.setNoDataText(message); onDetails(message)
        when (val data = s.chart) {
            is HeartOverviewSource.Chart.Manual -> renderer.draw(data.items.map { item -> HeartParameterDto().apply {
                id = item.id; arm = item.arm; heartbeat = item.heartbeat; systola = item.systola; diastola = item.diastola; datetime = item.datetime
            } }, s.metric == 0, s.period.range())
            is HeartOverviewSource.Chart.Watch -> WatchHeartChart.draw(watch, { onPlaceholder(it) }, { onDetails(it) },
                data.summary, s.period.range().singleDay(), s.period.zone)
            null -> if (s.watch && s.chartError != null) {
                val code = (s.chartError as? HeartOverviewRepository.Failure.Http)?.code
                onPlaceholder(context.getString(when (code) {
                    404, 405, 501 -> R.string.watch_heart_unavailable
                    400 -> R.string.watch_heart_range
                    else -> R.string.activity_chart_failed
                }))
                watch.visibility = View.GONE; onDetails(null)
            }
        }
        manual.invalidate(); watch.invalidate()
    }
    fun dispose() {
        manual.setOnChartValueSelectedListener(null); watch.setOnChartValueSelectedListener(null)
        manual.clear(); watch.clear(); last = null; onDetails = {}; onPlaceholder = {}
    }
}

@Composable
fun HeartOverviewScreen(state: HeartViewModel.UiState, pickers: HeartPickers,
    onEdit: (HeartInput, String) -> Unit, onArm: (Int) -> Unit, onSave: () -> Unit, onWatch: (Boolean) -> Unit,
    onMetric: (Int) -> Unit, onPreset: (Int) -> Unit, onRange: () -> Unit, onRetry: () -> Unit,
    onDiary: () -> Unit, onConnection: () -> Unit) {
    val padding = dimensionResource(R.dimen.screen_padding)
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val signedIn = state.sessionId != null
    var details by remember(state.sessionId) { mutableStateOf<String?>(null) }
    var placeholder by remember(state.sessionId) { mutableStateOf<String?>(null) }
    @Composable fun Warning(value: String, low: Int, high: Int, lowMessage: Int, highMessage: Int): String? {
        val number = value.trim().toIntOrNull()
        return if (!state.showWarnings || number == null) null else when {
            number < low -> stringResource(lowMessage)
            number > high -> stringResource(highMessage)
            else -> null
        }
    }
    val pulseWarning = Warning(state.pulse, 50, 90, R.string.heart_pulse_low, R.string.heart_pulse_high)
    val upperWarning = Warning(state.systolic, 90, 130, R.string.heart_systolic_low, R.string.heart_systolic_high)
    val lowerWarning = Warning(state.diastolic, 50, 90, R.string.heart_diastolic_low, R.string.heart_diastolic_high)
    @Composable fun Section(label: Int) { Text(stringResource(label), Modifier.padding(top = 16.dp, bottom = 12.dp), style = MaterialTheme.typography.titleMedium) }
    @Composable fun Action(label: Int, tag: String, enabled: Boolean = signedIn, outlined: Boolean = false, top: androidx.compose.ui.unit.Dp = 8.dp, action: () -> Unit) {
        MyHealthButton(action, enabled = enabled, outlined = outlined, top = top, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            modifier = Modifier.fillMaxWidth().testTag(tag)) { Text(stringResource(label), textAlign = TextAlign.Center) }
    }
    @Composable fun Field(value: String, label: Int, tag: String, warning: String?, pulse: Boolean, modifier: Modifier, change: (String) -> Unit) {
        val error = androidx.compose.ui.res.colorResource(R.color.app_error)
        OutlinedTextField(value, { if (NumericText.accepts(it, false)) change(it) }, enabled = state.editable, singleLine = true,
            modifier = modifier.padding(top = 4.dp, bottom = 12.dp).testTag(tag), label = { Text(stringResource(label)) },
            shape = MaterialTheme.shapes.small,
            colors = if (!pulse && warning != null) myHealthFieldColors().copy(focusedIndicatorColor = error, unfocusedIndicatorColor = error, disabledIndicatorColor = error) else myHealthFieldColors(),
            isError = pulse && warning != null, supportingText = if (pulse && warning != null) { { Text(warning) } } else null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
            keyboardActions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Next) }))
    }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding().imePadding()
        .verticalScroll(rememberScrollState()).testTag(HeartTags.CONTENT)
        .padding(start = padding, end = padding, top = padding, bottom = 32.dp)) {
        Text(stringResource(R.string.ui_heart_hint), Modifier.padding(bottom = 16.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        MyHealthCard(Modifier.padding(bottom = 12.dp)) {
            Column(Modifier.padding(16.dp)) {
                Field(state.pulse, R.string.ui_pulse_label, HeartTags.PULSE, pulseWarning, true, Modifier.fillMaxWidth()) { onEdit(HeartInput.PULSE, it) }
                Section(R.string.ui_arm)
                HeartSpinner(R.id.armEnum, listOf(R.string.heart_pdf_left_arm, R.string.heart_pdf_right_arm), state.arm,
                    state.editable, HeartTags.ARM, pickers) { onArm(it) }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Field(state.systolic, R.string.ui_systolic_label, HeartTags.SYSTOLIC, upperWarning, false, Modifier.weight(1f)) { onEdit(HeartInput.SYSTOLIC, it) }
                    Field(state.diastolic, R.string.ui_diastolic_label, HeartTags.DIASTOLIC, lowerWarning, false, Modifier.weight(1f)) { onEdit(HeartInput.DIASTOLIC, it) }
                }
                val pressureWarning = listOfNotNull(upperWarning, lowerWarning).joinToString("\n")
                if (pressureWarning.isNotEmpty()) Text(pressureWarning, Modifier.padding(bottom = 12.dp).testTag(HeartTags.PRESSURE_WARNING)
                    .semantics { liveRegion = LiveRegionMode.Polite }, fontSize = 12.sp, color = androidx.compose.ui.res.colorResource(R.color.app_error))
                Action(if (state.submission == HeartViewModel.Submission.SAVING) R.string.heart_saving else R.string.heart_record,
                    HeartTags.SAVE, state.editable && state.submission != HeartViewModel.Submission.SUCCEEDED) { keyboard?.hide(); focus.clearFocus(); onSave() }
                Action(R.string.diary, HeartTags.DIARY, outlined = true, action = onDiary)
                val status = when {
                    !signedIn -> R.string.product_session_changed
                    state.validation == HeartViewModel.Validation.REQUIRED -> R.string.heart_required
                    state.validation == HeartViewModel.Validation.NUMBER -> R.string.heart_numbers
                    state.submission == HeartViewModel.Submission.SUCCEEDED -> R.string.heart_saved
                    state.submission == HeartViewModel.Submission.FAILED -> R.string.heart_save_failed
                    state.submission == HeartViewModel.Submission.UNCERTAIN -> R.string.heart_save_uncertain
                    else -> null
                }
                if (status != null) Text(stringResource(status), Modifier.testTag(HeartTags.STATUS).semantics { liveRegion = LiveRegionMode.Polite })
            }
        }
        MyHealthCard(Modifier.padding(bottom = 12.dp)) {
            Column(Modifier.padding(16.dp)) {
                Section(R.string.ui_dynamics)
                Section(R.string.watch_heart_source)
                HeartSpinner(R.id.heartChartMode, listOf(R.string.watch_heart_manual, R.string.watch_heart_watch), if (state.watch) 1 else 0,
                    signedIn, HeartTags.SOURCE, pickers) { onWatch(it == 1) }
                Spacer(Modifier.height(12.dp))
                if (state.watch) Action(R.string.watch_heart_manage, HeartTags.CONNECTION, outlined = true, action = onConnection)
                if (!state.watch) {
                    Section(R.string.ui_metric)
                    HeartSpinner(R.id.heartParameterEnum, listOf(R.string.ui_heart_pressure_metric, R.string.ui_heart_pulse_metric), state.displayedMetric,
                        signedIn, HeartTags.METRIC, pickers, onMetric)
                    Spacer(Modifier.height(12.dp))
                }
                Section(R.string.ui_period)
                HeartSpinner(R.id.dayWeekMonthEnum, listOf(R.string.diary_day, R.string.diary_week, R.string.diary_month, R.string.diary_custom_period),
                    state.period.preset, signedIn, HeartTags.PERIOD, pickers, onPreset)
                Spacer(Modifier.height(12.dp))
                MyHealthButton(onRange, outlined = true, enabled = signedIn, top = 0.dp, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    modifier = Modifier.fillMaxWidth().testTag(HeartTags.RANGE)) {
                    Text(stringResource(R.string.diary_period_dates, DiaryDates.display(state.period.from), DiaryDates.display(state.period.to)), fontSize = 14.sp, textAlign = TextAlign.Center)
                }
                Box(Modifier.fillMaxWidth().padding(top = 12.dp).height(280.dp).testTag(HeartTags.CHART)) {
                    AndroidView(modifier = Modifier.fillMaxSize(), factory = { HeartChartView(it) }, update = {
                        it.onDetails = { value -> details = value }; it.onPlaceholder = { value -> placeholder = value }; it.render(state)
                    }, onRelease = { it.dispose() })
                    placeholder?.let { Text(it, Modifier.align(Alignment.Center).padding(16.dp).testTag(HeartTags.PLACEHOLDER),
                        textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                if (placeholder != null) Spacer(Modifier.height(16.dp))
                details?.let { Text(it, Modifier.padding(top = 8.dp, bottom = 16.dp).testTag(HeartTags.DETAILS).semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                if (state.chartError != null && signedIn) Action(R.string.weight_diary_retry, HeartTags.RETRY, outlined = true, action = onRetry)
            }
        }
    }
}
