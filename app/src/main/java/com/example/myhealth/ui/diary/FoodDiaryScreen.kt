package com.example.myhealth.ui.diary

import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.unit.sp
import com.example.myhealth.ui.compose.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.myhealth.R
import com.github.mikephil.charting.charts.PieChart

object FoodDiaryTags {
    const val LIST = "diaryList"
    const val DATE = "diaryDate"
    const val PREVIOUS = "diaryPrevious"
    const val NEXT = "diaryNext"
    const val TODAY = "diaryToday"
    const val RETRY = "diaryRetry"
    const val PERIOD = "diaryPeriod"
    const val RANGE = "diaryRange"
    const val CALORIES = "diaryCalories"
    const val NUTRIENTS_RETRY = "diaryNutrientsRetry"
    const val CHART = "diaryChart"
    fun add(type: String) = "diaryAdd_$type"
    fun entry(id: Int) = "diaryEntry_$id"
    fun delete(id: Int) = "diaryDelete_$id"
    fun summary(type: String) = "diarySummary_$type"
    fun preset(index: Int) = "diaryPreset_$index"
}

/** Same grouping and controls as fragment_diary.xml; model and navigation are unchanged. */
@Composable
fun FoodDiaryScreen(state: DiaryViewModel.UiState, onPrevious: () -> Unit, onNext: () -> Unit, onToday: () -> Unit,
    onDate: () -> Unit, onPreset: (Int) -> Unit, onRange: () -> Unit, onRetry: () -> Unit,
    onNutrientsRetry: () -> Unit, onAdd: (String) -> Unit, onDelete: (FoodDiarySource.Entry) -> Unit) {
    val signedIn = state.sessionId != null
    key(state.sessionId) {
        val scroll = rememberLazyListState()
        var expanded by remember { mutableStateOf(false) }
        val presets = listOf(R.string.diary_day, R.string.diary_week, R.string.diary_month, R.string.diary_custom_period)
        val padding = dimensionResource(R.dimen.screen_padding)
        LazyColumn(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding().testTag(FoodDiaryTags.LIST), state = scroll,
            contentPadding = PaddingValues(start = padding, end = padding, top = padding, bottom = 32.dp)) {
            item("hint") { Text(stringResource(R.string.ui_diary_hint), Modifier.padding(bottom = 16.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            item("date") {
                MyHealthCard(Modifier.padding(bottom = 12.dp)) {
                    Column(Modifier.padding(12.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            val previous = stringResource(R.string.diary_previous_day)
                            val next = stringResource(R.string.diary_next_day)
                            TextButton(onClick = onPrevious, enabled = signedIn, contentPadding = PaddingValues(0.dp),
                                modifier = Modifier.width(48.dp).height(56.dp).testTag(FoodDiaryTags.PREVIOUS).semantics { contentDescription = previous }) { Text(stringResource(R.string.diary_previous_symbol), fontSize = 28.sp) }
                            MyHealthButton(onClick = onDate, enabled = signedIn, outlined = true, top = 0.dp,
                                modifier = Modifier.weight(1f).padding(horizontal = 4.dp).testTag(FoodDiaryTags.DATE)) { Text(DiaryDates.display(state.date)) }
                            TextButton(onClick = onNext, enabled = signedIn, contentPadding = PaddingValues(0.dp),
                                modifier = Modifier.width(48.dp).height(56.dp).testTag(FoodDiaryTags.NEXT).semantics { contentDescription = next }) { Text(stringResource(R.string.diary_next_symbol), fontSize = 28.sp) }
                        }
                        TextButton(onClick = onToday, enabled = signedIn && state.date != state.today,
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag(FoodDiaryTags.TODAY)) { Text(stringResource(R.string.diary_today)) }
                    }
                }
            }
            if (state.error != null) item("retry") {
                MyHealthButton(onClick = onRetry, enabled = signedIn, outlined = true, modifier = Modifier.fillMaxWidth().testTag(FoodDiaryTags.RETRY)) { Text(stringResource(R.string.retry_action)) }
            }
            for ((type, title, photo) in listOf(Triple("breakfast", R.string.morning, R.drawable.morning), Triple("lunch", R.string.lunch, R.drawable.lunch), Triple("dinner", R.string.dinner, R.drawable.dinner1))) {
                item("meal_$type") {
                    MyHealthCard(Modifier.padding(bottom = 12.dp).testTag("diaryMeal_$type")) {
                        Column(Modifier.padding(16.dp)) {
                            val rows = state.entries.filter { it.type == type }
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                                Column(Modifier.weight(1f)) {
                                    Text(stringResource(title), Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.titleLarge)
                                    if (rows.isEmpty()) Text(stringResource(when { state.loading -> R.string.diary_loading; state.error != null -> R.string.request_failed; else -> R.string.page_empty_meal }), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                                }
                                Image(painterResource(photo), contentDescription = null, contentScale = ContentScale.Crop,
                                    modifier = Modifier.padding(start = 12.dp).size(80.dp).clip(RoundedCornerShape(16.dp)).testTag("diaryPhoto_$type"))
                            }
                            Column(Modifier.padding(top = 8.dp)) {
                                rows.forEach { entry ->
                                    key(entry.id) {
                                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Text(stringResource(R.string.diary_food_entry, entry.name, entry.amount), Modifier.weight(1f).padding(end = 8.dp).testTag(FoodDiaryTags.entry(entry.id)))
                                            val label = stringResource(R.string.diary_delete_entry, entry.name)
                                            IconButton(onClick = { onDelete(entry) }, enabled = signedIn && entry.id !in state.deleting,
                                                modifier = Modifier.size(48.dp).testTag(FoodDiaryTags.delete(entry.id)).semantics { contentDescription = label }) {
                                                Icon(painterResource(R.drawable.ic_ui_delete), contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(24.dp))
                                            }
                                        }
                                    }
                                }
                            }
                            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.weight(1f).padding(end = 8.dp)) {
                                    if (state.error == null && (state.loading || rows.isNotEmpty())) {
                                        val totals = state.meals[type]
                                        val nutrition = totals?.nutrition
                                        Text(when {
                                            nutrition != null -> stringResource(R.string.nutrition_meal_summary, NutritionTotals.calories(nutrition.calories), NutritionTotals.number(nutrition.proteins), NutritionTotals.number(nutrition.fats), NutritionTotals.number(nutrition.carbs))
                                            totals?.failed == true -> stringResource(R.string.nutrition_meal_unavailable)
                                            else -> stringResource(R.string.nutrition_meal_loading)
                                        }, Modifier.testTag(FoodDiaryTags.summary(type)).semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                val label = stringResource(when(type) { "breakfast" -> R.string.ui_add_morning; "lunch" -> R.string.ui_add_lunch; else -> R.string.ui_add_dinner })
                                IconButton(onClick = { onAdd(type) }, enabled = signedIn, modifier = Modifier.size(48.dp).testTag(FoodDiaryTags.add(type)).semantics { contentDescription = label }) {
                                    Icon(painterResource(R.drawable.ic_ui_add), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
                                }
                            }
                        }
                    }
                }
            }
            item("nutrition") {
                MyHealthCard(Modifier.padding(bottom = 12.dp).testTag("diaryNutritionCard")) {
                    Column(Modifier.padding(16.dp)) {
                        Text(stringResource(R.string.diary_nutrition_title), Modifier.padding(bottom = 12.dp), style = MaterialTheme.typography.titleLarge)
                        Box {
                            Row(Modifier.fillMaxWidth().padding(bottom = 12.dp).heightIn(min = 56.dp).clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surface).border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
                                .clickable(enabled = signedIn, role = Role.Button) { expanded = true }.testTag(FoodDiaryTags.PERIOD).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(stringResource(presets[state.preset]))
                            }
                            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                                presets.forEachIndexed { index, label -> DropdownMenuItem(text = { Text(stringResource(label)) }, onClick = { expanded = false; if (index == 3) onRange() else onPreset(index) }, modifier = Modifier.testTag(FoodDiaryTags.preset(index))) }
                            }
                        }
                        MyHealthButton(onClick = onRange, enabled = signedIn, outlined = true, top = 0.dp, modifier = Modifier.fillMaxWidth().testTag(FoodDiaryTags.RANGE)) {
                            Text(stringResource(R.string.diary_period_dates, DiaryDates.display(state.from), DiaryDates.display(state.to)), fontSize = 14.sp)
                        }
                        Text(state.nutrients?.calories?.let { stringResource(R.string.diary_period_calories, it) } ?: stringResource(when {
                            state.nutrients != null -> R.string.diary_calories_unavailable
                            state.nutrientsLoading -> R.string.diary_nutrients_loading
                            state.nutrientsError != null -> R.string.request_failed
                            else -> R.string.diary_no_nutrients
                        }), Modifier.padding(top = 12.dp, bottom = 8.dp).testTag(FoodDiaryTags.CALORIES).semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.titleLarge)
                        state.nutrients?.let { Text(stringResource(R.string.diary_nutrients_values, NutritionTotals.number(it.proteins), NutritionTotals.number(it.fats), NutritionTotals.number(it.carbs))) }
                        if (state.nutrientsError != null) MyHealthButton(onClick = onNutrientsRetry, enabled = signedIn, outlined = true, modifier = Modifier.fillMaxWidth().testTag(FoodDiaryTags.NUTRIENTS_RETRY)) { Text(stringResource(R.string.retry_action)) }
                        AndroidView(factory = { PieChart(it) }, update = { renderDiaryNutrients(it, state.nutrients) }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp).height(260.dp).testTag(FoodDiaryTags.CHART))
                    }
                }
            }
        }
    }
}
