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
    @Test
    public void loginScreenStarts() {
        try (ActivityScenario<LoginActivity> scenario = ActivityScenario.launch(LoginActivity.class)) {
            scenario.onActivity(activity -> assertNotNull(activity.findViewById(R.id.main)));
        }
    }

    @Test
    public void registrationScreenStarts() {
        try (ActivityScenario<RegisterActivity> scenario = ActivityScenario.launch(RegisterActivity.class)) {
            scenario.onActivity(activity -> assertNotNull(activity.findViewById(R.id.registrationEmailAddress)));
        }
    }

    @Test
    public void mainNavigationStartsWithoutStoredCredentials() {
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            scenario.onActivity(activity -> assertNotNull(activity.findViewById(R.id.nav_view)));
        }
    }
}
