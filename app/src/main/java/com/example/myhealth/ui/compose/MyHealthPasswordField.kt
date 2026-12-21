package com.example.myhealth.ui.compose

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction

/** Bridges model drafts to secure input without putting passwords in saved instance state. */
@Composable
fun MyHealthPasswordField(
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String,
    enabled: Boolean,
    error: String?,
    supportingText: String? = null,
    visible: Boolean,
    onToggle: () -> Unit,
    toggleTag: String,
) {
    // Deliberately use remember, not rememberTextFieldState (which uses rememberSaveable).
    val field = remember { TextFieldState(value) }
    var previousModelValue by remember { mutableStateOf(value) }
    val currentValue by rememberUpdatedState(value)
    val currentOnChange by rememberUpdatedState(onChange)
    SideEffect {
        if (value != previousModelValue) {
            if (field.text.toString() != value) field.setTextAndPlaceCursorAtEnd(value)
            previousModelValue = value
        }
    }
    LaunchedEffect(field) {
        snapshotFlow { field.text.toString() }.collect { text ->
            if (text != currentValue) currentOnChange(text)
        }
    }
    OutlinedSecureTextField(
        state = field, modifier = modifier, enabled = enabled,
        label = { Text(label) }, isError = error != null,
        supportingText = (error ?: supportingText)?.let { text -> { Text(text) } },
        shape = MaterialTheme.shapes.small,
        colors = myHealthFieldColors().copy(
            unfocusedIndicatorColor = colorResource(com.google.android.material.R.color.mtrl_outlined_stroke_color)),
        textObfuscationMode = if (visible) TextObfuscationMode.Visible else TextObfuscationMode.Hidden,
        trailingIcon = {
            IconButton(onClick = onToggle, enabled = enabled, modifier = Modifier.testTag(toggleTag)) {
                Icon(painterResource(if (visible) com.google.android.material.R.drawable.design_ic_visibility_off
                    else com.google.android.material.R.drawable.design_ic_visibility),
                    stringResource(com.google.android.material.R.string.password_toggle_content_description))
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
    )
}
