package com.example.myhealth;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.example.myhealth.ui.login.LoginActivity;
import com.example.myhealth.ui.registration.RegisterActivity;

import org.junit.Test;
import org.junit.runner.RunWith;

import static org.junit.Assert.assertNotNull;

/** Catch theme, layout and navigation inflation regressions after SDK/library updates. */
@RunWith(AndroidJUnit4.class)
public class StartupSmokeTest {
    @org.junit.Rule public final androidx.compose.ui.test.junit4.ComposeTestRule compose = FoodCatalogComposeActions.rule();
    @Test
    public void loginScreenStarts() {
        try (ActivityScenario<LoginActivity> scenario = ActivityScenario.launch(LoginActivity.class)) {
            org.junit.Assert.assertTrue(AuthComposeActions.exists(compose, R.id.registrationEmail));
        }
    }

    @Test
    public void registrationScreenStarts() {
        try (ActivityScenario<RegisterActivity> scenario = ActivityScenario.launch(RegisterActivity.class)) {
            org.junit.Assert.assertTrue(AuthComposeActions.exists(compose, R.id.registrationEmailAddress));
        }
    }

    @Test
    public void mainNavigationStartsWithoutStoredCredentials() {
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            MainShellActions.started(compose);
        }
    }
}
