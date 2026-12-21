package com.example.myhealth

import android.graphics.Bitmap
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myhealth.testing.DiaryTestHostActivity
import com.example.myhealth.ui.compose.MyHealthComposeTheme
import com.example.myhealth.ui.diary.PortionScreen
import com.example.myhealth.ui.diary.PortionTags
import com.example.myhealth.ui.diary.PortionViewModel
import com.example.myhealth.ui.diary.PortionSource
import java.time.LocalDate
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Run under actual emulator window/density/font settings; no HTTP or account data. */
@RunWith(AndroidJUnit4::class)
class PortionLayoutTest {
    @get:Rule val compose = createEmptyComposeRule()
    @Test fun controlsFitCurrentWindowAndTheme() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val dark = InstrumentationRegistry.getArguments().getString("catalogDark") == "true"
        val oldMode = AppCompatDelegate.getDefaultNightMode()
        instrumentation.runOnMainSync { AppCompatDelegate.setDefaultNightMode(if (dark) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO) }
        try {
            ActivityScenario.launch(DiaryTestHostActivity::class.java).use { scenario ->
                var saved = false
                var inherited = Color.Unspecified
                var expected = Color.Unspecified
                scenario.onActivity { activity ->
                    activity.supportActionBar?.hide()
                    androidx.core.view.WindowCompat.setDecorFitsSystemWindows(activity.window, false)
                    activity.setContent {
                        MyHealthComposeTheme {
                            inherited = LocalContentColor.current
                            expected = colorResource(R.color.app_text)
                            PortionScreen(PortionViewModel.UiState(
                                meal = PortionViewModel.Meal(42, "dinner", LocalDate.of(2026, 12, 18)),
                                input = "150", grams = 150,
                                food = PortionSource.Food(42, "Продукт с длинным названием и подробным уточнением состава", 123, 2.5, 1.0, 10.25),
                                nutrition = PortionViewModel.Nutrition(184.5, 3.75, 1.5, 15.375)),
                                {}, {}, { saved = true })
                        }
                    }
                }
                compose.onNodeWithTag(PortionTags.INPUT).scrollIfNeeded().assertIsDisplayed()
                compose.onNodeWithTag(PortionTags.SAVE).scrollIfNeeded().assertIsDisplayed().assertIsEnabled()
                compose.onNodeWithTag(PortionTags.TOTALS).scrollIfNeeded().assertIsDisplayed()
                compose.onNodeWithTag(PortionTags.SAVE).scrollIfNeeded().performClick()
                compose.runOnIdle { assertTrue(saved) }
                compose.runOnIdle { assertEquals("Text must inherit the day/night palette", expected, inherited) }
                val directory = File(instrumentation.targetContext.cacheDir, "compose-portion-review").apply { mkdirs() }
                val label = InstrumentationRegistry.getArguments().getString("catalogCase") ?: "default"
                compose.onNodeWithTag(PortionTags.CONTENT).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.ScrollBy) { it(0f, -1_000_000f) }
                compose.waitForIdle()
                val image = compose.onRoot().captureToImage().asAndroidBitmap()
                File(directory, "$label.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
                image.recycle()
                val saveY = compose.onNodeWithTag(PortionTags.SAVE).fetchSemanticsNode().positionInRoot.y
                val totalsY = compose.onNodeWithTag(PortionTags.TOTALS).fetchSemanticsNode().positionInRoot.y
                assertTrue("Save belongs before the portion summary, as in the XML form", saveY < totalsY)

            }
        } finally { instrumentation.runOnMainSync { AppCompatDelegate.setDefaultNightMode(oldMode) } }
    }
}
