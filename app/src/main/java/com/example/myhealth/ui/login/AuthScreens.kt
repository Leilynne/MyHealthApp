package com.example.myhealth.ui.login

import androidx.compose.foundation.Image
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.myhealth.R
import com.example.myhealth.ui.compose.*
import com.example.myhealth.ui.profile.BirthDates
import com.example.myhealth.ui.registration.RegistrationViewModel
import com.example.myhealth.ui.registration.RegistrationViewModel.Field
import com.example.myhealth.validation.NumericText

object AuthTags {
    const val LOGIN_EMAIL = "loginEmail"
    const val LOGIN_PASSWORD = "loginPassword"
    const val LOGIN = "loginSubmit"
    const val REGISTER = "loginRegister"
    const val LOGIN_STATUS = "loginStatus"
    const val REGISTRATION = "registrationSubmit"
    const val RECOVER_LOGIN = "registrationLogin"
    const val REGISTRATION_STATUS = "registrationStatus"
    const val DATE = "registrationDatePicker"
    const val LOGO = "loginLogo"
    const val LOGIN_CONTENT = "loginContent"
    const val REGISTRATION_CONTENT = "registrationContent"
    fun field(field: Field) = "registration_${field.name}"
    fun toggle(field: String) = "${field}Visibility"
}

@Composable
private fun AuthFrame(tag: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding().imePadding()
        .verticalScroll(rememberScrollState()).testTag(tag).padding(horizontal = dimensionResource(R.dimen.screen_padding))
        .padding(top = dimensionResource(R.dimen.screen_padding), bottom = 32.dp), content = content)
}

@Composable
private fun AuthSupporting(text: String, tag: String? = null) {
    Text(text, (if(tag == null) Modifier else Modifier.testTag(tag).semantics { liveRegion = LiveRegionMode.Polite })
        .fillMaxWidth().padding(bottom = 16.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun AuthButton(label: String, tag: String, enabled: Boolean, outlined: Boolean = false, onClick: () -> Unit) {
    MyHealthButton(onClick, Modifier.fillMaxWidth().testTag(tag), enabled = enabled, outlined = outlined,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) { Text(label, textAlign = TextAlign.Center) }
}

/** String values come only from the model; passwords never acquire saveable field state. */
@Composable
private fun AuthField(value: String, onChange: (String) -> Unit, label: Int, tag: String, enabled: Boolean,
    error: String? = null, type: KeyboardType = KeyboardType.Text, maxLength: Int? = null,
    onDate: (() -> Unit)? = null) {
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val password = type == KeyboardType.Password
    val date = onDate != null
    var visible by remember { mutableStateOf(false) }
    val dateDescription = if(date) stringResource(label) + ": " + value else ""
    Box {
        OutlinedTextField(value, onValueChange = { input ->
            if (!date && (type != KeyboardType.Number && type != KeyboardType.Decimal || NumericText.accepts(input, type == KeyboardType.Decimal)))
                onChange(if(maxLength == null) input else input.take(maxLength))
        }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 12.dp).testTag(tag).focusProperties { canFocus = !date },
            enabled = enabled, readOnly = date, singleLine = true, label = { Text(stringResource(label)) }, isError = error != null,
            supportingText = if(error == null) null else {{ Text(error) }}, shape = MaterialTheme.shapes.small,
            colors = myHealthFieldColors().copy(unfocusedIndicatorColor = colorResource(com.google.android.material.R.color.mtrl_outlined_stroke_color)),
            visualTransformation = if(password && !visible) PasswordVisualTransformation() else VisualTransformation.None,
            trailingIcon = if(!password) null else {{
                IconButton(onClick = {visible = !visible}, enabled = enabled, modifier = Modifier.testTag(AuthTags.toggle(tag))) {
                    Icon(painterResource(if(visible) com.google.android.material.R.drawable.design_ic_visibility_off else com.google.android.material.R.drawable.design_ic_visibility),
                        stringResource(com.google.android.material.R.string.password_toggle_content_description))
                }
            }}, keyboardOptions = KeyboardOptions(capitalization = if(label == R.string.name) KeyboardCapitalization.Words else KeyboardCapitalization.None,
                keyboardType = type, imeAction = ImeAction.Next), keyboardActions = KeyboardActions(onNext = {focus.moveFocus(FocusDirection.Next)}))
        if(date) Box(Modifier.matchParentSize().padding(top = 4.dp, bottom = 12.dp).testTag(AuthTags.DATE).focusProperties {canFocus = false}
            .semantics {contentDescription = dateDescription; role = Role.Button}
            .clickable(remember {MutableInteractionSource()}, indication = null, enabled = enabled) {keyboard?.hide(); onDate?.invoke()})
    }
}

@Composable
fun LoginScreen(state: LoginViewModel.UiState, onEmail: (String) -> Unit, onPassword: (String) -> Unit,
    onLogin: () -> Unit, onRegister: () -> Unit) {
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    AuthFrame(AuthTags.LOGIN_CONTENT) {
        Image(painterResource(R.drawable.app_logo), contentDescription = null,
            modifier = Modifier.align(Alignment.CenterHorizontally).size(160.dp).testTag(AuthTags.LOGO))
        Spacer(Modifier.height(24.dp))
        AuthSupporting(stringResource(R.string.ui_login_hint))
        AuthField(state.email, onEmail, R.string.email, AuthTags.LOGIN_EMAIL, state.editable,
            if(state.emailError) stringResource(R.string.login_email_invalid) else null, KeyboardType.Email)
        AuthField(state.password, onPassword, R.string.pass, AuthTags.LOGIN_PASSWORD, state.editable,
            if(state.passwordError) stringResource(R.string.login_password_required) else null, KeyboardType.Password)
        val message = when(state.issue) {
            LoginViewModel.Issue.REJECTED -> R.string.login_rejected
            LoginViewModel.Issue.NETWORK -> R.string.login_network_failed
            LoginViewModel.Issue.SERVER -> R.string.login_server_failed
            LoginViewModel.Issue.INVALID_RESPONSE -> R.string.login_invalid_response
            LoginViewModel.Issue.STORAGE -> R.string.login_storage_failed
            LoginViewModel.Issue.INTERRUPTED -> R.string.login_interrupted
            LoginViewModel.Issue.RATE_LIMITED -> R.string.login_rate_limited
            null -> null
        }
        if(message != null) AuthSupporting(stringResource(message), AuthTags.LOGIN_STATUS)
        AuthButton(stringResource(if(state.sending) R.string.login_sending else R.string.enter), AuthTags.LOGIN, state.editable) {
            keyboard?.hide(); focus.clearFocus(); onLogin()
        }
        AuthButton(stringResource(R.string.registraton), AuthTags.REGISTER, state.editable, outlined = true) {keyboard?.hide(); onRegister()}
    }
}

@Composable
fun RegistrationScreen(state: RegistrationViewModel.UiState, onEdit: (Field, String) -> Unit, onDate: () -> Unit,
    onRegister: () -> Unit, onLogin: () -> Unit) {
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    AuthFrame(AuthTags.REGISTRATION_CONTENT) {
        AuthSupporting(stringResource(R.string.ui_register_hint))
        for(field in listOf(Field.NAME, Field.DATE, Field.WEIGHT, Field.HEIGHT, Field.EMAIL, Field.PASSWORD)) {
            val label = when(field) {Field.NAME -> R.string.name;Field.DATE -> R.string.dateOfBirth;Field.WEIGHT -> R.string.ui_target_weight_label
                Field.HEIGHT -> R.string.ui_height_label;Field.EMAIL -> R.string.email;Field.PASSWORD -> R.string.pass}
            val value = when(field) {Field.DATE -> BirthDates.display(context, state.date);Field.PASSWORD -> state.password;else -> state.fields[field].orEmpty()}
            val error = state.errors[field]?.let { when(it) {"name" -> stringResource(R.string.profile_name_invalid);"email" -> stringResource(R.string.login_email_invalid)
                "password" -> stringResource(R.string.profile_password_short);"date_required" -> stringResource(R.string.profile_birthdate_required)
                "date_future" -> stringResource(R.string.profile_birthdate_invalid);else -> it} }
            val type = when(field) {Field.EMAIL -> KeyboardType.Email;Field.PASSWORD -> KeyboardType.Password;Field.HEIGHT -> KeyboardType.Number;Field.WEIGHT -> KeyboardType.Decimal;else -> KeyboardType.Text}
            AuthField(value, {onEdit(field,it)}, label, AuthTags.field(field), state.editable, error, type,
                maxLength = when(field) {Field.NAME -> 255;Field.EMAIL -> 180;else -> null}, onDate = if(field == Field.DATE) onDate else null)
        }
        val message = when(state.issue) {RegistrationViewModel.Issue.CONFLICT -> R.string.registration_conflict;RegistrationViewModel.Issue.REJECTED -> R.string.registration_rejected
            RegistrationViewModel.Issue.RATE_LIMITED -> R.string.login_rate_limited;RegistrationViewModel.Issue.UNCERTAIN -> R.string.registration_uncertain
            RegistrationViewModel.Issue.STORAGE -> R.string.registration_storage_failed;null -> null}
        if(message != null) AuthSupporting(stringResource(message), AuthTags.REGISTRATION_STATUS)
        if(state.issue in listOf(RegistrationViewModel.Issue.CONFLICT, RegistrationViewModel.Issue.UNCERTAIN, RegistrationViewModel.Issue.STORAGE))
            AuthButton(stringResource(R.string.registration_go_login), AuthTags.RECOVER_LOGIN, state.canLogin, outlined = true) {keyboard?.hide(); onLogin()}
        AuthButton(stringResource(if(state.sending) R.string.registration_sending else R.string.registraton), AuthTags.REGISTRATION, state.editable) {
            keyboard?.hide(); focus.clearFocus(); onRegister()
        }
    }
}
