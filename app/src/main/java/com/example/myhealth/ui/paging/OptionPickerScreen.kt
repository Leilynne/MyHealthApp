package com.example.myhealth.ui.paging

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myhealth.R
import com.example.myhealth.ui.compose.MyHealthButton

object OptionPickerTags {
    const val LIST="optionList"
    const val NEXT="optionNext"
    const val PREVIOUS="optionPrevious"
    const val RETRY="optionRetry"
    const val STATUS="optionStatus"
    fun row(index:Int)="optionRow_$index"
}

@Composable
fun OptionPickerScreen(state:OptionPickerViewModel.UiState,onPrevious:()->Unit,onNext:()->Unit,onRetry:()->Unit,onSelect:(Int)->Unit) {
    val list=rememberLazyListState()
    var revision by rememberSaveable {mutableLongStateOf(state.revision)}
    LaunchedEffect(state.revision) {if(revision != state.revision) {list.scrollToItem(0);revision=state.revision}}
    val status=when {
        state.loading->stringResource(R.string.page_loading)
        state.failed->stringResource(R.string.request_failed)
        state.total==0->stringResource(R.string.page_empty)
        else->stringResource(R.string.page_position,state.page,((state.total.toLong()+PagedCollection.PAGE_SIZE-1)/PagedCollection.PAGE_SIZE).coerceAtLeast(1).toInt(),state.total)
    }
    // The old screen was a plain ListView: no search, cards or new actions.
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding()
        .padding(horizontal=dimensionResource(R.dimen.screen_padding)).padding(top=dimensionResource(R.dimen.screen_padding))) {
        LazyColumn(Modifier.fillMaxWidth().weight(1f).testTag(OptionPickerTags.LIST),state=list) {
            itemsIndexed(state.rows) {index,option ->
                // android.R.layout.simple_list_item_1: 16 dp horizontal padding, 48 dp minimum.
                Box(Modifier.fillMaxWidth().heightIn(min=48.dp).testTag(OptionPickerTags.row(index))
                    .clickable(enabled=!state.loading && !state.failed) {onSelect(index)}.padding(horizontal=16.dp),contentAlignment=Alignment.CenterStart) {
                    Text(option.name.orEmpty(),style=MaterialTheme.typography.bodyLarge)
                }
                if(index < state.rows.lastIndex) HorizontalDivider(thickness=1.dp,color=MaterialTheme.colorScheme.onSurface.copy(alpha=0.12f))
            }
        }
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            if(state.total>PagedCollection.PAGE_SIZE) MyHealthButton(onPrevious,Modifier.width(48.dp).testTag(OptionPickerTags.PREVIOUS),
                enabled=!state.loading && state.page>1,top=0.dp,minHeight=48.dp,contentPadding=PaddingValues(0.dp)) {
                Icon(painterResource(R.drawable.ic_page_previous),stringResource(R.string.page_previous),Modifier.size(24.dp))
            }
            Text(status,Modifier.weight(1f).padding(4.dp).testTag(OptionPickerTags.STATUS).semantics {liveRegion=LiveRegionMode.Polite},fontSize=12.sp,
                textAlign=TextAlign.Center,color=MaterialTheme.colorScheme.onSurfaceVariant)
            if(state.failed) MyHealthButton(onRetry,Modifier.width(80.dp).testTag(OptionPickerTags.RETRY),enabled=!state.loading,top=0.dp,minHeight=48.dp,contentPadding=PaddingValues(0.dp)) {
                Text(stringResource(R.string.retry_action),fontSize=12.sp)
            }
            if(state.total>PagedCollection.PAGE_SIZE) MyHealthButton(onNext,Modifier.width(48.dp).testTag(OptionPickerTags.NEXT),
                enabled=!state.loading && !state.failed && state.hasNext,top=0.dp,minHeight=48.dp,contentPadding=PaddingValues(0.dp)) {
                Icon(painterResource(R.drawable.ic_page_next),stringResource(R.string.page_next),Modifier.size(24.dp))
            }
        }
    }
}
