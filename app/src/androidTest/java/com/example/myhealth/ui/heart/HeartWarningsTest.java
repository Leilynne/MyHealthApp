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
import com.example.myhealth.HeartComposeActions;
import com.example.myhealth.testing.DiaryTestHostActivity;
import com.google.android.material.textfield.TextInputLayout;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import static org.junit.Assert.*;

/** Exercise advisory warnings with intercepted requests only. */
@RunWith(AndroidJUnit4.class)
public class HeartWarningsTest {
    @org.junit.Rule public final androidx.compose.ui.test.junit4.ComposeTestRule compose = com.example.myhealth.FoodCatalogComposeActions.rule();
    private SharedPreferences preferences;
    private String originalToken, originalSession;
    private java.lang.reflect.Field apiField;
    private Object originalApi;
    private okhttp3.OkHttpClient client;

    @Before
    public void setUp() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        preferences = context.getSharedPreferences("MyHealthPrefs", Context.MODE_PRIVATE);
        originalToken = preferences.getString("auth_token", null);
        originalSession = preferences.getString("health_session_id", null);
        preferences.edit().putString("auth_token", "warnings-fixture").putString("health_session_id", "warnings-session").commit();
        apiField = com.example.myhealth.network.ApiClient.class.getDeclaredField("apiService");
        apiField.setAccessible(true); originalApi = apiField.get(null);
        client = new okhttp3.OkHttpClient.Builder().addInterceptor(chain -> new okhttp3.Response.Builder()
            .request(chain.request()).protocol(okhttp3.Protocol.HTTP_1_1)
            .code("POST".equals(chain.request().method()) ? 400 : 200).message("fixture")
            .body(okhttp3.ResponseBody.create(okhttp3.MediaType.get("application/json"), "{\"totalItems\":0,\"member\":[]}")).build()).build();
        apiField.set(null, new retrofit2.Retrofit.Builder().baseUrl("https://fixture.invalid/").client(client)
            .addConverterFactory(retrofit2.converter.gson.GsonConverterFactory.create()).build().create(com.example.myhealth.network.ApiService.class));
    }

    @After
    public void tearDown() throws Exception {
        apiField.set(null, originalApi); client.dispatcher().executorService().shutdown(); client.connectionPool().evictAll();
        SharedPreferences.Editor editor = preferences.edit();
        if (originalToken == null) editor.remove("auth_token"); else editor.putString("auth_token", originalToken);
        if (originalSession == null) editor.remove("health_session_id"); else editor.putString("health_session_id", originalSession);
        editor.commit();
    }

    private ActivityScenario<DiaryTestHostActivity> launch() {
        ActivityScenario<DiaryTestHostActivity> scenario = ActivityScenario.launch(DiaryTestHostActivity.class);
        scenario.onActivity(activity -> {
            ((ViewGroup) activity.findViewById(android.R.id.content)).removeAllViews();
            activity.getSupportFragmentManager().beginTransaction()
                    .replace(android.R.id.content, new HeartFragment()).commitNow();
        });
        settled(scenario);
        return scenario;
    }

    private void settled(ActivityScenario<DiaryTestHostActivity> scenario) {
        HeartViewModel[] model = new HeartViewModel[1];
        scenario.onActivity(activity -> model[0] = new androidx.lifecycle.ViewModelProvider(
            activity.getSupportFragmentManager().findFragmentById(android.R.id.content)).get(HeartViewModel.class));
        HeartTestAwait.submission(model[0]);
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
    }

    private void fill(String pulse, String upper, String lower) {
        HeartComposeActions.input(compose, R.id.hearbeat, pulse);
        HeartComposeActions.input(compose, R.id.systola, upper);
        HeartComposeActions.input(compose, R.id.dyastola, lower);
    }
    @Test public void thresholdEdgesAreInclusiveAndOnlyProblematicFieldsAreHighlighted() {
        try (ActivityScenario<DiaryTestHostActivity> scenario = launch()) {
            int[][] cases = {
                {49,120,80,1,0,0}, {50,120,80,0,0,0}, {90,120,80,0,0,0}, {91,120,80,1,0,0},
                {72,89,80,0,1,0}, {72,90,80,0,0,0}, {72,130,80,0,0,0}, {72,131,80,0,1,0},
                {72,120,49,0,0,1}, {72,120,50,0,0,0}, {72,120,90,0,0,0}, {72,120,91,0,0,1},
                {91,131,49,1,1,1}, {49,89,91,1,1,1}
            };
            for (int[] input : cases) {
                fill(""+input[0], ""+input[1], ""+input[2]);
                HeartComposeActions.click(compose,R.id.buttonAddHeart); settled(scenario);
                assertEquals(input[3]==1,HeartComposeActions.error(compose));
                assertEquals(input[4]==1,HeartComposeActions.warningBorder(compose,R.id.systola));
                assertEquals(input[5]==1,HeartComposeActions.warningBorder(compose,R.id.dyastola));
                assertEquals(input[4]+input[5]>0,HeartComposeActions.exists(compose,R.id.pressureWarning));
                java.util.List<String> expected=new java.util.ArrayList<>();
                if(input[4]==1) expected.add(input[1]<90?"Значение ниже нормы":"Значение выше нормы");
                if(input[5]==1) expected.add(input[2]<50?"Значение ниже нормы":"Значение выше нормы");
                assertEquals(String.join("\n",expected),HeartComposeActions.text(compose,R.id.pressureWarning));
            }
        }
    }
    @Test public void editingAnyInputOrArmClearsAllWarningsUntilTheNextRecordClick() {
        try (ActivityScenario<DiaryTestHostActivity> scenario = launch()) {
            for (int id : new int[]{R.id.hearbeat,R.id.systola,R.id.dyastola,R.id.armEnum}) {
                fill("91","131","49"); HeartComposeActions.click(compose,R.id.buttonAddHeart); settled(scenario);
                assertTrue(HeartComposeActions.error(compose));
                assertTrue(HeartComposeActions.exists(compose,R.id.pressureWarning));
                if(id==R.id.armEnum) {
                    int[] arm={0}; scenario.onActivity(activity -> arm[0]=((Spinner)activity.findViewById(R.id.armEnum)).getSelectedItemPosition());
                    HeartComposeActions.spinner(compose,scenario,id,1-arm[0]);
                } else HeartComposeActions.input(compose,id,"92");
                settled(scenario);
                assertFalse(HeartComposeActions.error(compose));
                assertFalse(HeartComposeActions.exists(compose,R.id.pressureWarning));
                assertFalse(HeartComposeActions.warningBorder(compose,R.id.systola));
                assertFalse(HeartComposeActions.warningBorder(compose,R.id.dyastola));
            }
        }
    }
    @Test public void pulseWarningAppearsEvenWhenOtherFieldsAreStillEmpty() {
        try (ActivityScenario<DiaryTestHostActivity> scenario = launch()) {
            fill("91","",""); HeartComposeActions.click(compose,R.id.buttonAddHeart);
            assertTrue(HeartComposeActions.error(compose));
            assertFalse(HeartComposeActions.exists(compose,R.id.pressureWarning));
        }
    }
}
