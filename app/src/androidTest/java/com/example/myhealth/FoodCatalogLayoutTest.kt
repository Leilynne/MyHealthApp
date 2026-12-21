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
import com.example.myhealth.ui.diary.FoodCatalogScreen
import com.example.myhealth.ui.diary.FoodCatalogTags
import com.example.myhealth.ui.diary.FoodCatalogViewModel
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Run under actual emulator window/density/font settings; no HTTP or account data. */
@RunWith(AndroidJUnit4::class)
class FoodCatalogLayoutTest {
    @get:Rule val compose = createEmptyComposeRule()
    @Test fun controlsFitCurrentWindowAndTheme() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val dark = InstrumentationRegistry.getArguments().getString("catalogDark") == "true"
        val oldMode = AppCompatDelegate.getDefaultNightMode()
        instrumentation.runOnMainSync { AppCompatDelegate.setDefaultNightMode(if (dark) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO) }
        try {
            ActivityScenario.launch(DiaryTestHostActivity::class.java).use { scenario ->
                var selected: Int? = null
                var created = false
                var inherited = Color.Unspecified
                var expected = Color.Unspecified
                scenario.onActivity { activity ->
                    activity.supportActionBar?.hide()
                    androidx.core.view.WindowCompat.setDecorFitsSystemWindows(activity.window, false)
                    activity.setContent {
                        MyHealthComposeTheme {
                            inherited = LocalContentColor.current
                            expected = colorResource(R.color.app_text)
                            FoodCatalogScreen(FoodCatalogViewModel.UiState(sessionId = "fixture", total = 61,
                                items = (1..30).map { FoodCatalogViewModel.Item(it, "Продукт $it с длинным названием и подробным уточнением состава") }),
                                {}, {}, {}, {}, { created = true }, { selected = it })
                        }
                    }
                }
                compose.onNodeWithTag(FoodCatalogTags.SEARCH).scrollIfNeeded().assertIsDisplayed()
                compose.onNodeWithTag(FoodCatalogTags.CREATE).assertIsDisplayed().assertIsEnabled()
                compose.onNodeWithTag(FoodCatalogTags.LIST).performScrollToNode(hasTestTag(FoodCatalogTags.food(30)))
                compose.onNodeWithTag(FoodCatalogTags.food(30)).assertIsDisplayed().performClick()
                compose.runOnIdle { assertEquals(30, selected) }
                val pinned = compose.onAllNodes(hasTestTag(FoodCatalogTags.NEXT) and !hasAnyAncestor(hasTestTag(FoodCatalogTags.LIST))).fetchSemanticsNodes().isNotEmpty()
                if (!pinned) compose.onNodeWithTag(FoodCatalogTags.LIST).performScrollToNode(hasTestTag(FoodCatalogTags.NEXT))
                compose.onNodeWithTag(FoodCatalogTags.NEXT).assertIsDisplayed().assertIsEnabled()
                compose.onNodeWithTag(FoodCatalogTags.CREATE).performClick()
                compose.runOnIdle { assertTrue(created) }
                compose.runOnIdle { assertEquals("Text must inherit the day/night palette", expected, inherited) }
                val directory = File(instrumentation.targetContext.cacheDir, "compose-catalog-review").apply { mkdirs() }
                val label = InstrumentationRegistry.getArguments().getString("catalogCase") ?: "default"
                compose.onNodeWithTag(FoodCatalogTags.LIST).performScrollToIndex(0)
                val image = compose.onRoot().captureToImage().asAndroidBitmap()
                File(directory, "$label.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
                image.recycle()
                val bounds = compose.onNodeWithTag(FoodCatalogTags.CREATE).fetchSemanticsNode().boundsInRoot
                val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
                assertTrue(root.contains(bounds.topLeft)); assertTrue(root.contains(bounds.bottomRight.copy(x = bounds.right - 1, y = bounds.bottom - 1)))
            }
        } finally { instrumentation.runOnMainSync { AppCompatDelegate.setDefaultNightMode(oldMode) } }
    }
}
