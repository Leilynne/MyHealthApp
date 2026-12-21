package com.example.myhealth.ui.compose

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myhealth.R

/** Reuses the existing day/night palette rather than introducing a second theme preference. */
@Composable
fun MyHealthComposeTheme(content: @Composable () -> Unit) {
    val base = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()
    val colors = base.copy(
        primary = colorResource(R.color.food_action), onPrimary = colorResource(R.color.app_on_action),
        background = colorResource(R.color.app_background), onBackground = colorResource(R.color.app_text),
        surface = colorResource(R.color.app_surface), onSurface = colorResource(R.color.app_text),
        surfaceVariant = colorResource(R.color.app_surface_variant), onSurfaceVariant = colorResource(R.color.app_text_secondary),
        outline = colorResource(R.color.app_outline), error = colorResource(R.color.app_error),
    )
    MaterialTheme(colorScheme = colors, shapes = Shapes(small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(16.dp), large = RoundedCornerShape(20.dp)),
        typography = Typography(
            titleLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 18.sp, letterSpacing = 0.5625.sp, platformStyle = PlatformTextStyle(includeFontPadding = true)),
            titleMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 18.sp, letterSpacing = 0.5625.sp, platformStyle = PlatformTextStyle(includeFontPadding = true)),
            bodyLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 16.sp, letterSpacing = 0.5.sp, platformStyle = PlatformTextStyle(includeFontPadding = true)),
            bodyMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 14.sp, letterSpacing = 0.4375.sp, platformStyle = PlatformTextStyle(includeFontPadding = true)),
            labelLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 16.sp, letterSpacing = 1.4285714.sp, platformStyle = PlatformTextStyle(includeFontPadding = true)),
        )) {
        // MaterialTheme supplies the palette, but does not set the inherited text color.
        CompositionLocalProvider(LocalContentColor provides colors.onBackground, content = content)
    }
}
