package com.example.myhealth;

import static org.junit.Assert.*;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import com.example.myhealth.ui.registration.RegisterActivity;
import org.junit.*;
import org.junit.runner.RunWith;

/** Actual Compose registration fields, including replacement and deletion. No submission. */
@RunWith(AndroidJUnit4.class)
public class NumericInputUiTest {
    @Rule public final androidx.compose.ui.test.junit4.ComposeTestRule compose = FoodCatalogComposeActions.rule();
    @Test public void everyNumericFormRejectsOverflowAndReplacementWithoutLosingOldText() {
        try (ActivityScenario<RegisterActivity> scenario = ActivityScenario.launch(RegisterActivity.class)) {
            for (int id : new int[]{R.id.myHeight, R.id.weight}) {
                AuthComposeActions.input(compose, id, "2147483647");
                AuthComposeActions.input(compose, id, "21474836478");
                assertEquals("2147483647", AuthComposeActions.text(compose, id));
                AuthComposeActions.input(compose, id, "9999999999");
                assertEquals("2147483647", AuthComposeActions.text(compose, id));
                AuthComposeActions.input(compose, id, "");
                assertEquals("", AuthComposeActions.text(compose, id));
            }
            AuthComposeActions.input(compose, R.id.weight, "72,123456");
            AuthComposeActions.input(compose, R.id.weight, "72,1234567");
            assertEquals("72,123456", AuthComposeActions.text(compose, R.id.weight));
            AuthComposeActions.input(compose, R.id.weight, "73.5");
            assertEquals("73.5", AuthComposeActions.text(compose, R.id.weight));
        }
    }
}
