package com.example.myhealth.ui.activity

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myhealth.R
import com.example.myhealth.health.WorkoutNames
import com.example.myhealth.time.ApiDateTime
import com.example.myhealth.ui.compose.*
import com.example.myhealth.ui.diary.DiaryDates
import com.example.myhealth.validation.DecimalInput
import java.time.Instant
import java.time.format.DateTimeFormatter

object MeasurementDiaryTags {
    fun list(kind: String) = "${kind}DiaryList"
    fun period(kind: String) = "${kind}DiaryPeriod"
    fun export(kind: String) = "${kind}DiaryExport"
    fun next(kind: String) = "${kind}DiaryNext"
    fun previous(kind: String) = "${kind}DiaryPrevious"
    fun retry(kind: String) = "${kind}DiaryRetry"
    fun status(kind: String) = "${kind}DiaryStatus"
    fun row(kind: String, id: String) = "${kind}DiaryRow_$id"
    fun delete(kind: String, id: String) = "${kind}DiaryDelete_$id"
    fun value(id: Int) = "weightDiaryValue_$id"
}

/** Shared fixed header/list/paging structure from the two XML diaries. */
@Composable
private fun MeasurementDiaryFrame(kind: String, period: ActivityDiaryViewModel.Period, revision: Long,
    pages: Int, controlsEnabled: Boolean, canPrevious: Boolean, canNext: Boolean,
    retryVisible: Boolean, retryEnabled: Boolean, status: String, exportBusy: Boolean, exportLoaded: Int, exportTotal: Int,
    onPrevious: () -> Unit, onNext: () -> Unit, onRetry: () -> Unit, onPeriod: () -> Unit, onExport: () -> Unit,
    rows: LazyListScope.() -> Unit) {
    val list = rememberLazyListState()
    var renderedRevision by rememberSaveable { mutableLongStateOf(revision) }
    LaunchedEffect(revision) { if (renderedRevision != revision) { list.scrollToItem(0); renderedRevision = revision } }
    val padding = dimensionResource(R.dimen.screen_padding)
    val compact = LocalConfiguration.current.screenHeightDp < 400
    @Composable fun Header() {
        Column {
            MyHealthButton(onPeriod, enabled = controlsEnabled && !exportBusy, outlined = true, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                modifier = Modifier.fillMaxWidth().testTag(MeasurementDiaryTags.period(kind))) {
                Text(stringResource(R.string.diary_period_dates, DiaryDates.display(period.from), DiaryDates.display(period.to)), textAlign = TextAlign.Center)
            }
            MyHealthButton(onExport, enabled = controlsEnabled && !exportBusy, outlined = true, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                modifier = Modifier.fillMaxWidth().testTag(MeasurementDiaryTags.export(kind))) {
                Text(if (exportBusy) stringResource(R.string.export_loading, exportLoaded, exportTotal) else stringResource(R.string.ui_export_pdf), textAlign = TextAlign.Center)
            }
            if (kind == "activity" && retryVisible) MyHealthButton(onRetry, enabled = retryEnabled, outlined = true, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                modifier = Modifier.fillMaxWidth().testTag(MeasurementDiaryTags.retry(kind))) { Text(stringResource(R.string.retry_action), textAlign = TextAlign.Center) }
            if (kind == "weight") Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.ui_history_time), Modifier.weight(1.6f), fontWeight = FontWeight.Bold, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(R.string.weight_diary_weight), Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(48.dp))
            }
        }
    }
    @Composable fun Paging() {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (pages > 1) MyHealthButton(onPrevious, enabled = canPrevious, top = 0.dp, minHeight = 48.dp,
                contentPadding = PaddingValues(0.dp), modifier = Modifier.width(48.dp).testTag(MeasurementDiaryTags.previous(kind))) {
                if (kind == "activity") {
                    val label = stringResource(R.string.page_previous)
                    Text(stringResource(R.string.diary_previous_symbol), Modifier.semantics { contentDescription = label })
                }
                else Icon(painterResource(R.drawable.ic_page_previous), stringResource(R.string.page_previous), Modifier.size(24.dp))
            }
            Text(status, Modifier.weight(1f).padding(4.dp).testTag(MeasurementDiaryTags.status(kind)).semantics { liveRegion = LiveRegionMode.Polite },
                fontSize = 12.sp, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (kind == "weight" && retryVisible) MyHealthButton(onRetry, enabled = retryEnabled, top = 0.dp, minHeight = 48.dp,
                contentPadding = PaddingValues(0.dp), modifier = Modifier.width(80.dp).testTag(MeasurementDiaryTags.retry(kind))) {
                Text(stringResource(R.string.retry_action), fontSize = 12.sp)
            }
            if (pages > 1) MyHealthButton(onNext, enabled = canNext, top = 0.dp, minHeight = 48.dp,
                contentPadding = PaddingValues(0.dp), modifier = Modifier.width(48.dp).testTag(MeasurementDiaryTags.next(kind))) {
                if (kind == "activity") {
                    val label = stringResource(R.string.page_next)
                    Text(stringResource(R.string.diary_next_symbol), Modifier.semantics { contentDescription = label })
                }
                else Icon(painterResource(R.drawable.ic_page_next), stringResource(R.string.page_next), Modifier.size(24.dp))
            }
        }
    }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding()
        .padding(start = padding, end = padding, top = 8.dp)) {
        if (!compact) Header()
        LazyColumn(Modifier.fillMaxWidth().weight(1f).testTag(MeasurementDiaryTags.list(kind)), state = list) {
            if (compact) item("header") { Header() }
            rows()
            if (compact) item("paging") { Paging() }
        }
        if (!compact) Paging()
    }
}

@Composable
fun ActivityDiaryScreen(state: ActivityDiaryViewModel.UiState, exportBusy: Boolean, exportLoaded: Int, exportTotal: Int,
    onPrevious: () -> Unit, onNext: () -> Unit, onRetry: () -> Unit, onPeriod: () -> Unit, onExport: () -> Unit,
    onDelete: (ActivityDiarySource.Key) -> Unit) {
    val context = LocalContext.current
    val code = (state.error as? ActivityDiaryRepository.Failure.Http)?.code
    val status = when {
        state.sessionId == null -> stringResource(R.string.product_session_changed)
        state.loading -> stringResource(R.string.page_loading)
        code == 404 -> stringResource(R.string.activity_diary_unavailable)
        code == 400 -> stringResource(R.string.watch_heart_range)
        state.error != null -> stringResource(R.string.request_failed)
        state.notice == ActivityDiaryViewModel.Notice.DELETE_FAILED -> stringResource(R.string.diary_delete_failed)
        state.notice == ActivityDiaryViewModel.Notice.DELETE_UNCERTAIN -> stringResource(R.string.activity_delete_uncertain)
        state.total == 0 -> stringResource(R.string.page_empty)
        else -> stringResource(R.string.page_position, state.page, state.pages, state.total)
    }
    MeasurementDiaryFrame("activity", state.period, state.revision, state.pages,
        state.controlsEnabled, state.canPrevious, state.canNext, state.sessionId != null && state.error != null,
        state.controlsEnabled && !state.loading, status, exportBusy, exportLoaded, exportTotal,
        onPrevious, onNext, onRetry, onPeriod, onExport) {
        itemsIndexed(state.items, key = { index, item -> "$index:${item.key.source}:${item.key.id}" }) { _, item ->
            val id = "${item.key.source}_${item.key.id}"
            MyHealthCard(Modifier.padding(bottom = 12.dp).testTag(MeasurementDiaryTags.row("activity", id))) {
                Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(item.name?.takeIf { it.isNotBlank() } ?: WorkoutNames.forType(context, item.exerciseType), fontWeight = FontWeight.Bold)
                        Text(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm").withZone(state.period.zone).format(Instant.ofEpochMilli(item.startMs)), fontSize = 12.sp)
                        Text(stringResource(R.string.activity_diary_duration, DecimalInput.formatRounded(item.durationSeconds / 60.0)))
                        item.calories?.let { Text(stringResource(R.string.activity_diary_kcal, DecimalInput.formatCalories(it))) }
                        Text(stringResource(if (item.key.source == "watch") R.string.activity_diary_watch else R.string.activity_diary_manual), fontSize = 12.sp)
                    }
                    IconButton(onClick = { onDelete(item.key) }, enabled = state.controlsEnabled && !state.loading,
                        modifier = Modifier.size(48.dp).testTag(MeasurementDiaryTags.delete("activity", id))) {
                        Icon(painterResource(R.drawable.ic_ui_delete), stringResource(R.string.diary_delete_entry_title), Modifier.size(24.dp), tint = colorResource(R.color.app_error))
                    }
                }
            }
        }
    }
}

@Composable
fun WeightDiaryScreen(state: WeightDiaryViewModel.UiState, exportBusy: Boolean, exportLoaded: Int, exportTotal: Int,
    onPrevious: () -> Unit, onNext: () -> Unit, onRetry: () -> Unit, onPeriod: () -> Unit, onExport: () -> Unit,
    onDelete: (Int) -> Unit) {
    val status = when {
        state.sessionId == null -> stringResource(R.string.product_session_changed)
        state.loading || state.deleting != null -> stringResource(R.string.page_loading)
        state.error != null -> stringResource(R.string.request_failed)
        state.notice == WeightDiaryViewModel.Notice.DELETE_FAILED -> stringResource(R.string.diary_delete_failed)
        state.notice == WeightDiaryViewModel.Notice.DELETE_UNCERTAIN -> stringResource(R.string.activity_delete_uncertain)
        state.total == 0 -> stringResource(R.string.page_empty)
        else -> stringResource(R.string.page_position, state.page, state.pages, state.total)
    }
    MeasurementDiaryFrame("weight", state.period, state.revision, state.pages,
        state.controlsEnabled, state.canPrevious, state.canNext, state.sessionId != null && state.error != null,
        state.controlsEnabled && !state.loading, status, exportBusy, exportLoaded, exportTotal,
        onPrevious, onNext, onRetry, onPeriod, onExport) {
        itemsIndexed(state.items, key = { index, item -> "$index:${item.id}" }) { _, item ->
            MyHealthCard(Modifier.padding(bottom = 12.dp).testTag(MeasurementDiaryTags.row("weight", item.id.toString()))) {
                Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1.6f).heightIn(min = 48.dp), verticalArrangement = Arrangement.Center) {
                        Text(ApiDateTime.format(item.datetime, "HH:mm", state.period.zone))
                        Text(ApiDateTime.format(item.datetime, "dd.MM.yyyy", state.period.zone), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Box(Modifier.weight(1f).heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) {
                        Text(DecimalInput.format(item.weight), Modifier.testTag(MeasurementDiaryTags.value(item.id)))
                    }
                    IconButton(onClick = { onDelete(item.id) }, enabled = state.controlsEnabled && !state.loading,
                        modifier = Modifier.size(48.dp).testTag(MeasurementDiaryTags.delete("weight", item.id.toString()))) {
                        Icon(painterResource(R.drawable.ic_ui_delete), stringResource(R.string.measurement_delete,
                            ApiDateTime.format(item.datetime, "dd.MM.yyyy HH:mm", state.period.zone)), Modifier.size(24.dp), tint = colorResource(R.color.app_error))
                    }
                }
            }
        }
    }
}
