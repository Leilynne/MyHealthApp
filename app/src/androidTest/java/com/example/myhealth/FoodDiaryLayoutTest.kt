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
import com.example.myhealth.ui.diary.*
import java.time.LocalDate
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Run under actual emulator window/density/font settings; no HTTP or account data. */
@RunWith(AndroidJUnit4::class)
class FoodDiaryLayoutTest {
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
                            FoodDiaryScreen(DiaryViewModel.UiState(
                                date = LocalDate.of(2026, 12, 20), today = LocalDate.of(2026, 12, 20), zone = "UTC", sessionId = "fixture",
                                entries = (1..40).map { FoodDiarySource.Entry(it, "breakfast", 42, "Продукт $it с длинным названием и подробным уточнением состава", 150, LocalDate.of(2026, 12, 20)) },
                                meals = mapOf("breakfast" to FoodDiarySource.MealTotal(FoodDiarySource.Nutrition(123.0, 2.5, 1.0, 10.25))),
                                nutrients = FoodDiarySource.Nutrients(123, 2.5, 1.0, 10.25)),
                                {}, {}, {}, {}, {}, {}, {}, {}, { saved = true }, {})
                        }
                    }
                }
                fun scroll(tag: String) { compose.onNodeWithTag(FoodDiaryTags.LIST).performScrollToNode(hasTestTag(tag)) }
                compose.onNodeWithTag(FoodDiaryTags.entry(1)).assert(hasAnyAncestor(hasTestTag("diaryMeal_breakfast")))
                compose.onNodeWithTag("diaryPhoto_breakfast").assertExists()
                scroll(FoodDiaryTags.DATE); compose.onNodeWithTag(FoodDiaryTags.DATE).assertIsDisplayed()
                scroll(FoodDiaryTags.entry(40)); compose.onNodeWithTag(FoodDiaryTags.entry(40)).assertIsDisplayed()
                scroll(FoodDiaryTags.add("dinner")); compose.onNodeWithTag(FoodDiaryTags.add("dinner")).assertIsDisplayed().performClick()
                compose.runOnIdle { assertTrue(saved) }
                scroll(FoodDiaryTags.PERIOD); compose.onNodeWithTag(FoodDiaryTags.PERIOD).assertIsDisplayed()
                scroll(FoodDiaryTags.CHART); compose.onNodeWithTag(FoodDiaryTags.CHART).assertIsDisplayed()
                compose.onNodeWithTag(FoodDiaryTags.CHART).assert(hasAnyAncestor(hasTestTag("diaryNutritionCard")))
                compose.runOnIdle { assertEquals("Text must inherit the day/night palette", expected, inherited) }
                val directory = File(instrumentation.targetContext.cacheDir, "compose-diary-review").apply { mkdirs() }
                val label = InstrumentationRegistry.getArguments().getString("catalogCase") ?: "default"
                compose.onNodeWithTag(FoodDiaryTags.LIST).performScrollToIndex(0)
                val image = compose.onRoot().captureToImage().asAndroidBitmap()
                File(directory, "$label.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
                image.recycle()

            }
        } finally { instrumentation.runOnMainSync { AppCompatDelegate.setDefaultNightMode(oldMode) } }
    }
}
