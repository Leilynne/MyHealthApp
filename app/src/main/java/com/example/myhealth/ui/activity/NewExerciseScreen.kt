package com.example.myhealth.ui.activity

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.dp
import com.example.myhealth.R
import com.example.myhealth.ui.compose.*
import com.example.myhealth.validation.NumericText

object NewExerciseTags {
    const val CONTENT = "newExerciseContent"
    const val SAVE = "newExerciseSave"
    const val STATUS = "newExerciseStatus"
    fun field(field: NewExerciseViewModel.Field) = "newExercise_${field.name}"
}

@Composable
fun NewExerciseScreen(state: NewExerciseViewModel.UiState, onEdit: (NewExerciseViewModel.Field, String) -> Unit, onSave: () -> Unit) {
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val saving = state.submission == NewExerciseViewModel.Submission.SAVING
    val status = when {
        !state.sessionValid -> R.string.product_session_changed
        saving -> R.string.exercise_saving
        state.submission == NewExerciseViewModel.Submission.FAILED -> R.string.request_failed
        state.submission == NewExerciseViewModel.Submission.UNCERTAIN -> R.string.product_save_uncertain
        state.submission == NewExerciseViewModel.Submission.SUCCEEDED -> R.string.exercise_saved
        else -> null
    }
    val padding = dimensionResource(R.dimen.screen_padding)
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding().imePadding()
        .verticalScroll(rememberScrollState()).testTag(NewExerciseTags.CONTENT)
        .padding(start = padding, end = padding, top = padding, bottom = 32.dp)) {
        Text(stringResource(R.string.ui_exercise_form_hint), Modifier.padding(bottom = 16.dp),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        NewExerciseViewModel.Field.entries.forEach { field ->
            val number = field == NewExerciseViewModel.Field.KCAL
            val multiline = field == NewExerciseViewModel.Field.DESCRIPTION
            val label = when (field) {
                NewExerciseViewModel.Field.NAME -> R.string.ui_exercise_name
                NewExerciseViewModel.Field.DESCRIPTION -> R.string.ui_description
                NewExerciseViewModel.Field.KCAL -> R.string.ui_exercise_energy
            }
            val error = if (field in state.errors) stringResource(if (number) R.string.exercise_invalid_kcal else R.string.required_field) else null
            OutlinedTextField(state.fields[field].orEmpty(), onValueChange = {
                if (if (number) NumericText.accepts(it, false) else it.length <= 255) onEdit(field, it)
            }, enabled = state.editable, singleLine = !multiline, minLines = if (multiline) 3 else 1,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 12.dp).testTag(NewExerciseTags.field(field)),
                label = { Text(stringResource(label)) }, isError = error != null,
                supportingText = if (error != null) { { Text(error) } } else null,
                shape = MaterialTheme.shapes.small, colors = myHealthFieldColors(),
                keyboardOptions = KeyboardOptions(capitalization = if (field == NewExerciseViewModel.Field.NAME) KeyboardCapitalization.Sentences else KeyboardCapitalization.None,
                    keyboardType = if (number) KeyboardType.Number else KeyboardType.Text, imeAction = ImeAction.Next),
                keyboardActions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Next) }))
        }
        if (saving) CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally).size(48.dp))
        if (status != null) Text(stringResource(status), Modifier.padding(bottom = 16.dp).testTag(NewExerciseTags.STATUS)
            .semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        MyHealthButton(onClick = { keyboard?.hide(); focus.clearFocus(); onSave() }, enabled = state.editable,
            modifier = Modifier.fillMaxWidth().testTag(NewExerciseTags.SAVE)) {
            Text(stringResource(if (state.submission == NewExerciseViewModel.Submission.UNCERTAIN) R.string.exercise_save_again else R.string.save))
        }
    }
}
