package com.example.myhealth

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.ComposeTestRule
import com.example.myhealth.ui.profile.ProfileTags as P
import com.example.myhealth.ui.profile.EditProfileViewModel.Field

/** Call on the test thread, outside ActivityScenario.onActivity. */
object ProfileComposeActions {
    fun tag(id: Int): String = when (id) {
        R.id.profileName -> P.NAME
        R.id.ProfileEmailAddress -> P.EMAIL
        R.id.dateOfBirthProfile -> P.DATE
        R.id.heightProfile -> P.HEIGHT
        R.id.weightProfile -> P.WEIGHT
        R.id.ToEditProfile -> P.EDIT
        R.id.profileHealthConnect -> P.HEALTH
        R.id.profileTheme -> P.THEME
        R.id.profileLogout -> P.LOGOUT
        R.id.retryProfile -> P.RETRY
        R.id.profileStatus -> P.STATUS
        R.id.profileNameEdit -> P.field(Field.NAME)
        R.id.heightProfileEdit -> P.field(Field.HEIGHT)
        R.id.weightProfileEdit -> P.field(Field.WEIGHT)
        R.id.ProfilePassEdit -> P.field(Field.PASSWORD)
        R.id.dateOfBirthProfileEdit -> "profileDatePicker"
        R.id.saveProfile -> P.SAVE
        R.id.retryEditProfile -> P.EDIT_RETRY
        R.id.editProfileStatus -> P.EDIT_STATUS
        else -> error("Unknown profile control $id")
    }
    @JvmStatic fun click(rule: ComposeTestRule, id: Int) { rule.onNodeWithTag(tag(id)).performScrollTo().performClick() }
    @JvmStatic fun input(rule: ComposeTestRule, id: Int, value: String) { rule.onNodeWithTag(tag(id)).performScrollTo().performTextReplacement(value) }
    @JvmStatic fun text(rule: ComposeTestRule, id: Int) = FoodComposeActions.text(rule, tag(id))
    @JvmStatic fun enabled(rule: ComposeTestRule, id: Int) = FoodComposeActions.enabled(rule, tag(id))
    @JvmStatic fun error(rule: ComposeTestRule, id: Int) = FoodComposeActions.hasError(rule, tag(id))
}
