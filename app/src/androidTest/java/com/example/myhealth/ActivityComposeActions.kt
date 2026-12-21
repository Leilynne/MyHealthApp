package com.example.myhealth

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.ComposeTestRule
import com.example.myhealth.ui.activity.ActivityOverviewTags as O
import com.example.myhealth.ui.activity.MeasurementDiaryTags as D

/** ID bridge for the existing Java regressions. Invoke on the test thread, outside onActivity. */
object ActivityComposeActions {
    @JvmStatic fun tag(id: Int): String = when (id) {
        R.id.myWeightEdit, R.id.weightInput -> O.INPUT
        R.id.buttonAddWeight -> O.SAVE
        R.id.viewTargetWeight -> O.TARGET
        R.id.myIMT -> O.BMI
        R.id.bmiCategory -> O.BMI_CATEGORY
        R.id.weightSaveStatus -> O.WEIGHT_STATUS
        R.id.toWeightDiary -> O.WEIGHT_DIARY
        R.id.overviewProfileRetry -> O.PROFILE_RETRY
        R.id.ViewTotalCalory -> O.ENERGY
        R.id.activityEnergyTitle -> O.ENERGY_TITLE
        R.id.overviewEnergyRetry -> O.ENERGY_RETRY
        R.id.buttonAddCalory -> O.ADD_EXERCISE
        R.id.toActivityDiary -> O.ACTIVITY_DIARY
        R.id.activityDateRange -> O.RANGE
        R.id.activityChartDetails -> O.CHART_DETAILS
        R.id.retryActivityChart -> O.CHART_RETRY
        R.id.diaryDateRange -> D.period("weight")
        R.id.exportWeightPdf -> D.export("weight")
        R.id.pageNext -> D.next("weight")
        R.id.pagePrevious -> D.previous("weight")
        R.id.pageRetry -> D.retry("weight")
        R.id.pageStatus -> D.status("weight")
        R.id.activityDiaryPeriod -> D.period("activity")
        R.id.exportActivityPdf -> D.export("activity")
        R.id.activityDiaryNext -> D.next("activity")
        R.id.activityDiaryPrevious -> D.previous("activity")
        R.id.activityDiaryRetry -> D.retry("activity")
        R.id.activityDiaryStatus -> D.status("activity")
        else -> error("No Compose tag for view id $id")
    }
    @JvmStatic fun selectSpinner(rule: ComposeTestRule, scenario: androidx.test.core.app.ActivityScenario<*>, id: Int, value: Int) {
        rule.onNodeWithTag(if (id == R.id.activityParameterEnum) O.MODE else O.PERIOD).performScrollTo()
        scenario.onActivity { it.findViewById<android.widget.Spinner>(id).setSelection(value) }
        rule.waitForIdle()
    }
    @JvmStatic fun scrollChart(rule: ComposeTestRule) { rule.onNodeWithTag(O.CHART).performScrollTo() }
    @JvmStatic fun click(rule: ComposeTestRule, id: Int) { rule.onNodeWithTag(tag(id)).scrollIfNeeded().performClick() }
    @JvmStatic fun input(rule: ComposeTestRule, text: String) { rule.onNodeWithTag(O.INPUT).performScrollTo().performTextReplacement(text) }
    @JvmStatic fun text(rule: ComposeTestRule, id: Int) = if (exists(rule, id)) FoodComposeActions.text(rule, tag(id)) else ""
    @JvmStatic fun enabled(rule: ComposeTestRule, id: Int) = FoodComposeActions.enabled(rule, tag(id))
    @JvmStatic fun exists(rule: ComposeTestRule, id: Int) = FoodComposeActions.exists(rule, tag(id))
    @JvmStatic fun error(rule: ComposeTestRule) = FoodComposeActions.hasError(rule, O.INPUT)
    @JvmStatic fun weightValue(rule: ComposeTestRule, id: Int) = FoodComposeActions.text(rule, D.value(id))
    @JvmStatic fun delete(rule: ComposeTestRule, kind: String, id: String) {
        val tag = D.delete(kind, id)
        rule.onNodeWithTag(D.list(kind)).performScrollToNode(hasTestTag(tag))
        rule.onNodeWithTag(tag).performClick()
    }
    @JvmStatic fun rows(rule: ComposeTestRule, kind: String): Int = rule.onAllNodes(SemanticsMatcher("$kind diary row") {
        it.config.getOrElse(SemanticsProperties.TestTag) { "" }.startsWith("${kind}DiaryRow_")
    }).fetchSemanticsNodes().size
    @JvmStatic fun weightText(rule: ComposeTestRule): String {
        val nodes = rule.onAllNodes(SemanticsMatcher("weight value") {
            it.config.getOrElse(SemanticsProperties.TestTag) { "" }.startsWith("weightDiaryValue_")
        }).fetchSemanticsNodes()
        return nodes.firstOrNull()?.config?.getOrElse(SemanticsProperties.Text) { emptyList() }?.joinToString { it.text }.orEmpty()
    }
    @JvmStatic fun assertBelow(rule: ComposeTestRule, id: Int, y: Int) {
        check(rule.onNodeWithTag(tag(id)).fetchSemanticsNode().boundsInWindow.top >= y)
    }
    @JvmStatic fun readOnly(rule: ComposeTestRule, id: Int) {
        check(SemanticsProperties.EditableText !in rule.onNodeWithTag(tag(id)).fetchSemanticsNode().config)
    }
}
