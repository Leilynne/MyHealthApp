package com.example.myhealth

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.ComposeTestRule
import com.example.myhealth.ui.paging.OptionPickerTags as P

/** Shared with Java tests of the real product form and Activity Result. */
object OptionPickerComposeActions {
    @JvmStatic fun ready(rule:ComposeTestRule,lastPage:Boolean):Boolean = FoodComposeActions.exists(rule,P.STATUS) &&
        if(lastPage) FoodComposeActions.text(rule,P.STATUS).contains("2 из 2") else FoodComposeActions.enabled(rule,P.NEXT)
    @JvmStatic fun next(rule:ComposeTestRule) {rule.onNodeWithTag(P.NEXT).assertIsEnabled().performSemanticsAction(SemanticsActions.OnClick){it()}}
    @JvmStatic fun select(rule:ComposeTestRule,index:Int) {
        rule.onNodeWithTag(P.LIST).performScrollToNode(hasTestTag(P.row(index)))
        rule.onNodeWithTag(P.row(index)).assertIsEnabled().performSemanticsAction(SemanticsActions.OnClick){it()}
    }
}
