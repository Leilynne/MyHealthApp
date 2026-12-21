package com.example.myhealth

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.ComposeTestRule
import com.example.myhealth.ui.diary.PortionTags

/** Semantics bridge for Java diary end-to-end checks. */
object PortionComposeActions {
    @JvmStatic fun assertDate(rule: ComposeTestRule, date: String) {
        rule.onNodeWithTag(PortionTags.DATE).scrollIfNeeded().assertTextContains(date, substring = true)
    }
    @JvmStatic fun save(rule: ComposeTestRule, grams: String) {
        rule.onNodeWithTag(PortionTags.INPUT).scrollIfNeeded().performTextReplacement(grams)
        rule.waitUntil(10000) {
            rule.onAllNodes(hasTestTag(PortionTags.SAVE) and isEnabled()).fetchSemanticsNodes().size == 1
        }
        rule.onNodeWithTag(PortionTags.SAVE).scrollIfNeeded().performClick()
    }
}
