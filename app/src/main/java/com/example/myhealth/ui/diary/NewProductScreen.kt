package com.example.myhealth.ui.diary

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
import androidx.compose.ui.focus.FocusDirection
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
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.myhealth.R
import com.example.myhealth.validation.NumericText

object NewProductTags {
    const val SAVE = "productSave"
    const val RETRY = "productRetry"
    const val STATUS = "productStatus"
    const val PROGRESS = "productProgress"
    const val BRAND = "productBrand"
    const val CATEGORY = "productCategory"
    fun field(field: NewProductViewModel.Field) = "product_${field.name}"
}

@Composable
fun NewProductScreen(state: NewProductViewModel.UiState, onEdit: (NewProductViewModel.Field, String) -> Unit,
    onBrand: () -> Unit, onCategory: () -> Unit, onRetry: () -> Unit, onSave: () -> Unit) {
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val loading = state.loading.isNotEmpty()
    val saving = state.submission == NewProductViewModel.Submission.SAVING
    val status = when {
        loading -> R.string.food_options_loading
        !state.ready -> R.string.food_options_failed
        saving -> R.string.product_saving
        state.submission == NewProductViewModel.Submission.FAILED -> R.string.request_failed
        state.submission == NewProductViewModel.Submission.UNCERTAIN -> R.string.product_save_uncertain
        else -> null
    }
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.fillMaxSize().padding(dimensionResource(R.dimen.screen_padding))) {
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = 12.dp)) {
                Text(stringResource(R.string.food_form_hint), Modifier.padding(bottom = 16.dp), style = MaterialTheme.typography.bodyMedium)
                for (field in NewProductViewModel.Field.entries) {
                    if (field == NewProductViewModel.Field.CALORIES) {
                        Text(stringResource(R.string.food_brand_label), style = MaterialTheme.typography.bodyMedium)
                        MyHealthButton(outlined = true, onClick = { keyboard?.hide(); onBrand() }, enabled = !loading && state.editable && state.brand != null,
                            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp).testTag(NewProductTags.BRAND)) {
                            Text(state.brand?.name ?: stringResource(R.string.choose_option))
                        }
                        Text(stringResource(R.string.food_category_label), style = MaterialTheme.typography.bodyMedium)
                        MyHealthButton(outlined = true, onClick = { keyboard?.hide(); onCategory() }, enabled = !loading && state.editable && state.category != null,
                            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp).testTag(NewProductTags.CATEGORY)) {
                            Text(state.category?.name ?: stringResource(R.string.choose_option))
                        }
                    }
                    val name = field == NewProductViewModel.Field.NAME
                    val decimal = !name && field != NewProductViewModel.Field.CALORIES
                    val label = when (field) {
                        NewProductViewModel.Field.NAME -> R.string.food_name_label
                        NewProductViewModel.Field.CALORIES -> R.string.food_calories_label
                        NewProductViewModel.Field.PROTEINS -> R.string.food_protein_label
                        NewProductViewModel.Field.FATS -> R.string.food_fat_label
                        NewProductViewModel.Field.CARBS -> R.string.food_carbs_label
                    }
                    val error = state.errors[field]?.let { if (it == "required") stringResource(R.string.required_field) else it }
                    val last = field == NewProductViewModel.Field.CARBS
                    OutlinedTextField(value = state.fields[field].orEmpty(), onValueChange = {
                        if (if (name) it.length <= 255 else NumericText.accepts(it, decimal)) onEdit(field, it)
                    }, enabled = state.editable, singleLine = true, isError = error != null,
                        supportingText = if (error != null) { { Text(error) } } else null, label = { Text(stringResource(label)) },
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 12.dp).testTag(NewProductTags.field(field)),
                        shape = MaterialTheme.shapes.small, colors = myHealthFieldColors(),
                        keyboardOptions = KeyboardOptions(capitalization = if (name) KeyboardCapitalization.Sentences else KeyboardCapitalization.None,
                            keyboardType = if (name) KeyboardType.Text else if (decimal) KeyboardType.Decimal else KeyboardType.Number,
                            imeAction = if (last) ImeAction.Done else ImeAction.Next),
                        keyboardActions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Next) },
                            onDone = { keyboard?.hide(); focus.clearFocus() }))
                }
            }
            if (loading || saving) LinearProgressIndicator(Modifier.fillMaxWidth().testTag(NewProductTags.PROGRESS))
            if (status != null) Text(stringResource(status), Modifier.padding(vertical = 8.dp).testTag(NewProductTags.STATUS).semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (!loading && !state.ready) MyHealthButton(onClick = onRetry, enabled = state.editable, outlined = true,
                modifier = Modifier.fillMaxWidth().testTag(NewProductTags.RETRY)) { Text(stringResource(R.string.retry_action)) }
            MyHealthButton(onClick = { keyboard?.hide(); focus.clearFocus(); onSave() }, enabled = state.canSave, minHeight = 52.dp,
                modifier = Modifier.fillMaxWidth().testTag(NewProductTags.SAVE)) { Text(stringResource(R.string.food_save_action)) }

        }
    }
}
