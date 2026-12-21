package com.example.myhealth

import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.myhealth.ui.diary.FoodCatalogTags

/** Semantics-based bridge for the existing Java end-to-end diary checks. */
object FoodCatalogComposeActions {
    @JvmStatic fun rule(): ComposeTestRule = createEmptyComposeRule()
    @JvmStatic fun select(rule: ComposeTestRule, id: Int) {
        rule.onNodeWithTag(FoodCatalogTags.food(id)).scrollIfNeeded().performClick()
    }
    @JvmStatic fun create(rule: ComposeTestRule) {
        rule.onNodeWithTag(FoodCatalogTags.CREATE).performClick()
    }
}
