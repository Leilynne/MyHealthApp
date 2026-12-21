package com.example.myhealth

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.ComposeTestRule

/** Access visible shell controls from Java regression tests. */
object MainShellActions {
    @JvmStatic fun select(rule: ComposeTestRule, id: Int) {
        if (rule.onAllNodesWithTag(MainShellTags.SECTIONS).fetchSemanticsNodes().isNotEmpty()) {
            rule.onNodeWithTag(MainShellTags.SECTIONS).performClick()
            rule.onNodeWithTag(MainShellTags.menu(id)).performClick()
        } else rule.onNodeWithTag(MainShellTags.section(id)).performClick()
        rule.waitForIdle()
    }
    @JvmStatic fun selected(rule: ComposeTestRule, id: Int) {
        if (rule.onAllNodesWithTag(MainShellTags.SECTIONS).fetchSemanticsNodes().isEmpty())
            rule.onNodeWithTag(MainShellTags.section(id)).assertIsSelected()
    }
    @JvmStatic fun profile(rule: ComposeTestRule) {
        rule.onNodeWithTag(MainShellTags.PROFILE).performSemanticsAction(SemanticsActions.OnClick) { it() }
    }
    @JvmStatic fun title(rule: ComposeTestRule, value: String) { rule.onNodeWithTag(MainShellTags.TITLE).assertTextEquals(value) }
    @JvmStatic fun started(rule: ComposeTestRule) { rule.onNodeWithTag(MainShellTags.TOOLBAR).assertExists() }
    @JvmStatic fun adaptiveDiary(rule: ComposeTestRule) {
        val toolbar = rule.onNodeWithTag(MainShellTags.TOOLBAR).fetchSemanticsNode().boundsInWindow
        rule.onNodeWithTag("weightDiaryPeriod").assertIsDisplayed()
        rule.onNodeWithTag("weightDiaryExport").assertIsDisplayed()
        val period = rule.onNodeWithTag("weightDiaryPeriod").fetchSemanticsNode().boundsInWindow
        org.junit.Assert.assertTrue(period.top >= toolbar.bottom)
        if (rule.onAllNodesWithTag(MainShellTags.SECTIONS).fetchSemanticsNodes().isEmpty())
            rule.onNodeWithTag(MainShellTags.section(R.id.navigation_notification)).assertIsDisplayed()
        else {
            val profile = rule.onNodeWithTag(MainShellTags.PROFILE).fetchSemanticsNode().boundsInRoot
            val sections = rule.onNodeWithTag(MainShellTags.SECTIONS).fetchSemanticsNode().boundsInRoot
            org.junit.Assert.assertTrue(sections.left > profile.left)
        }
    }
    @JvmStatic fun contentAboveBar(rule: ComposeTestRule) {
        val content = rule.onNodeWithTag(MainShellTags.CONTENT).fetchSemanticsNode().boundsInRoot
        val bottom = rule.onNodeWithTag(MainShellTags.BOTTOM).fetchSemanticsNode().boundsInRoot
        org.junit.Assert.assertTrue(content.bottom <= bottom.top)
    }
}
