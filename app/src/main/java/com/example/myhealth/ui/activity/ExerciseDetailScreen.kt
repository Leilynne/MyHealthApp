package com.example.myhealth.ui.activity

import android.view.View
import android.view.ViewGroup
import android.widget.NumberPicker
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.myhealth.R
import com.example.myhealth.ui.compose.*
import java.text.NumberFormat

object ExerciseDetailTags {
    const val CONTENT = "exerciseDetailContent"
    const val NAME = "exerciseName"
    const val DESCRIPTION = "exerciseDescription"
    const val DURATION = "exerciseDuration"
    const val CALORIES = "exerciseCalories"
    const val DURATION_ERROR = "exerciseDurationError"
    const val SAVE = "exerciseSave"
    const val RETRY = "exerciseLoadRetry"
    const val STATUS = "exerciseDetailStatus"
}

/** Retains the native wheels and commits any unconfirmed keyboard text before save/pause. */
class ExerciseDurationPickers {
    internal var hours: NumberPicker? = null
    internal var minutes: NumberPicker? = null
    internal var onDuration: (Int, Int) -> Unit = { _, _ -> }
    fun commit(hours: Int, minutes: Int) {
        val h = this.hours ?: return
        val m = this.minutes ?: return
        // A lifecycle event can precede the next Compose frame. Do not overwrite a newer
        // model value with an unfocused wheel that has not received its update yet.
        if (!h.hasFocus() && h.value != hours) h.value = hours
        if (!m.hasFocus() && m.value != minutes) m.value = minutes
        h.clearFocus()
        m.clearFocus()
        onDuration(h.value, m.value)
    }
    fun release() { hours = null; minutes = null; onDuration = { _, _ -> } }
}

private fun View.setPickerEnabled(enabled: Boolean) {
    isEnabled = enabled
    if (this is ViewGroup) for (i in 0 until childCount) getChildAt(i).setPickerEnabled(enabled)
}
private fun View.disablePickerSaving() {
    isSaveEnabled = false
    if (this is ViewGroup) for (i in 0 until childCount) getChildAt(i).disablePickerSaving()
}

@Composable
private fun DurationWheel(hours: Boolean, value: Int, enabled: Boolean, pickers: ExerciseDurationPickers, modifier: Modifier) {
    val label = stringResource(if (hours) R.string.hour else R.string.minute)
    Column(modifier) {
        AndroidView(modifier = Modifier.fillMaxWidth().height(144.dp), factory = { context ->
            NumberPicker(context).apply {
                id = if (hours) R.id.hoursPicker else R.id.minutesPicker
                minValue = 0
                maxValue = if (hours) 23 else 59
                wrapSelectorWheel = false
                descendantFocusability = NumberPicker.FOCUS_BEFORE_DESCENDANTS
                contentDescription = label
                disablePickerSaving()
                this.value = value
                if (hours) pickers.hours = this else pickers.minutes = this
                setOnValueChangedListener { _, _, new ->
                    pickers.onDuration(if (hours) new else pickers.hours?.value ?: 0,
                        if (hours) pickers.minutes?.value ?: 0 else new)
                }
            }
        }, update = {
            if (it.value != value) it.value = value
            it.setPickerEnabled(enabled)
        }, onRelease = {
            if (hours && pickers.hours === it) pickers.hours = null
            if (!hours && pickers.minutes === it) pickers.minutes = null
        })
        Text(label, Modifier.align(Alignment.CenterHorizontally), style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
fun ExerciseDetailScreen(state: ExerciseDetailViewModel.UiState, pickers: ExerciseDurationPickers,
    onDuration: (Int, Int) -> Unit, onRetry: () -> Unit, onSave: () -> Unit) {
    SideEffect { pickers.onDuration = onDuration }
    val busy = state.loading || state.submission == ExerciseDetailViewModel.Submission.SAVING
    val status = when {
        !state.sessionValid -> R.string.product_session_changed
        state.exerciseId == null -> R.string.exercise_invalid_id
        state.submission == ExerciseDetailViewModel.Submission.SAVING -> R.string.exercise_session_saving
        state.submission == ExerciseDetailViewModel.Submission.SUCCEEDED -> R.string.exercise_session_saved
        state.submission == ExerciseDetailViewModel.Submission.UNCERTAIN -> R.string.exercise_session_uncertain
        state.submission == ExerciseDetailViewModel.Submission.FAILED -> R.string.request_failed
        state.loading -> R.string.exercise_detail_loading
        state.loadError != null -> R.string.exercise_detail_load_failed
        else -> null
    }
    val padding = dimensionResource(R.dimen.screen_padding)
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding().imePadding()
        .verticalScroll(rememberScrollState()).testTag(ExerciseDetailTags.CONTENT)
        .padding(start = padding, end = padding, top = padding, bottom = 32.dp)) {
        Text(state.exercise?.name.orEmpty(), Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 12.dp).testTag(ExerciseDetailTags.NAME),
            style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(state.exercise?.description.orEmpty(), {}, readOnly = true, minLines = 3,
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 12.dp).testTag(ExerciseDetailTags.DESCRIPTION),
            label = { Text(stringResource(R.string.ui_description)) }, shape = MaterialTheme.shapes.small, colors = myHealthFieldColors())
        MyHealthCard(Modifier.padding(bottom = 12.dp).testTag(ExerciseDetailTags.DURATION)) {
            Column(Modifier.padding(16.dp)) {
                Text(stringResource(R.string.during), Modifier.padding(top = 16.dp, bottom = 12.dp), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.ui_duration_hint), Modifier.padding(bottom = 16.dp),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    DurationWheel(true, state.hours, state.editable, pickers, Modifier.weight(1f))
                    DurationWheel(false, state.minutes, state.editable, pickers, Modifier.weight(1f))
                }
            }
        }
        if (state.durationError) Text(stringResource(R.string.exercise_duration_required), Modifier.padding(bottom = 16.dp)
            .testTag(ExerciseDetailTags.DURATION_ERROR).semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        state.calories?.let { Text(stringResource(R.string.exercise_calories_preview, NumberFormat.getIntegerInstance().format(it)),
            Modifier.testTag(ExerciseDetailTags.CALORIES)) }
        Text(stringResource(R.string.exercise_session_time_hint), Modifier.padding(bottom = 16.dp),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (busy) CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally).size(48.dp))
        if (status != null) Text(stringResource(status), Modifier.padding(bottom = 16.dp).testTag(ExerciseDetailTags.STATUS)
            .semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (state.sessionValid && state.loadError != null) MyHealthButton(onRetry, modifier = Modifier.fillMaxWidth().testTag(ExerciseDetailTags.RETRY)) {
            Text(stringResource(R.string.retry_action))
        }
        MyHealthButton(onSave, enabled = state.canSave, modifier = Modifier.fillMaxWidth().testTag(ExerciseDetailTags.SAVE)) {
            Text(stringResource(if (state.submission == ExerciseDetailViewModel.Submission.UNCERTAIN) R.string.exercise_save_again else R.string.save))
        }
    }
}
