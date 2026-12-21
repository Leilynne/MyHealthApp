package com.example.myhealth.ui.compose

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myhealth.R

/** Compose equivalents of Widget.MyHealth.Card/Button/Field in styles.xml. */
@Composable
fun MyHealthCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, colorResource(R.color.app_outline)),
        colors = CardDefaults.cardColors(containerColor = colorResource(R.color.app_surface))) {
        Column(content = content)
    }
}

@Composable
fun MyHealthButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    outlined: Boolean = false, top: Dp = 8.dp, minHeight: Dp = 56.dp,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 8.dp), content: @Composable RowScope.() -> Unit) {
    // MaterialComponents buttons reserve 6 dp above and below the painted background.
    val bounds = modifier.padding(top = top).padding(vertical = 6.dp).heightIn(min = minHeight - 12.dp)
    if (outlined) OutlinedButton(onClick = onClick, enabled = enabled, modifier = bounds,
        shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, colorResource(R.color.app_outline)),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = colorResource(R.color.food_action)),
        contentPadding = contentPadding, content = content)
    else Button(onClick = onClick, enabled = enabled, modifier = bounds, shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(containerColor = colorResource(R.color.app_button_background),
            contentColor = colorResource(R.color.app_button_text), disabledContainerColor = colorResource(R.color.app_action_disabled),
            disabledContentColor = colorResource(R.color.app_on_disabled)),
        contentPadding = contentPadding, content = content)
}

@Composable
fun myHealthFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = colorResource(R.color.app_surface), unfocusedContainerColor = colorResource(R.color.app_surface),
    disabledContainerColor = colorResource(R.color.app_surface), errorContainerColor = colorResource(R.color.app_surface),
    unfocusedBorderColor = colorResource(R.color.app_outline))
