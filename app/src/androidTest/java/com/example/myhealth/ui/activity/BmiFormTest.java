package com.example.myhealth.ui.activity;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.example.myhealth.R;
import com.example.myhealth.ActivityComposeActions;
import com.example.myhealth.FoodComposeActions;
import com.example.myhealth.network.ApiClient;
import com.example.myhealth.network.ApiService;
import com.example.myhealth.testing.DiaryTestHostActivity;
import com.google.android.material.textfield.TextInputLayout;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.IOException;
import java.lang.reflect.Field;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;
import okio.Buffer;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;

import static org.junit.Assert.*;

/** Real screen with in-memory HTTP responses; no user weight measurements are submitted. */
@RunWith(AndroidJUnit4.class)
public class BmiFormTest {
    @org.junit.Rule public final androidx.compose.ui.test.junit4.ComposeTestRule compose = com.example.myhealth.FoodCatalogComposeActions.rule();

    private final CountDownLatch profileGate = new CountDownLatch(1);
    private final CountDownLatch saveGate = new CountDownLatch(1);
    private final AtomicInteger saves = new AtomicInteger();
    private volatile JsonObject savedBody;
    private volatile boolean failSaving;
    private SharedPreferences preferences;
    private String originalToken;
    private String originalSession;
    private Field serviceField;
    private Object originalService;

    @Before
    public void setUp() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        preferences = context.getSharedPreferences("MyHealthPrefs", Context.MODE_PRIVATE);
        originalToken = preferences.getString("auth_token", null);
        originalSession = preferences.getString("health_session_id", null);
        preferences.edit().putString("auth_token", "fixture-only").putString("health_session_id", "bmi-session").commit();
        ApiService mock = new Retrofit.Builder().baseUrl("https://fixture.invalid/")
                .client(new OkHttpClient.Builder().addInterceptor(chain -> respond(chain.request())).build())
                .addConverterFactory(GsonConverterFactory.create()).build().create(ApiService.class);
        serviceField = ApiClient.class.getDeclaredField("apiService");
        serviceField.setAccessible(true);
        originalService = serviceField.get(null);
        serviceField.set(null, mock);
    }

    @After
    public void tearDown() throws Exception {
        profileGate.countDown();
        saveGate.countDown();
        if (serviceField != null) serviceField.set(null, originalService);
        SharedPreferences.Editor editor = preferences.edit();
        if (originalSession == null) editor.remove("health_session_id"); else editor.putString("health_session_id", originalSession);
        if (originalToken == null) editor.remove("auth_token"); else editor.putString("auth_token", originalToken);
        editor.commit();
    }

    private ActivityScenario<DiaryTestHostActivity> launch() {
        ActivityScenario<DiaryTestHostActivity> scenario = ActivityScenario.launch(DiaryTestHostActivity.class);
        scenario.onActivity(activity -> {
            ((ViewGroup) activity.findViewById(android.R.id.content)).removeAllViews();
            activity.getSupportFragmentManager().beginTransaction()
                    .replace(android.R.id.content, new ActivityFragment()).commitNow();
        });
        return scenario;
    }

    @Test
    public void valuesArePlainTextAndBmiUpdatesWhenHeightArrivesAfterTyping() {
        try (ActivityScenario<DiaryTestHostActivity> scenario = launch()) {
            ActivityComposeActions.readOnly(compose, R.id.viewTargetWeight);
            ActivityComposeActions.readOnly(compose, R.id.myIMT);
            ActivityComposeActions.input(compose, "100");
            assertEquals("—", ActivityComposeActions.text(compose, R.id.myIMT));
            assertFalse(ActivityComposeActions.exists(compose, R.id.bmiCategory));
            profileGate.countDown();
            await(() -> text(scenario, R.id.bmiCategory).equals("Предожирение"));
            assertEquals("75.5 кг", ActivityComposeActions.text(compose, R.id.viewTargetWeight));
            assertEquals(String.format(java.util.Locale.getDefault(), "%.1f", 25.0), ActivityComposeActions.text(compose, R.id.myIMT));
            assertTrue(ActivityComposeActions.enabled(compose, R.id.buttonAddWeight));
            ActivityComposeActions.input(compose, "");
            assertFalse(ActivityComposeActions.exists(compose, R.id.bmiCategory));
            assertEquals("—", ActivityComposeActions.text(compose, R.id.myIMT));
        }
    }

    @Test
    public void recordButtonSavesFractionalWeightAndPreventsDuplicateRequests() {
        profileGate.countDown();
        try (ActivityScenario<DiaryTestHostActivity> scenario = launch()) {
            ActivityComposeActions.input(compose, "72,5");
            ActivityComposeActions.click(compose, R.id.buttonAddWeight);
            ActivityComposeActions.click(compose, R.id.buttonAddWeight);
            await(() -> saves.get() == 1);
            assertFalse(ActivityComposeActions.enabled(compose, R.id.buttonAddWeight));
            assertFalse(ActivityComposeActions.enabled(compose, R.id.myWeightEdit));
            assertEquals(72.5, savedBody.get("weight").getAsDouble(), 0);
            saveGate.countDown();
            await(() -> text(scenario, R.id.weightSaveStatus).equals("Вес записан"));
            assertTrue(ActivityComposeActions.enabled(compose, R.id.buttonAddWeight));
            assertEquals(1, saves.get());
        }
    }

    @Test
    public void invalidWeightIsRejectedAndFailedSavingCanBeRetried() {
        profileGate.countDown();
        saveGate.countDown();
        failSaving = true;
        try (ActivityScenario<DiaryTestHostActivity> scenario = launch()) {
            ActivityComposeActions.input(compose, "0");
            ActivityComposeActions.click(compose, R.id.buttonAddWeight);
            assertTrue(ActivityComposeActions.error(compose));
            scenario.onActivity(activity -> {
                assertEquals(0, saves.get());
            });
            ActivityComposeActions.input(compose, "72.5");
            assertFalse(ActivityComposeActions.error(compose));
            ActivityComposeActions.click(compose, R.id.buttonAddWeight);
            await(() -> text(scenario, R.id.weightSaveStatus).contains("Не удалось"));
            assertTrue(ActivityComposeActions.enabled(compose, R.id.buttonAddWeight));
            assertTrue(ActivityComposeActions.enabled(compose, R.id.myWeightEdit));
            assertEquals("72.5", ActivityComposeActions.text(compose, R.id.myWeightEdit));
            ActivityComposeActions.input(compose, "73");
            assertTrue(ActivityComposeActions.exists(compose, R.id.weightSaveStatus));
        }
    }

    private String text(ActivityScenario<DiaryTestHostActivity> scenario, int id) {
        return ActivityComposeActions.text(compose, id);
    }

    private void await(BooleanSupplier condition) {
        long end = android.os.SystemClock.elapsedRealtime() + 6000;
        while (android.os.SystemClock.elapsedRealtime() < end) {
            if (condition.getAsBoolean()) return;
            android.os.SystemClock.sleep(40);
        }
        fail("Timed out waiting for BMI form");
    }

    private Response respond(Request request) throws IOException {
        String path = request.url().encodedPath();
        String json;
        int status = 200;
        if (path.equals("/api/user/current")) {
            waitFor(profileGate);
            json = "{\"height\":200,\"targetWeight\":75.5}";
        } else if (path.equals("/api/exercise-session/today-total")) {
            json = "{\"totalTodayKcal\":0}";
        } else if (path.equals("/api/exercise-session")) {
            json = "{\"member\":[]}";
        } else if (path.equals("/api/weight-parameters") && request.method().equals("POST")) {
            Buffer buffer = new Buffer();
            request.body().writeTo(buffer);
            savedBody = JsonParser.parseString(buffer.readUtf8()).getAsJsonObject();
            saves.incrementAndGet();
            waitFor(saveGate);
            status = failSaving ? 503 : 201;
            json = failSaving ? "{}" : "{\"weight\":72.5,\"datetime\":\"2026-12-05T12:00:00+00:00\"}";
        } else throw new IOException("Unexpected fixture request: " + request.url());
        return new Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(status).message("Fixture")
                .body(ResponseBody.create(MediaType.get("application/json"), json)).build();
    }

    private void waitFor(CountDownLatch gate) throws IOException {
        try {
            if (!gate.await(8, TimeUnit.SECONDS)) throw new IOException("Fixture gate timed out");
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new IOException(error);
        }
    }
}
