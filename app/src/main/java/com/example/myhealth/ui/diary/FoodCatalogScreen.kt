package com.example.myhealth.ui.diary

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import com.example.myhealth.ui.compose.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.myhealth.R

object FoodCatalogTags {
    const val SEARCH = "foodSearch"
    const val LIST = "foodList"
    const val CREATE = "createFood"
    const val NEXT = "foodNext"
    const val PREVIOUS = "foodPrevious"
    const val RETRY = "foodRetry"
    const val STATUS = "foodStatus"
    const val CLEAR = "clearFoodSearch"
    fun food(id: Int) = "food_$id"
}

/** Presentation only. Query, pages, requests and session ownership remain in the existing model. */
@Composable
fun FoodCatalogScreen(
    state: FoodCatalogViewModel.UiState,
    onQuery: (String) -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onRetry: () -> Unit,
    onCreate: () -> Unit,
    onSelect: (Int) -> Unit,
) {
    val list = rememberLazyListState()
    val context = "${state.sessionId}|${state.query}|${state.page}"
    var scrollContext by rememberSaveable { mutableStateOf(context) }
    LaunchedEffect(context) {
        if (scrollContext != context) { list.scrollToItem(0); scrollContext = context }
    }
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val signedIn = state.sessionId != null
    LaunchedEffect(signedIn) { if (!signedIn) { keyboard?.hide(); focus.clearFocus() } }
    val status = when {
        !signedIn -> stringResource(R.string.product_session_changed)
        state.loading -> stringResource(R.string.page_loading)
        state.error != null -> stringResource(R.string.request_failed)
        state.total == 0 -> stringResource(R.string.page_empty)
        else -> stringResource(R.string.page_position, state.page,
            ((state.total.toLong() + FoodCatalogRepository.PAGE_SIZE - 1) / FoodCatalogRepository.PAGE_SIZE).coerceAtLeast(1).toInt(), state.total)
    }
    val padding = dimensionResource(R.dimen.screen_padding)
    val landscape = LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    @Composable fun Header() {
        Column {
            if (!landscape) Text(stringResource(R.string.food_catalog_hint), Modifier.padding(top = 8.dp, bottom = 20.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(value = state.query, onValueChange = onQuery, enabled = signedIn, singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 12.dp).testTag(FoodCatalogTags.SEARCH),
                label = { Text(stringResource(R.string.searchDish)) }, shape = MaterialTheme.shapes.small, colors = myHealthFieldColors(),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { keyboard?.hide(); focus.clearFocus() }),
                trailingIcon = if (state.query.isNotEmpty()) { {
                    val label = stringResource(R.string.catalog_clear_search)
                    IconButton(onClick = { onQuery("") }, enabled = signedIn, modifier = Modifier.testTag(FoodCatalogTags.CLEAR).semantics { contentDescription = label }) { Text("×", style = MaterialTheme.typography.titleLarge) }
                } } else null)
            if (state.loading) LinearProgressIndicator(Modifier.fillMaxWidth().height(4.dp))
        }
    }
    @Composable fun Paging() {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (state.total > FoodCatalogRepository.PAGE_SIZE) MyHealthButton(onClick = onPrevious, enabled = signedIn && !state.loading && state.page > 1, top = 0.dp, minHeight = 48.dp, contentPadding = PaddingValues(0.dp),
                modifier = Modifier.width(48.dp).testTag(FoodCatalogTags.PREVIOUS)) {
                Icon(painterResource(R.drawable.ic_page_previous), stringResource(R.string.page_previous), Modifier.size(24.dp))
            }
            Text(status, Modifier.weight(1f).padding(4.dp).testTag(FoodCatalogTags.STATUS).semantics { liveRegion = LiveRegionMode.Polite }, fontSize = 12.sp,
                textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (state.error != null && signedIn) MyHealthButton(onClick = onRetry, top = 0.dp, minHeight = 48.dp, contentPadding = PaddingValues(0.dp),
                modifier = Modifier.width(80.dp).testTag(FoodCatalogTags.RETRY)) { Text(stringResource(R.string.retry_action), fontSize = 12.sp) }
            if (state.total > FoodCatalogRepository.PAGE_SIZE) MyHealthButton(onClick = onNext, enabled = signedIn && !state.loading && state.error == null && state.hasNext, top = 0.dp, minHeight = 48.dp, contentPadding = PaddingValues(0.dp),
                modifier = Modifier.width(48.dp).testTag(FoodCatalogTags.NEXT)) {
                Icon(painterResource(R.drawable.ic_page_next), stringResource(R.string.page_next), Modifier.size(24.dp))
            }
        }
    }
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding().imePadding()
        .padding(start = padding, end = padding, top = padding, bottom = if (landscape) padding else 0.dp)) {
        // Match the fixed XML header/footer; only compact windows/IME need the header to scroll.
        val compact = LocalConfiguration.current.screenHeightDp < 400
        Column(Modifier.fillMaxSize()) {
            if (!compact) Header()
            LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(top = 12.dp).testTag(FoodCatalogTags.LIST), state = list) {
                if (compact) item("header") { Header() }
                items(state.items, key = { it.id }) { item ->
                    val label = stringResource(R.string.catalog_add_product, item.name)
                    Card(onClick = { onSelect(item.id) }, enabled = signedIn && !state.loading,
                        shape = MaterialTheme.shapes.large, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp).testTag(FoodCatalogTags.food(item.id)).semantics { contentDescription = label },
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f).heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) { Text(item.name) }
                            IconButton(onClick = { onSelect(item.id) }, enabled = signedIn && !state.loading, modifier = Modifier.size(48.dp)) {
                                Icon(painterResource(R.drawable.ic_ui_add), contentDescription = stringResource(R.string.ui_add_food), modifier = Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
                if (compact) item("paging") { Paging() }
            }
            if (!compact) Paging()
            MyHealthButton(onClick = { keyboard?.hide(); focus.clearFocus(); onCreate() }, enabled = signedIn, minHeight = 52.dp,
                modifier = Modifier.fillMaxWidth().testTag(FoodCatalogTags.CREATE)) { Text(stringResource(R.string.addyourDish)) }
        }
    }
}
