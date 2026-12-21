package com.example.myhealth.ui.activity

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myhealth.R
import com.example.myhealth.ui.compose.*

object ExerciseCatalogTags {
    const val SEARCH = "exerciseSearch"
    const val LIST = "exerciseList"
    const val CREATE = "exerciseCreate"
    const val NEXT = "exerciseNext"
    const val PREVIOUS = "exercisePrevious"
    const val RETRY = "exerciseRetry"
    const val STATUS = "exerciseCatalogStatus"
    fun item(id: Int) = "exercise_$id"
}

/** The XML header, full-width exercise cards and paging/footer, using the existing catalog model. */
@Composable
fun ExerciseCatalogScreen(state: ExerciseCatalogViewModel.UiState, onQuery: (String) -> Unit,
    onPrevious: () -> Unit, onNext: () -> Unit, onRetry: () -> Unit, onCreate: () -> Unit, onSelect: (Int) -> Unit) {
    val signedIn = state.sessionId != null
    val list = rememberLazyListState()
    val context = "${state.sessionId}|${state.query}|${state.page}"
    var scrollContext by rememberSaveable { mutableStateOf(context) }
    LaunchedEffect(context) {
        if (scrollContext != context) { list.scrollToItem(0); scrollContext = context }
    }
    val status = when {
        !signedIn -> stringResource(R.string.product_session_changed)
        state.loading -> stringResource(R.string.page_loading)
        state.error != null -> stringResource(R.string.request_failed)
        state.total == 0 -> stringResource(R.string.page_empty)
        else -> stringResource(R.string.page_position, state.page,
            ((state.total.toLong() + ExerciseCatalogRepository.PAGE_SIZE - 1) / ExerciseCatalogRepository.PAGE_SIZE).coerceAtLeast(1).toInt(), state.total)
    }
    @Composable fun Header() {
        Column {
            Text(stringResource(R.string.ui_exercise_hint), Modifier.padding(bottom = 16.dp),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(state.query, onQuery, enabled = signedIn, singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 12.dp).testTag(ExerciseCatalogTags.SEARCH),
                label = { Text(stringResource(R.string.searchExercise)) }, shape = MaterialTheme.shapes.small,
                colors = myHealthFieldColors(), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next))
        }
    }
    @Composable fun Paging() {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (state.total > ExerciseCatalogRepository.PAGE_SIZE) MyHealthButton(onPrevious,
                enabled = signedIn && !state.loading && state.page > 1, top = 0.dp, minHeight = 48.dp,
                contentPadding = PaddingValues(0.dp), modifier = Modifier.width(48.dp).testTag(ExerciseCatalogTags.PREVIOUS)) {
                Icon(painterResource(R.drawable.ic_page_previous), stringResource(R.string.page_previous), Modifier.size(24.dp))
            }
            Text(status, Modifier.weight(1f).padding(4.dp).testTag(ExerciseCatalogTags.STATUS).semantics { liveRegion = LiveRegionMode.Polite },
                fontSize = 12.sp, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (signedIn && state.error != null) MyHealthButton(onRetry, top = 0.dp, minHeight = 48.dp,
                contentPadding = PaddingValues(0.dp), modifier = Modifier.width(80.dp).testTag(ExerciseCatalogTags.RETRY)) {
                Text(stringResource(R.string.retry_action), fontSize = 12.sp)
            }
            if (state.total > ExerciseCatalogRepository.PAGE_SIZE) MyHealthButton(onNext,
                enabled = signedIn && !state.loading && state.error == null && state.hasNext, top = 0.dp, minHeight = 48.dp,
                contentPadding = PaddingValues(0.dp), modifier = Modifier.width(48.dp).testTag(ExerciseCatalogTags.NEXT)) {
                Icon(painterResource(R.drawable.ic_page_next), stringResource(R.string.page_next), Modifier.size(24.dp))
            }
        }
    }
    val padding = dimensionResource(R.dimen.screen_padding)
    // As on the food catalog, short windows scroll the header/paging to keep the list reachable.
    val compact = LocalConfiguration.current.screenHeightDp < 400
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding().imePadding()
        .padding(start = padding, end = padding, top = padding)) {
        if (!compact) Header()
        LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag(ExerciseCatalogTags.LIST), state = list) {
            if (compact) item("header") { Header() }
            // Include position: the legacy repository permits repeated IDs in a response.
            itemsIndexed(state.items, key = { index, item -> "$index:${item.id}" }) { _, item ->
                Card(onClick = { onSelect(item.id) }, enabled = signedIn && !state.loading,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp).testTag(ExerciseCatalogTags.item(item.id)),
                    shape = MaterialTheme.shapes.large, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Box(Modifier.fillMaxWidth().padding(16.dp).heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) { Text(item.name) }
                }
            }
            if (compact) item("paging") { Paging() }
        }
        if (!compact) Paging()
        MyHealthButton(onCreate, enabled = signedIn, modifier = Modifier.fillMaxWidth().testTag(ExerciseCatalogTags.CREATE)) {
            Text(stringResource(R.string.addYourExercise))
        }
    }
}
