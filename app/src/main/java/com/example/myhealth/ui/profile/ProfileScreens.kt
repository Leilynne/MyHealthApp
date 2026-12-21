package com.example.myhealth.ui.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myhealth.R
import com.example.myhealth.ui.compose.*
import com.example.myhealth.validation.NumericText
import java.text.NumberFormat

object ProfileTags {
    const val NAME = "profileName"
    const val EMAIL = "profileEmail"
    const val DATE = "profileDate"
    const val HEIGHT = "profileHeight"
    const val WEIGHT = "profileWeight"
    const val EDIT = "profileEdit"
    const val HEALTH = "profileHealth"
    const val THEME = "profileTheme"
    const val LOGOUT = "profileLogout"
    const val RETRY = "profileRetry"
    const val STATUS = "profileStatus"
    const val SAVE = "profileSave"
    const val EDIT_RETRY = "profileEditRetry"
    const val EDIT_STATUS = "profileEditStatus"
    const val PASSWORD_TOGGLE = "profilePasswordToggle"
    fun field(field: EditProfileViewModel.Field) = "profileEdit_${field.name}"
}

@Composable
private fun ProfileFrame(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding().imePadding()
        .verticalScroll(rememberScrollState()).padding(horizontal = dimensionResource(R.dimen.screen_padding))
        .padding(top = dimensionResource(R.dimen.screen_padding), bottom = 32.dp), content = content)
}

@Composable
private fun Supporting(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.fillMaxWidth().padding(bottom = 16.dp), style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun ProfileButton(label: String, tag: String, enabled: Boolean = true, outlined: Boolean = true,
    danger: Boolean = false, onClick: () -> Unit) {
    MyHealthButton(onClick, Modifier.fillMaxWidth().testTag(tag), enabled = enabled, outlined = outlined,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
        Text(label, textAlign = TextAlign.Center, color = if (danger && enabled) colorResource(R.color.app_error) else androidx.compose.ui.graphics.Color.Unspecified)
    }
}

@Composable
fun ProfileScreen(state: ProfileViewModel.UiState, themeName: String, onEdit: () -> Unit,
    onHealth: () -> Unit, onTheme: () -> Unit, onLogout: () -> Unit, onRetry: () -> Unit) {
    val context = LocalContext.current
    val numbers = NumberFormat.getNumberInstance(LocalConfiguration.current.locales[0]).apply { maximumFractionDigits = 2 }
    val profile = state.profile
    ProfileFrame {
        Supporting(stringResource(R.string.profile_readonly_hint))
        if (state.loading) LinearProgressIndicator(Modifier.fillMaxWidth().height(4.dp))
        if (state.error != null || state.sessionId == null) Supporting(
            stringResource(if (state.sessionId == null) R.string.product_session_changed else R.string.request_failed),
            Modifier.testTag(ProfileTags.STATUS).semantics { liveRegion = LiveRegionMode.Polite })
        if (state.error != null && state.sessionId != null) ProfileButton(stringResource(R.string.retry_action), ProfileTags.RETRY,
            enabled = !state.loading, onClick = onRetry)
        MyHealthCard(Modifier.padding(top = 12.dp, bottom = 12.dp)) {
            Column(Modifier.padding(20.dp)) {
                val values = listOf(
                    Triple(R.string.name, profile?.name, ProfileTags.NAME),
                    Triple(R.string.email, profile?.email, ProfileTags.EMAIL),
                    Triple(R.string.dateOfBirth, profile?.birthDate?.let { BirthDates.display(context, it) }, ProfileTags.DATE),
                    Triple(R.string.ui_height_label, profile?.let { stringResource(R.string.profile_height_value, numbers.format(it.height)) }, ProfileTags.HEIGHT),
                    Triple(R.string.ui_target_weight_label, profile?.let { stringResource(R.string.profile_weight_value, numbers.format(it.targetWeight)) }, ProfileTags.WEIGHT))
                values.forEach { (label, value, tag) ->
                    Text(stringResource(label), Modifier.fillMaxWidth().padding(bottom = 4.dp), style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(value?.takeUnless { it.isEmpty() } ?: "—", Modifier.fillMaxWidth().padding(bottom = 20.dp).testTag(tag),
                        style = MaterialTheme.typography.bodyLarge.copy(fontSize = 18.sp, letterSpacing = 0.5625.sp))
                }
            }
        }
        ProfileButton(stringResource(R.string.editProfile), ProfileTags.EDIT, enabled = state.canEdit, outlined = false, onClick = onEdit)
        Text(stringResource(R.string.profile_appearance), Modifier.padding(top = 16.dp, bottom = 12.dp), style = MaterialTheme.typography.titleMedium)
        ProfileButton(stringResource(R.string.hc_title), ProfileTags.HEALTH, onClick = onHealth)
        ProfileButton(stringResource(R.string.profile_theme_current, themeName), ProfileTags.THEME, onClick = onTheme)
        Text(stringResource(R.string.ui_account), Modifier.padding(top = 16.dp, bottom = 12.dp), style = MaterialTheme.typography.titleMedium)
        ProfileButton(stringResource(R.string.exit), ProfileTags.LOGOUT, enabled = state.sessionId != null, danger = true, onClick = onLogout)
    }
}

@Composable
fun EditProfileScreen(state: EditProfileViewModel.UiState, onEdit: (EditProfileViewModel.Field, String) -> Unit,
    onDate: () -> Unit, onRetry: () -> Unit, onSave: () -> Unit) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    // Visibility is ephemeral; neither the password nor its field uses saveable UI state.
    var showPassword by remember { mutableStateOf(false) }
    ProfileFrame {
        Supporting(stringResource(R.string.ui_edit_hint))
        if (state.loading) LinearProgressIndicator(Modifier.fillMaxWidth().height(4.dp))
        val status = when {
            state.loadError != null -> R.string.request_failed
            state.submission == EditProfileViewModel.Submission.FAILED -> R.string.profile_edit_save_failed
            state.submission == EditProfileViewModel.Submission.UNCERTAIN -> R.string.profile_edit_save_uncertain
            else -> null
        }
        if (status != null) Supporting(stringResource(status), Modifier.testTag(ProfileTags.EDIT_STATUS).semantics { liveRegion = LiveRegionMode.Polite })
        if (state.loadError != null) ProfileButton(stringResource(R.string.retry_action), ProfileTags.EDIT_RETRY, onClick = onRetry)
        for (field in listOf(EditProfileViewModel.Field.NAME, EditProfileViewModel.Field.DATE, EditProfileViewModel.Field.HEIGHT,
            EditProfileViewModel.Field.WEIGHT, EditProfileViewModel.Field.PASSWORD)) {
            val password = field == EditProfileViewModel.Field.PASSWORD
            val date = field == EditProfileViewModel.Field.DATE
            val name = field == EditProfileViewModel.Field.NAME
            val decimal = field == EditProfileViewModel.Field.WEIGHT
            val label = when (field) {
                EditProfileViewModel.Field.NAME -> R.string.name
                EditProfileViewModel.Field.DATE -> R.string.dateOfBirth
                EditProfileViewModel.Field.HEIGHT -> R.string.ui_height_label
                EditProfileViewModel.Field.WEIGHT -> R.string.ui_target_weight_label
                EditProfileViewModel.Field.PASSWORD -> R.string.ui_new_password
            }
            val value = when (field) {
                EditProfileViewModel.Field.NAME -> state.name
                EditProfileViewModel.Field.DATE -> BirthDates.display(context, state.date)
                EditProfileViewModel.Field.HEIGHT -> state.height
                EditProfileViewModel.Field.WEIGHT -> state.weight
                EditProfileViewModel.Field.PASSWORD -> state.password
            }
            val error = state.errors[field]?.let { when (it) {
                "name" -> stringResource(R.string.profile_name_invalid)
                "date_required" -> stringResource(R.string.profile_birthdate_required)
                "date_future" -> stringResource(R.string.profile_birthdate_invalid)
                "password" -> stringResource(R.string.profile_password_short)
                else -> it
            } }
            val dateDescription = stringResource(R.string.dateOfBirth) + ": " + value
            Box {
                OutlinedTextField(value, onValueChange = {
                    if (!date && (name || password || NumericText.accepts(it, decimal))) onEdit(field, if (name) it.take(255) else it)
                }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 12.dp).testTag(ProfileTags.field(field)).focusProperties { canFocus = !date },
                    enabled = state.editable, readOnly = date, singleLine = true, label = { Text(stringResource(label)) },
                    isError = error != null, supportingText = if (error != null || password) { { Text(error ?: stringResource(R.string.ui_password_hint)) } } else null,
                    shape = MaterialTheme.shapes.small, colors = myHealthFieldColors().copy(
                        unfocusedIndicatorColor = colorResource(com.google.android.material.R.color.mtrl_outlined_stroke_color)),
                    visualTransformation = if (password && !showPassword) PasswordVisualTransformation() else VisualTransformation.None,
                    trailingIcon = if (password) { {
                        IconButton(onClick = { showPassword = !showPassword }, enabled = state.editable, modifier = Modifier.testTag(ProfileTags.PASSWORD_TOGGLE)) {
                            Icon(painterResource(if (showPassword) com.google.android.material.R.drawable.design_ic_visibility_off else com.google.android.material.R.drawable.design_ic_visibility), stringResource(com.google.android.material.R.string.password_toggle_content_description))
                        }
                    } } else null,
                    keyboardOptions = KeyboardOptions(capitalization = if (name) KeyboardCapitalization.Words else KeyboardCapitalization.None,
                        keyboardType = if (password) KeyboardType.Password else if (name || date) KeyboardType.Text else if (decimal) KeyboardType.Decimal else KeyboardType.Number,
                        imeAction = ImeAction.Next), keyboardActions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Next) }))
                if (date) Box(Modifier.matchParentSize().padding(top = 4.dp, bottom = 12.dp)
                    .testTag("profileDatePicker").focusProperties { canFocus = false }.semantics { contentDescription = dateDescription; role = Role.Button }.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, enabled = state.editable) { keyboard?.hide(); onDate() })
            }
        }
        ProfileButton(stringResource(if (state.submission == EditProfileViewModel.Submission.SAVING) R.string.profile_edit_saving else R.string.save),
            ProfileTags.SAVE, enabled = state.editable, outlined = false) { keyboard?.hide(); focus.clearFocus(); onSave() }
    }
}
