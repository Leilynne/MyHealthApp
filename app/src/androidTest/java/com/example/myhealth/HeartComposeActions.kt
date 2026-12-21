package com.example.myhealth

import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.ComposeTestRule
import com.example.myhealth.ui.heart.HeartTags as H
import com.example.myhealth.ui.activity.MeasurementDiaryTags as D

/** Semantics bridge for heart regressions; call from the test thread. */
object HeartComposeActions {
    @JvmStatic fun tag(id: Int): String = when (id) {
        R.id.hearbeat, R.id.pulseInput -> H.PULSE
        R.id.systola, R.id.systolicInput -> H.SYSTOLIC
        R.id.dyastola, R.id.diastolicInput -> H.DIASTOLIC
        R.id.buttonAddHeart -> H.SAVE
        R.id.toHeartDiary -> H.DIARY
        R.id.heartSaveStatus -> H.STATUS
        R.id.pressureWarning -> H.PRESSURE_WARNING
        R.id.armEnum -> H.ARM
        R.id.heartChartMode -> H.SOURCE
        R.id.heartParameterEnum -> H.METRIC
        R.id.dayWeekMonthEnum -> H.PERIOD
        R.id.heartDateRange -> H.RANGE
        R.id.retryHeartChart -> H.RETRY
        R.id.heartChartDetails -> H.DETAILS
        R.id.watchHeartPlaceholder -> H.PLACEHOLDER
        R.id.watchHeartConnection -> H.CONNECTION
        R.id.diaryDateRange -> D.period("heart")
        R.id.exportPdfButton -> D.export("heart")
        R.id.pageNext -> D.next("heart")
        R.id.pagePrevious -> D.previous("heart")
        R.id.pageRetry -> D.retry("heart")
        R.id.pageStatus -> D.status("heart")
        else -> error("Unknown heart control $id")
    }
    @JvmStatic fun click(rule: ComposeTestRule, id: Int) { rule.onNodeWithTag(tag(id)).scrollIfNeeded().performClick() }
    @JvmStatic fun input(rule: ComposeTestRule, id: Int, value: String) { rule.onNodeWithTag(tag(id)).performScrollTo().performTextReplacement(value) }
    @JvmStatic fun text(rule: ComposeTestRule, id: Int) = if (exists(rule, id)) FoodComposeActions.text(rule, tag(id)) else ""
    @JvmStatic fun enabled(rule: ComposeTestRule, id: Int) = FoodComposeActions.enabled(rule, tag(id))
    @JvmStatic fun exists(rule: ComposeTestRule, id: Int) = FoodComposeActions.exists(rule, tag(id))
    @JvmStatic fun error(rule: ComposeTestRule) = FoodComposeActions.hasError(rule, H.PULSE)
    @JvmStatic fun scrollChart(rule: ComposeTestRule) { rule.onNodeWithTag(H.CHART).performScrollTo() }
    @JvmStatic fun spinner(rule: ComposeTestRule, scenario: androidx.test.core.app.ActivityScenario<*>, id: Int, value: Int) {
        rule.onNodeWithTag(tag(id)).performScrollTo()
        scenario.onActivity { it.findViewById<android.widget.Spinner>(id).setSelection(value) }
        rule.waitForIdle()
    }
    @JvmStatic fun value(rule: ComposeTestRule): String {
        val nodes = rule.onAllNodes(SemanticsMatcher("heart systolic value") {
            it.config.getOrElse(SemanticsProperties.TestTag) { "" }.startsWith("heartDiaryValue_systola_")
        }).fetchSemanticsNodes()
        return nodes.firstOrNull()?.config?.getOrElse(SemanticsProperties.Text) { emptyList() }?.joinToString { it.text }.orEmpty()
    }
    @JvmStatic fun delete(rule: ComposeTestRule, id: Int) {
        val tag = D.delete("heart", id.toString())
        rule.onNodeWithTag(D.list("heart")).performScrollToNode(hasTestTag(tag))
        rule.onNodeWithTag(tag).performClick()
    }
    /** Measure the rendered border: pressure warnings change color without adding field errors. */
    @JvmStatic fun warningBorder(rule: ComposeTestRule, id: Int): Boolean {
        val image = rule.onNodeWithTag(tag(id)).performScrollTo().captureToImage().asAndroidBitmap()
        val color = androidx.core.content.ContextCompat.getColor(androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext, R.color.app_error)
        var count = 0
        for (y in 0 until image.height) for (x in 0 until image.width) if (image.getPixel(x, y) == color) count++
        image.recycle()
        return count > 10
    }
}
