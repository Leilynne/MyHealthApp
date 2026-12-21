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
class NewProductLayoutTest {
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
                            NewProductScreen(NewProductViewModel.UiState(
                                fields = NewProductViewModel.Field.entries.associateWith { if (it == NewProductViewModel.Field.NAME) "Название продукта" else "12" },
                                brand = ProductSource.Option(1, "Бренд с длинным названием для проверки переноса текста"),
                                category = ProductSource.Option(2, "Категория с длинным названием для проверки переноса текста")),
                                { _, _ -> }, {}, {}, {}, { saved = true })
                        }
                    }
                }
                compose.onNodeWithTag(NewProductTags.field(NewProductViewModel.Field.NAME)).scrollIfNeeded().assertIsDisplayed()
                compose.onNodeWithTag(NewProductTags.BRAND).scrollIfNeeded().assertIsDisplayed()
                compose.onNodeWithTag(NewProductTags.CATEGORY).scrollIfNeeded().assertIsDisplayed()
                compose.onNodeWithTag(NewProductTags.field(NewProductViewModel.Field.CARBS)).scrollIfNeeded().assertIsDisplayed()
                compose.onNodeWithTag(NewProductTags.SAVE).assertIsDisplayed().assertIsEnabled().performClick()
                compose.runOnIdle { assertTrue(saved) }
                compose.runOnIdle { assertEquals("Text must inherit the day/night palette", expected, inherited) }
                val directory = File(instrumentation.targetContext.cacheDir, "compose-product-review").apply { mkdirs() }
                val label = InstrumentationRegistry.getArguments().getString("catalogCase") ?: "default"
                compose.onNode(SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange))
                    .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.ScrollBy) { it(0f, -1_000_000f) }
                compose.waitForIdle()
                val image = compose.onRoot().captureToImage().asAndroidBitmap()
                File(directory, "$label.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
                image.recycle()
                val bounds = compose.onNodeWithTag(NewProductTags.SAVE).fetchSemanticsNode().boundsInRoot
                val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
                assertTrue(root.contains(bounds.topLeft)); assertTrue(root.contains(bounds.bottomRight.copy(x = bounds.right - 1, y = bounds.bottom - 1)))
            }
        } finally { instrumentation.runOnMainSync { AppCompatDelegate.setDefaultNightMode(oldMode) } }
    }
}
