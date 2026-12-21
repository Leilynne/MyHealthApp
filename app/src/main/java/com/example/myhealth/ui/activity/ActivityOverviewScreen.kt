package com.example.myhealth.ui.activity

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
import com.example.myhealth.validation.DecimalInput
import com.example.myhealth.validation.NumericText
import com.github.mikephil.charting.charts.BarChart
import com.github.mikephil.charting.charts.LineChart
import java.util.Locale

object ActivityOverviewTags {
    const val CONTENT = "overviewContent"
    const val INPUT = "overviewWeightInput"
    const val SAVE = "overviewWeightSave"
    const val WEIGHT_STATUS = "overviewWeightStatus"
    const val TARGET = "overviewTargetWeight"
    const val BMI = "overviewBmi"
    const val BMI_CATEGORY = "overviewBmiCategory"
    const val WEIGHT_DIARY = "overviewWeightDiary"
    const val PROFILE_RETRY = "overviewProfileRetry"
    const val ENERGY = "overviewEnergy"
    const val ENERGY_TITLE = "overviewEnergyTitle"
    const val ENERGY_RETRY = "overviewEnergyRetry"
    const val ADD_EXERCISE = "overviewAddExercise"
    const val ACTIVITY_DIARY = "overviewActivityDiary"
    const val MODE = "overviewMode"
    const val PERIOD = "overviewPeriod"
    const val RANGE = "overviewRange"
    const val CHART = "overviewChart"
    const val CHART_DETAILS = "overviewChartDetails"
    const val CHART_RETRY = "overviewChartRetry"
}

/** Keeps the original Spinner popup and pending custom-period selection until the calendar closes. */
class ActivityOverviewPickers {
    internal var period: Spinner? = null
    fun resetPeriod(value: Int) { period?.setSelection(value) }
    fun release() { period = null }
}

private class OverviewSpinner(context: Context) : AppCompatSpinner(context) {
    var applied: Int? = null
    var onSelect: (Int) -> Unit = {}
}

@Composable
private fun OverviewSpinner(id: Int, labels: List<Int>, selected: Int, enabled: Boolean, tag: String,
    pickers: ActivityOverviewPickers, onSelect: (Int) -> Unit) {
    val strings = labels.map { stringResource(it) }
    AndroidView(modifier = Modifier.fillMaxWidth().height(56.dp).padding(bottom = 0.dp).testTag(tag), factory = { context ->
        OverviewSpinner(context).apply {
            this.id = id
            isSaveEnabled = false
            contentDescription = context.getString(if (id == R.id.activityParameterEnum) R.string.ui_metric else R.string.ui_period)
            setBackgroundResource(R.drawable.bg_edittext_rounded)
            val pad = (12 * resources.displayMetrics.density).toInt()
            setPadding(pad, 0, pad, 0)
            adapter = ArrayAdapter(context, android.R.layout.simple_spinner_item, strings).apply {
                setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            }
            // Apply the model before the initial layout can deliver a selection callback.
            applied = selected
            setSelection(selected)
            if (id == R.id.timeForGraphic) pickers.period = this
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

/** The existing renderer receives explicit chart views and publishes the selected-point text. */
private class OverviewChartView(context: Context) : FrameLayout(context) {
    val bar = BarChart(context).apply { id = R.id.barChart; contentDescription = context.getString(R.string.ui_chart_description) }
    val line = LineChart(context).apply { id = R.id.weightLineChart; contentDescription = context.getString(R.string.weight_line_description) }
    var onDetails: (String?) -> Unit = {}
    private val renderer = ActivityChartRenderer(context, bar, line) { onDetails(it) }
    private var last: ActivityOverviewViewModel.UiState? = null
    init { addView(bar, LayoutParams(-1, -1)); addView(line, LayoutParams(-1, -1)) }
    fun render(state: ActivityOverviewViewModel.UiState) {
        val old = last
        if (old == null || old.chart !== state.chart || old.mode != state.mode || old.period != state.period ||
            old.chartLoading != state.chartLoading || old.chartError != state.chartError || old.sessionId != state.sessionId) {
            renderer.render(state.chart, state.mode, state.period.range(), state.chartLoading, state.chartError)
        }
        last = state
    }
    fun dispose() { renderer.dispose(); last = null; onDetails = {} }
}

@Composable
fun ActivityOverviewScreen(state: ActivityOverviewViewModel.UiState, pickers: ActivityOverviewPickers,
    onEdit: (String) -> Unit, onSave: () -> Unit, onProfileRetry: () -> Unit, onEnergyRetry: () -> Unit,
    onChartRetry: () -> Unit, onMode: (Int) -> Unit, onPreset: (Int) -> Unit, onRange: () -> Unit,
    onWeightDiary: () -> Unit, onActivityDiary: () -> Unit, onAddExercise: () -> Unit) {
    val padding = dimensionResource(R.dimen.screen_padding)
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val signedIn = state.sessionId != null
    var details by remember(state.sessionId) { mutableStateOf<String?>(null) }
    @Composable fun Section(label: Int) { Text(stringResource(label), Modifier.padding(top = 16.dp, bottom = 12.dp), style = MaterialTheme.typography.titleMedium) }
    @Composable fun Supporting(label: Int) { Text(stringResource(label), Modifier.padding(bottom = 16.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    @Composable fun Action(label: Int, tag: String, enabled: Boolean = signedIn, outlined: Boolean = false, action: () -> Unit) {
        MyHealthButton(action, enabled = enabled, outlined = outlined, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp), modifier = Modifier.fillMaxWidth().testTag(tag)) { Text(stringResource(label), textAlign = TextAlign.Center) }
    }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding().imePadding()
        .verticalScroll(rememberScrollState()).testTag(ActivityOverviewTags.CONTENT)
        .padding(start = padding, end = padding, top = padding, bottom = 32.dp)) {
        Supporting(R.string.ui_activity_hint)
        MyHealthCard(Modifier.padding(bottom = 12.dp)) {
            Column(Modifier.padding(16.dp)) {
                OutlinedTextField(state.input, { if (NumericText.accepts(it, true)) onEdit(it) }, enabled = state.editable, singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 12.dp).testTag(ActivityOverviewTags.INPUT),
                    label = { Text(stringResource(R.string.ui_weight_label)) }, shape = MaterialTheme.shapes.small, colors = myHealthFieldColors(),
                    isError = state.inputError != null, supportingText = state.inputError?.let { error -> { Text(error) } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
                    keyboardActions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Next) }))
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.targetWeight), Modifier.weight(1f).padding(end = 12.dp))
                    Text(state.profile?.targetWeight?.let { stringResource(R.string.weight_kg_value, DecimalInput.format(it)) } ?: "—",
                        Modifier.testTag(ActivityOverviewTags.TARGET), fontWeight = FontWeight.Bold)
                }
                Text(stringResource(R.string.ui_bmi_label), Modifier.padding(top = 12.dp, bottom = 4.dp))
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(state.bmi?.let { String.format(Locale.getDefault(), "%.1f", it) } ?: "—",
                        Modifier.padding(end = 16.dp).testTag(ActivityOverviewTags.BMI), fontSize = 28.sp, fontWeight = FontWeight.Bold)
                    state.bmi?.let { bmi ->
                        val category = when (Bmi.category(bmi)) {
                            Bmi.Category.UNDERWEIGHT -> R.string.bmi_underweight
                            Bmi.Category.NORMAL -> R.string.bmi_normal
                            Bmi.Category.OVERWEIGHT -> R.string.bmi_overweight
                            Bmi.Category.OBESITY_I -> R.string.bmi_obesity_i
                            Bmi.Category.OBESITY_II -> R.string.bmi_obesity_ii
                            else -> R.string.bmi_obesity_iii
                        }
                        Text(stringResource(category), Modifier.weight(1f).testTag(ActivityOverviewTags.BMI_CATEGORY).semantics { liveRegion = LiveRegionMode.Polite })
                    }
                }
                Action(if (state.submission == ActivityOverviewViewModel.Submission.SAVING) R.string.weight_saving else R.string.weight_record,
                    ActivityOverviewTags.SAVE, state.editable) { keyboard?.hide(); focus.clearFocus(); onSave() }
                Action(R.string.diary, ActivityOverviewTags.WEIGHT_DIARY, outlined = true, action = onWeightDiary)
                if (state.profileError) Action(R.string.overview_profile_retry, ActivityOverviewTags.PROFILE_RETRY, outlined = true, action = onProfileRetry)
                val status = when (state.submission) {
                    ActivityOverviewViewModel.Submission.SUCCEEDED -> R.string.weight_saved
                    ActivityOverviewViewModel.Submission.FAILED -> R.string.weight_save_failed
                    ActivityOverviewViewModel.Submission.UNCERTAIN -> R.string.weight_save_uncertain
                    else -> null
                }
                if (status != null) Text(stringResource(status), Modifier.padding(top = 8.dp).testTag(ActivityOverviewTags.WEIGHT_STATUS)
                    .semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        MyHealthCard(Modifier.padding(bottom = 12.dp)) {
            Column(Modifier.padding(16.dp)) {
                Text(stringResource(if (state.energy?.manualOnly == true) R.string.activity_energy_manual else R.string.activity_energy_total),
                    Modifier.padding(top = 16.dp, bottom = 12.dp).testTag(ActivityOverviewTags.ENERGY_TITLE), style = MaterialTheme.typography.titleMedium)
                Text(state.energy?.calories?.let(DecimalInput::formatCalories) ?: "—", Modifier.padding(bottom = 8.dp).testTag(ActivityOverviewTags.ENERGY), fontSize = 28.sp, fontWeight = FontWeight.Bold)
                Supporting(R.string._kkal)
                if (state.energyError) Action(R.string.overview_energy_retry, ActivityOverviewTags.ENERGY_RETRY, outlined = true, action = onEnergyRetry)
                Action(R.string.ui_add_exercise, ActivityOverviewTags.ADD_EXERCISE, action = onAddExercise)
                Action(R.string.activity_diary_title, ActivityOverviewTags.ACTIVITY_DIARY, outlined = true, action = onActivityDiary)
            }
        }
        MyHealthCard(Modifier.padding(bottom = 12.dp)) {
            Column(Modifier.padding(16.dp)) {
                Section(R.string.ui_dynamics)
                Section(R.string.ui_metric)
                OverviewSpinner(R.id.activityParameterEnum, listOf(R.string.activity_chart_mode, R.string.activity_chart_weight), state.mode,
                    signedIn, ActivityOverviewTags.MODE, pickers, onMode)
                Spacer(Modifier.height(12.dp))
                Section(R.string.ui_period)
                OverviewSpinner(R.id.timeForGraphic, listOf(R.string.diary_day, R.string.diary_week, R.string.diary_month, R.string.diary_custom_period),
                    state.period.preset, signedIn, ActivityOverviewTags.PERIOD, pickers, onPreset)
                Spacer(Modifier.height(12.dp))
                MyHealthButton(onRange, outlined = true, enabled = signedIn, top = 0.dp, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp), modifier = Modifier.fillMaxWidth().testTag(ActivityOverviewTags.RANGE)) {
                    Text(stringResource(R.string.diary_period_dates, DiaryDates.display(state.period.from), DiaryDates.display(state.period.to)), fontSize = 14.sp, textAlign = TextAlign.Center)
                }
                AndroidView(modifier = Modifier.fillMaxWidth().padding(top = 12.dp).height(280.dp).testTag(ActivityOverviewTags.CHART),
                    factory = { OverviewChartView(it) }, update = { it.onDetails = { value -> details = value }; it.render(state) }, onRelease = { it.dispose() })
                details?.let { Text(it, Modifier.padding(top = 8.dp, bottom = 16.dp).testTag(ActivityOverviewTags.CHART_DETAILS)
                    .semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                if (state.chartError) Action(R.string.weight_diary_retry, ActivityOverviewTags.CHART_RETRY, outlined = true, action = onChartRetry)
            }
        }
    }
}
