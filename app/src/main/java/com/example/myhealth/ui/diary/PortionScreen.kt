package com.example.myhealth.ui.diary

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import com.example.myhealth.ui.compose.*
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.myhealth.R
import com.example.myhealth.validation.NumericText

object PortionTags {
    const val CONTENT = "portionContent"
    const val INPUT = "portionInput"
    const val DATE = "portionDate"
    const val SAVE = "portionSave"
    const val RETRY = "portionRetry"
    const val STATUS = "portionStatus"
    const val TOTALS = "portionTotals"
}

/** UI only; the existing PortionViewModel owns the draft, totals and request lifecycle. */
@Composable
fun PortionScreen(state: PortionViewModel.UiState, onInput: (String) -> Unit, onRetry: () -> Unit, onSave: () -> Unit) {
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val sending = state.submission == PortionViewModel.Submission.SAVING
    val status = when {
        state.loading -> R.string.portion_loading
        state.loadError != null -> R.string.request_failed
        sending -> R.string.portion_saving
        state.submission == PortionViewModel.Submission.FAILED -> R.string.request_failed
        state.submission == PortionViewModel.Submission.UNCERTAIN -> R.string.portion_save_uncertain
        else -> null
    }
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding().imePadding(),
        contentAlignment = Alignment.TopCenter) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).testTag(PortionTags.CONTENT)
            .padding(start = dimensionResource(R.dimen.screen_padding), end = dimensionResource(R.dimen.screen_padding),
                top = dimensionResource(R.dimen.screen_padding), bottom = 32.dp)) {
            Text(state.food?.name ?: stringResource(R.string.naming), modifier = Modifier.padding(top = 16.dp, bottom = 12.dp), style = MaterialTheme.typography.titleLarge)
            state.meal?.let {
                Text(stringResource(R.string.diary_entry_date, DiaryDates.display(it.date)),
                    modifier = Modifier.testTag(PortionTags.DATE).padding(bottom = 16.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(stringResource(R.string.ui_nutrition), Modifier.padding(bottom = 16.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            PortionCard {
                NutrientRow(stringResource(R.string.calory), state.food?.let { stringResource(R.string.nutrition_kcal, NutritionTotals.calories(it.calories.toDouble())) })
                NutrientRow(stringResource(R.string.nutrients), state.food?.let { stringResource(R.string.nutrition_grams, NutritionTotals.number(it.proteins)) })
                NutrientRow(stringResource(R.string.fats), state.food?.let { stringResource(R.string.nutrition_grams, NutritionTotals.number(it.fats)) })
                NutrientRow(stringResource(R.string.uglevod), state.food?.let { stringResource(R.string.nutrition_grams, NutritionTotals.number(it.carbs)) })
            }
            OutlinedTextField(value = state.input, onValueChange = { if (NumericText.accepts(it, decimal = false)) onInput(it) },
                enabled = state.editable, singleLine = true, label = { Text(stringResource(R.string.ui_portion)) },
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp).testTag(PortionTags.INPUT),
                shape = MaterialTheme.shapes.small, colors = myHealthFieldColors(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { keyboard?.hide(); focus.clearFocus() }))
            if (state.loading || sending) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (status != null) Text(stringResource(status),
                modifier = Modifier.testTag(PortionTags.STATUS).semantics { liveRegion = LiveRegionMode.Polite },
                color = if (state.loadError != null || state.submission == PortionViewModel.Submission.FAILED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            if (state.loadError != null && !state.loading) OutlinedButton(onClick = onRetry, enabled = state.editable,
                shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth().testTag(PortionTags.RETRY)) {
                Text(stringResource(R.string.retry_action))
            }
            MyHealthButton(onClick = { keyboard?.hide(); focus.clearFocus(); onSave() }, enabled = state.canSave,
                modifier = Modifier.fillMaxWidth().testTag(PortionTags.SAVE)) { Text(stringResource(R.string.ui_save_portion)) }
            Spacer(Modifier.height(12.dp))
            PortionCard {
                Text(state.grams?.let { stringResource(R.string.nutrition_portion_weight, it) }
                    ?: stringResource(R.string.nutrition_your_portion), modifier = Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.titleMedium)
                Text(state.nutrition?.let {
                    stringResource(R.string.nutrition_portion_summary, NutritionTotals.calories(it.calories),
                        NutritionTotals.number(it.proteins), NutritionTotals.number(it.fats), NutritionTotals.number(it.carbs))
                } ?: stringResource(R.string.nutrition_enter_weight),
                    modifier = Modifier.testTag(PortionTags.TOTALS).semantics { liveRegion = LiveRegionMode.Polite })
            }

        }
    }
}

@Composable
private fun PortionCard(content: @Composable ColumnScope.() -> Unit) {
    MyHealthCard(Modifier.padding(bottom = 12.dp)) { Column(Modifier.padding(16.dp), content = content) }
}

@Composable
private fun NutrientRow(label: String, value: String?) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, Modifier.weight(1f))
        Text(value ?: "—")
    }
}
