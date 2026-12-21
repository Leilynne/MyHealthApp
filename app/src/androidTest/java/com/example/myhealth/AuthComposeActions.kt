package com.example.myhealth

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.ComposeTestRule
import com.example.myhealth.ui.login.AuthTags as A
import com.example.myhealth.ui.registration.RegistrationViewModel.Field

/** Run from the test thread. OnClick also supports activities that finish immediately. */
object AuthComposeActions {
    @JvmStatic fun tag(id: Int): String = when(id) {
        R.id.registrationEmail -> A.LOGIN_EMAIL
        R.id.registrationPassword -> A.LOGIN_PASSWORD
        R.id.buttonNewRegistration -> A.LOGIN
        R.id.buttonRegistration -> A.REGISTER
        R.id.loginStatus -> A.LOGIN_STATUS
        R.id.registrationName -> A.field(Field.NAME)
        R.id.registrationEmailAddress -> A.field(Field.EMAIL)
        R.id.registrationPass -> A.field(Field.PASSWORD)
        R.id.myHeight -> A.field(Field.HEIGHT)
        R.id.weight -> A.field(Field.WEIGHT)
        R.id.dateOfBirth -> A.DATE
        R.id.Registration -> A.REGISTRATION
        R.id.registrationLogin -> A.RECOVER_LOGIN
        R.id.registrationStatus -> A.REGISTRATION_STATUS
        else -> error("Unknown auth control $id")
    }
    @JvmStatic fun click(rule: ComposeTestRule, id: Int) {
        rule.onNodeWithTag(tag(id)).performScrollTo().assertIsEnabled().performSemanticsAction(SemanticsActions.OnClick) {it()}
    }
    @JvmStatic fun input(rule: ComposeTestRule, id: Int, value: String) {rule.onNodeWithTag(tag(id)).performScrollTo().performTextReplacement(value)}
    @JvmStatic fun text(rule: ComposeTestRule, id: Int) = FoodComposeActions.text(rule, if(id == R.id.dateOfBirth) A.field(Field.DATE) else tag(id))
    @JvmStatic fun enabled(rule: ComposeTestRule, id: Int) = FoodComposeActions.enabled(rule, tag(id))
    @JvmStatic fun exists(rule: ComposeTestRule, id: Int) = FoodComposeActions.exists(rule, tag(id))
    @JvmStatic fun error(rule: ComposeTestRule, id: Int) = FoodComposeActions.hasError(rule, if(id == R.id.dateOfBirth) A.field(Field.DATE) else tag(id))
}
