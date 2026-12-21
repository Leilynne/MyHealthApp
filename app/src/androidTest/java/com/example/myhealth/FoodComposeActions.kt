package com.example.myhealth

import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.ComposeTestRule
import com.example.myhealth.ui.diary.FoodDiaryTags

/** Java regression tests use the same public semantics as the Compose tests. */
object FoodComposeActions {
    @JvmStatic fun click(rule: ComposeTestRule, tag: String) { rule.onNodeWithTag(tag).scrollIfNeeded().performClick() }
    @JvmStatic fun input(rule: ComposeTestRule, tag: String, text: String) { rule.onNodeWithTag(tag).performScrollTo().performTextReplacement(text) }
    @JvmStatic fun hasError(rule: ComposeTestRule, tag: String) = SemanticsProperties.Error in rule.onNodeWithTag(tag).fetchSemanticsNode().config
    @JvmStatic fun keyboardDone(rule: ComposeTestRule, scenario: androidx.test.core.app.ActivityScenario<*>) {
        val instrumentation = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        fun shell(command: String) = instrumentation.uiAutomation.executeShellCommand(command).use {
            android.os.ParcelFileDescriptor.AutoCloseInputStream(it).bufferedReader().readText().trim()
        }
        fun visible(): Boolean {
            var shown = false
            scenario.onActivity { shown = androidx.core.view.ViewCompat.getRootWindowInsets(it.window.decorView)!!.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime()) }
            return shown
        }
        val original = shell("settings get secure show_ime_with_hard_keyboard")
        shell("settings put secure show_ime_with_hard_keyboard 1")
        try {
            rule.onNodeWithTag("product_CARBS").performScrollTo().performClick()
            rule.waitUntil(5000) { visible() }
            rule.onNodeWithTag("productSave").assertIsDisplayed()
            rule.onNodeWithTag("product_CARBS").performTextReplacement("2,5")
            rule.onNodeWithTag("product_CARBS").performImeAction()
            rule.waitUntil(5000) { !visible() }
            rule.onNodeWithTag("product_CARBS").assertTextContains("2,5")
        } finally {
            shell(if (original == "null") "settings delete secure show_ime_with_hard_keyboard" else "settings put secure show_ime_with_hard_keyboard $original")
        }
    }
    @JvmStatic fun exists(rule: ComposeTestRule, tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    @JvmStatic fun enabled(rule: ComposeTestRule, tag: String) = rule.onAllNodes(hasTestTag(tag) and isEnabled()).fetchSemanticsNodes().isNotEmpty()
    @JvmStatic fun text(rule: ComposeTestRule, tag: String): String {
        val config = rule.onNodeWithTag(tag).fetchSemanticsNode().config
        return config.getOrElse(SemanticsProperties.EditableText) {
            androidx.compose.ui.text.AnnotatedString(config.getOrElse(SemanticsProperties.Text) { emptyList() }.joinToString { it.text })
        }.text
    }
    @JvmStatic fun diaryClick(rule: ComposeTestRule, tag: String) {
        rule.onNodeWithTag(FoodDiaryTags.LIST).performScrollToNode(hasTestTag(tag))
        rule.onNodeWithTag(tag).performClick()
    }
    @JvmStatic fun diaryText(rule: ComposeTestRule, tag: String): String {
        rule.onNodeWithTag(FoodDiaryTags.LIST).performScrollToNode(hasTestTag(tag))
        return text(rule, tag)
    }
    @JvmStatic fun capture(rule: ComposeTestRule, file: java.io.File) {
        val image = rule.onRoot().captureToImage().asAndroidBitmap()
        file.outputStream().use { image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        image.recycle()
    }
    @JvmStatic fun preset(rule: ComposeTestRule, index: Int) {
        diaryClick(rule, FoodDiaryTags.PERIOD)
        rule.onNodeWithTag(FoodDiaryTags.preset(index)).performClick()
    }
}

/** Fixed XML-era controls have no scroll ancestor; content controls keep normal scroll semantics. */
fun SemanticsNodeInteraction.scrollIfNeeded(): SemanticsNodeInteraction {
    if (generateSequence(fetchSemanticsNode().parent) { it.parent }.any { SemanticsActions.ScrollBy in it.config }) performScrollTo()
    return this
}
