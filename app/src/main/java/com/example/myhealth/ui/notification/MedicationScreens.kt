package com.example.myhealth.ui.notification

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.myhealth.R
import com.example.myhealth.ui.compose.*

object MedicationTags {
    const val ENTRY_NAME = "medicationEntryName"
    const val DESCRIPTION = "medicationDescription"
    const val SAVE = "medicationSave"
    const val SAVE_STATUS = "medicationSaveStatus"
    const val SAVE_PROGRESS = "medicationSaveProgress"
    const val SCHEDULE = "medicationSchedule"
    const val STATUS = "medicineStatus"
    const val RETRY = "medicineRetry"
    const val REMINDER_STATUS = "reminderStatus"
    const val SETTINGS = "reminderSettings"
    fun card(slot: MedicationTimeSlot) = "medicineCard_${slot.apiValue}"
    fun add(slot: MedicationTimeSlot) = "medicineAdd_${slot.apiValue}"
    fun time(slot: MedicationTimeSlot) = "reminderTime_${slot.apiValue}"
    fun clear(slot: MedicationTimeSlot) = "reminderClear_${slot.apiValue}"
    fun key(key: MedicationScheduleViewModel.Key) = key.id?.let {"server_$it"} ?: "legacy_${key.legacySlot!!.apiValue}"
    fun row(key: MedicationScheduleViewModel.Key) = "medicineRow_${key(key)}"
    fun details(key: MedicationScheduleViewModel.Key) = "medicineDetails_${key(key)}"
    fun delete(key: MedicationScheduleViewModel.Key) = "medicineDelete_${key(key)}"
    fun legacy(key: MedicationScheduleViewModel.Key) = "medicineLegacy_${key(key)}"
}

data class MedicationReminderUi(val times: Map<MedicationTimeSlot, String> = emptyMap(),
    val notifications: Boolean = true, val exact: Boolean = true)

@Composable
private fun MedicationFrame(tag: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding().imePadding()
        .verticalScroll(rememberScrollState()).testTag(tag).padding(horizontal = dimensionResource(R.dimen.screen_padding))
        .padding(top = dimensionResource(R.dimen.screen_padding), bottom = 32.dp), content = content)
}

@Composable
private fun MedicationSupporting(text: String, tag: String? = null) {
    Text(text, (if(tag == null) Modifier else Modifier.testTag(tag).semantics {liveRegion = LiveRegionMode.Polite})
        .fillMaxWidth().padding(bottom = 16.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun MedicationEntryScreen(state: MedicationEntryViewModel.UiState, onSave: () -> Unit) {
    MedicationFrame("medicationEntry") {
        Text(state.entry?.name.orEmpty(), Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 12.dp).testTag(MedicationTags.ENTRY_NAME), style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(state.entry?.description.orEmpty(), {}, readOnly = true, minLines = 3,
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 12.dp).testTag(MedicationTags.DESCRIPTION).focusProperties {canFocus = false},
            label = {Text(stringResource(R.string.ui_description))}, shape = MaterialTheme.shapes.small,
            colors = myHealthFieldColors().copy(unfocusedIndicatorColor = colorResource(com.google.android.material.R.color.mtrl_outlined_stroke_color)))
        if(state.submission == MedicationEntryViewModel.Submission.SAVING) LinearProgressIndicator(Modifier.fillMaxWidth().testTag(MedicationTags.SAVE_PROGRESS))
        val status = when(state.submission) {
            MedicationEntryViewModel.Submission.SAVING -> R.string.medication_saving
            MedicationEntryViewModel.Submission.FAILED -> R.string.medication_save_failed
            MedicationEntryViewModel.Submission.UNCERTAIN -> R.string.medication_save_uncertain
            else -> null
        }
        if(status != null) Text(stringResource(status), Modifier.testTag(MedicationTags.SAVE_STATUS).semantics {liveRegion = LiveRegionMode.Polite}, style = MaterialTheme.typography.bodyMedium)
        MyHealthButton(onSave, Modifier.fillMaxWidth().testTag(MedicationTags.SAVE), enabled = state.canSave,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
            Text(stringResource(if(state.submission == MedicationEntryViewModel.Submission.UNCERTAIN)R.string.medication_save_again else R.string.save), textAlign = TextAlign.Center)
        }
    }
}

@Composable
fun MedicationScheduleScreen(state: MedicationScheduleViewModel.UiState, reminders: MedicationReminderUi,
    onRetry: () -> Unit, onSettings: () -> Unit, onAdd: (MedicationTimeSlot) -> Unit,
    onTime: (MedicationTimeSlot) -> Unit, onClear: (MedicationTimeSlot) -> Unit,
    onDetails: (MedicationScheduleViewModel.Row) -> Unit, onDelete: (MedicationScheduleViewModel.Row) -> Unit) {
    MedicationFrame(MedicationTags.SCHEDULE) {
        MedicationSupporting(stringResource(R.string.medication_schedule_hint))
        if(!reminders.notifications || !reminders.exact) {
            MedicationSupporting(stringResource(if(!reminders.notifications) R.string.medication_status_blocked else R.string.medication_status_approximate), MedicationTags.REMINDER_STATUS)
            MyHealthButton(onSettings, Modifier.fillMaxWidth().padding(bottom = 16.dp).testTag(MedicationTags.SETTINGS), outlined = true, top = 0.dp,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
                Text(stringResource(if(!reminders.notifications) R.string.medication_notification_settings else R.string.medication_exact_settings), textAlign = TextAlign.Center)
            }
        }
        if(state.loading || state.deleting != null) LinearProgressIndicator(Modifier.fillMaxWidth().height(4.dp))
        val status = when {
            state.owner == null -> R.string.product_session_changed
            state.error != null -> R.string.medication_load_failed
            state.notice == MedicationScheduleViewModel.Notice.DELETE_FAILED -> R.string.medication_delete_failed
            state.notice == MedicationScheduleViewModel.Notice.DELETE_UNCERTAIN -> R.string.medication_delete_uncertain
            else -> null
        }
        if(status != null) MedicationSupporting(stringResource(status), MedicationTags.STATUS)
        if(state.error != null || state.notice != null) MyHealthButton(onRetry, Modifier.fillMaxWidth().testTag(MedicationTags.RETRY),
            outlined = true, enabled = state.controlsEnabled && !state.loading, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {Text(stringResource(R.string.retry_action))}
        for(slot in MedicationTimeSlot.values()) {
            MyHealthCard(Modifier.padding(bottom = 12.dp).testTag(MedicationTags.card(slot))) {
                Column(Modifier.padding(16.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                        Text(stringResource(slot.title), Modifier.weight(1f).padding(bottom = 12.dp), style = MaterialTheme.typography.titleMedium)
                        Icon(painterResource(slot.icon), null, Modifier.padding(start = 12.dp).size(32.dp), tint = MaterialTheme.colorScheme.primary)
                    }
                    val rows = state.rows.filter {it.slot == slot}
                    if(state.loaded && rows.isEmpty()) MedicationSupporting(stringResource(R.string.medication_empty))
                    for(row in rows) Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).testTag(MedicationTags.row(row.key)), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).heightIn(min = 48.dp).testTag(MedicationTags.details(row.key))
                            .clickable(enabled = state.controlsEnabled && !state.loading) {onDetails(row)}.padding(top = 12.dp, bottom = 12.dp, end = 8.dp)) {
                            Text(row.name, style = MaterialTheme.typography.bodyLarge)
                            if(row.key.legacySlot != null) Text(stringResource(R.string.medication_legacy_note), Modifier.testTag(MedicationTags.legacy(row.key)),
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton({onDelete(row)}, Modifier.size(48.dp).testTag(MedicationTags.delete(row.key)), enabled = state.controlsEnabled && !state.loading) {
                            Icon(painterResource(R.drawable.ic_ui_delete), stringResource(R.string.medication_remove_named,row.name), Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                    val title = stringResource(slot.title)
                    val addDescription = stringResource(R.string.medication_add) + ": " + title
                    MyHealthButton({onAdd(slot)}, Modifier.fillMaxWidth().testTag(MedicationTags.add(slot)).semantics {contentDescription = addDescription},
                        outlined = true, enabled = state.controlsEnabled, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
                        Icon(painterResource(R.drawable.ic_ui_add), null, Modifier.size(24.dp));Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.medication_add), textAlign = TextAlign.Center)
                    }
                    HorizontalDivider(Modifier.padding(top = 16.dp, bottom = 12.dp), thickness = 1.dp, color = MaterialTheme.colorScheme.outline)
                    Text(stringResource(R.string.medication_reminder), style = MaterialTheme.typography.bodyLarge)
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        val time = reminders.times[slot]
                        val description = if(time != null) stringResource(R.string.medication_time_accessibility,title,time) else title + ": " + stringResource(R.string.medication_set_time)
                        MyHealthButton({onTime(slot)}, Modifier.weight(1f).testTag(MedicationTags.time(slot)).semantics {contentDescription = description},
                            outlined = true, top = 0.dp, enabled = state.owner != null, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
                            Icon(painterResource(R.drawable.ic_ui_clock), null, Modifier.size(24.dp));Spacer(Modifier.width(8.dp))
                            Text(if(time == null) stringResource(R.string.medication_set_time) else stringResource(R.string.medication_time,time), textAlign = TextAlign.Center)
                        }
                        if(time != null) IconButton({onClear(slot)}, Modifier.padding(start = 8.dp).size(48.dp).testTag(MedicationTags.clear(slot)), enabled = state.owner != null) {
                            Icon(painterResource(R.drawable.ic_ui_delete), stringResource(R.string.medication_clear_reminder) + ": " + title, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
}
