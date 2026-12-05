package com.example.myhealth.ui.heart;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.core.content.ContextCompat;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.example.myhealth.R;
import com.example.myhealth.ui.registration.RegisterActivity;
import com.google.android.material.textfield.TextInputLayout;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import static org.junit.Assert.*;

/** Exercise the actual record button with no session, so no measurements are posted. */
@RunWith(AndroidJUnit4.class)
public class HeartWarningsTest {
    private SharedPreferences preferences;
    private String originalToken;

    @Before
    public void setUp() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        preferences = context.getSharedPreferences("MyHealthPrefs", Context.MODE_PRIVATE);
        originalToken = preferences.getString("auth_token", null);
        preferences.edit().remove("auth_token").commit();
    }

    @After
    public void tearDown() {
        SharedPreferences.Editor editor = preferences.edit();
        if (originalToken == null) editor.remove("auth_token"); else editor.putString("auth_token", originalToken);
        editor.commit();
    }

    private ActivityScenario<RegisterActivity> launch() {
        ActivityScenario<RegisterActivity> scenario = ActivityScenario.launch(RegisterActivity.class);
        scenario.onActivity(activity -> {
            ((ViewGroup) activity.findViewById(android.R.id.content)).removeAllViews();
            activity.getSupportFragmentManager().beginTransaction()
                    .replace(android.R.id.content, new HeartFragment()).commitNow();
        });
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        return scenario;
    }

    private void fill(RegisterActivity activity, String pulse, String upper, String lower) {
        ((TextView) activity.findViewById(R.id.hearbeat)).setText(pulse);
        ((TextView) activity.findViewById(R.id.systola)).setText(upper);
        ((TextView) activity.findViewById(R.id.dyastola)).setText(lower);
    }

    @Test
    public void thresholdEdgesAreInclusiveAndOnlyProblematicFieldsAreHighlighted() {
        try (ActivityScenario<RegisterActivity> scenario = launch()) {
            // pulse, systolic, diastolic, expected pulse/upper/lower warnings
            int[][] cases = {
                    {49,120,80,1,0,0}, {50,120,80,0,0,0}, {90,120,80,0,0,0}, {91,120,80,1,0,0},
                    {72,89,80,0,1,0}, {72,90,80,0,0,0}, {72,130,80,0,0,0}, {72,131,80,0,1,0},
                    {72,120,49,0,0,1}, {72,120,50,0,0,0}, {72,120,90,0,0,0}, {72,120,91,0,0,1},
                    {91,131,49,1,1,1}, {49,89,91,1,1,1}
            };
            for (int[] input : cases) {
                scenario.onActivity(activity -> {
                    fill(activity, "" + input[0], "" + input[1], "" + input[2]);
                    activity.findViewById(R.id.buttonAddHeart).performClick();
                });
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                scenario.onActivity(activity -> {
                    TextInputLayout pulse = activity.findViewById(R.id.pulseInput);
                    TextInputLayout upper = activity.findViewById(R.id.systolicInput);
                    TextInputLayout lower = activity.findViewById(R.id.diastolicInput);
                    assertEquals(input[3] == 1, pulse.getError() != null);
                    int error = ContextCompat.getColor(activity, R.color.app_error);
                    assertEquals(input[4] == 1, upper.getBoxStrokeColor() == error);
                    assertEquals(input[5] == 1, lower.getBoxStrokeColor() == error);
                    TextView message = activity.findViewById(R.id.pressureWarning);
                    assertEquals(input[4] + input[5] > 0 ? View.VISIBLE : View.GONE, message.getVisibility());
                    String text = message.getText().toString();
                    java.util.List<String> expected = new java.util.ArrayList<>();
                    if (input[4] == 1) expected.add(input[1] < 90 ? "Значение ниже нормы" : "Значение выше нормы");
                    if (input[5] == 1) expected.add(input[2] < 50 ? "Значение ниже нормы" : "Значение выше нормы");
                    assertEquals(String.join("\n", expected), text);
                    if (input[0] == 91 && input[1] == 131 && input[2] == 49) {
                        View root = activity.getWindow().getDecorView();
                        android.graphics.Bitmap bitmap = android.graphics.Bitmap.createBitmap(root.getWidth(), root.getHeight(), android.graphics.Bitmap.Config.ARGB_8888);
                        root.draw(new android.graphics.Canvas(bitmap));
                        try (java.io.FileOutputStream output = new java.io.FileOutputStream(new java.io.File(activity.getCacheDir(), "heart-warnings.png"))) {
                            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, output);
                        } catch (java.io.IOException writeError) { throw new AssertionError(writeError); }
                        bitmap.recycle();
                    }
                });
            }
        }
    }

    @Test
    public void editingAnyInputOrArmClearsAllWarningsUntilTheNextRecordClick() {
        try (ActivityScenario<RegisterActivity> scenario = launch()) {
            for (int id : new int[]{R.id.hearbeat, R.id.systola, R.id.dyastola, R.id.armEnum}) {
                scenario.onActivity(activity -> {
                    fill(activity, "91", "131", "49");
                    activity.findViewById(R.id.buttonAddHeart).performClick();
                });
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                scenario.onActivity(activity -> {
                    assertNotNull(((TextInputLayout) activity.findViewById(R.id.pulseInput)).getError());
                    assertEquals(View.VISIBLE, activity.findViewById(R.id.pressureWarning).getVisibility());
                    if (id == R.id.armEnum) {
                        Spinner arm = activity.findViewById(id);
                        arm.setSelection(1 - arm.getSelectedItemPosition());
                    } else ((TextView) activity.findViewById(id)).setText("92");
                });
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                scenario.onActivity(activity -> {
                    assertNull(((TextInputLayout) activity.findViewById(R.id.pulseInput)).getError());
                    assertEquals(View.GONE, activity.findViewById(R.id.pressureWarning).getVisibility());
                    int error = ContextCompat.getColor(activity, R.color.app_error);
                    assertNotEquals(error, ((TextInputLayout) activity.findViewById(R.id.systolicInput)).getBoxStrokeColor());
                    assertNotEquals(error, ((TextInputLayout) activity.findViewById(R.id.diastolicInput)).getBoxStrokeColor());
                });
            }
        }
    }

    @Test
    public void pulseWarningAppearsEvenWhenOtherFieldsAreStillEmpty() {
        try (ActivityScenario<RegisterActivity> scenario = launch()) {
            scenario.onActivity(activity -> {
                fill(activity, "91", "", "");
                activity.findViewById(R.id.buttonAddHeart).performClick();
                assertNotNull(((TextInputLayout) activity.findViewById(R.id.pulseInput)).getError());
                assertEquals(View.GONE, activity.findViewById(R.id.pressureWarning).getVisibility());
            });
        }
    }
}
