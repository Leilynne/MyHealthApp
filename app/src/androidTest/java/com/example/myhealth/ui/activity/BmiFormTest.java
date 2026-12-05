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
import com.example.myhealth.network.ApiClient;
import com.example.myhealth.network.ApiService;
import com.example.myhealth.ui.registration.RegisterActivity;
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
    private final CountDownLatch profileGate = new CountDownLatch(1);
    private final CountDownLatch saveGate = new CountDownLatch(1);
    private final AtomicInteger saves = new AtomicInteger();
    private volatile JsonObject savedBody;
    private volatile boolean failSaving;
    private SharedPreferences preferences;
    private String originalToken;
    private Field serviceField;
    private Object originalService;

    @Before
    public void setUp() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        preferences = context.getSharedPreferences("MyHealthPrefs", Context.MODE_PRIVATE);
        originalToken = preferences.getString("auth_token", null);
        preferences.edit().putString("auth_token", "fixture-only").commit();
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
        if (originalToken == null) editor.remove("auth_token"); else editor.putString("auth_token", originalToken);
        editor.commit();
    }

    private ActivityScenario<RegisterActivity> launch() {
        ActivityScenario<RegisterActivity> scenario = ActivityScenario.launch(RegisterActivity.class);
        scenario.onActivity(activity -> {
            ((ViewGroup) activity.findViewById(android.R.id.content)).removeAllViews();
            activity.getSupportFragmentManager().beginTransaction()
                    .replace(android.R.id.content, new ActivityFragment()).commitNow();
        });
        return scenario;
    }

    @Test
    public void valuesArePlainTextAndBmiUpdatesWhenHeightArrivesAfterTyping() {
        try (ActivityScenario<RegisterActivity> scenario = launch()) {
            scenario.onActivity(activity -> {
                assertFalse(activity.findViewById(R.id.viewTargetWeight) instanceof EditText);
                assertFalse(activity.findViewById(R.id.myIMT) instanceof EditText);
                ((TextView) activity.findViewById(R.id.myWeightEdit)).setText("100");
                assertEquals("—", ((TextView) activity.findViewById(R.id.myIMT)).getText().toString());
                assertEquals(View.GONE, activity.findViewById(R.id.bmiCategory).getVisibility());
            });
            profileGate.countDown();
            await(() -> text(scenario, R.id.bmiCategory).equals("Предожирение"));
            scenario.onActivity(activity -> {
                assertEquals("75.5 кг", ((TextView) activity.findViewById(R.id.viewTargetWeight)).getText().toString());
                assertEquals(String.format(java.util.Locale.getDefault(), "%.1f", 25.0), ((TextView) activity.findViewById(R.id.myIMT)).getText().toString());
                assertTrue(activity.findViewById(R.id.buttonAddWeight).isEnabled());
                View root = activity.getWindow().getDecorView();
                android.graphics.Bitmap bitmap = android.graphics.Bitmap.createBitmap(root.getWidth(), root.getHeight(), android.graphics.Bitmap.Config.ARGB_8888);
                root.draw(new android.graphics.Canvas(bitmap));
                try (java.io.FileOutputStream output = new java.io.FileOutputStream(new java.io.File(activity.getCacheDir(), "bmi-card.png"))) {
                    bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, output);
                } catch (IOException error) { throw new AssertionError(error); }
                bitmap.recycle();
                ((TextView) activity.findViewById(R.id.myWeightEdit)).setText("");
                assertEquals(View.GONE, activity.findViewById(R.id.bmiCategory).getVisibility());
                assertEquals("—", ((TextView) activity.findViewById(R.id.myIMT)).getText().toString());
            });
        }
    }

    @Test
    public void recordButtonSavesFractionalWeightAndPreventsDuplicateRequests() {
        profileGate.countDown();
        try (ActivityScenario<RegisterActivity> scenario = launch()) {
            scenario.onActivity(activity -> {
                ((TextView) activity.findViewById(R.id.myWeightEdit)).setText("72,5");
                activity.findViewById(R.id.buttonAddWeight).performClick();
                activity.findViewById(R.id.buttonAddWeight).performClick();
            });
            await(() -> saves.get() == 1);
            scenario.onActivity(activity -> {
                assertFalse(activity.findViewById(R.id.buttonAddWeight).isEnabled());
                assertFalse(activity.findViewById(R.id.myWeightEdit).isEnabled());
            });
            assertEquals(72.5, savedBody.get("weight").getAsDouble(), 0);
            saveGate.countDown();
            await(() -> text(scenario, R.id.weightSaveStatus).equals("Вес записан"));
            scenario.onActivity(activity -> assertTrue(activity.findViewById(R.id.buttonAddWeight).isEnabled()));
            assertEquals(1, saves.get());
        }
    }

    @Test
    public void invalidWeightIsRejectedAndFailedSavingCanBeRetried() {
        profileGate.countDown();
        saveGate.countDown();
        failSaving = true;
        try (ActivityScenario<RegisterActivity> scenario = launch()) {
            scenario.onActivity(activity -> {
                ((TextView) activity.findViewById(R.id.myWeightEdit)).setText("0");
                activity.findViewById(R.id.buttonAddWeight).performClick();
                assertNotNull(((TextInputLayout) activity.findViewById(R.id.weightInput)).getError());
                assertEquals(0, saves.get());
                ((TextView) activity.findViewById(R.id.myWeightEdit)).setText("72.5");
                assertNull(((TextInputLayout) activity.findViewById(R.id.weightInput)).getError());
                activity.findViewById(R.id.buttonAddWeight).performClick();
            });
            await(() -> text(scenario, R.id.weightSaveStatus).contains("Не удалось"));
            scenario.onActivity(activity -> {
                assertTrue(activity.findViewById(R.id.buttonAddWeight).isEnabled());
                assertTrue(activity.findViewById(R.id.myWeightEdit).isEnabled());
                assertEquals("72.5", ((TextView) activity.findViewById(R.id.myWeightEdit)).getText().toString());
                ((TextView) activity.findViewById(R.id.myWeightEdit)).setText("73");
                assertEquals(View.GONE, activity.findViewById(R.id.weightSaveStatus).getVisibility());
            });
        }
    }

    private String text(ActivityScenario<RegisterActivity> scenario, int id) {
        String[] value = {""};
        scenario.onActivity(activity -> value[0] = ((TextView) activity.findViewById(id)).getText().toString());
        return value[0];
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
