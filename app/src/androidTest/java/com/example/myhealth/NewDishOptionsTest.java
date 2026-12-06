package com.example.myhealth;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.View;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.example.myhealth.network.ApiClient;
import com.example.myhealth.network.ApiService;
import com.example.myhealth.ui.diary.NewCustomDishActivity;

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
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;

import static org.junit.Assert.*;

/** Control each HTTP completion independently to reproduce the false retry button. */
@RunWith(AndroidJUnit4.class)
public class NewDishOptionsTest {
    private final CountDownLatch brandsGate = new CountDownLatch(1);
    private final CountDownLatch categoriesGate = new CountDownLatch(1);
    private final AtomicInteger brandRequests = new AtomicInteger();
    private final AtomicInteger categoryRequests = new AtomicInteger();
    private final AtomicInteger saveRequests = new AtomicInteger();
    private volatile boolean failFirstCategory;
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
        brandsGate.countDown();
        categoriesGate.countDown();
        if (serviceField != null) serviceField.set(null, originalService);
        if (preferences != null) {
            SharedPreferences.Editor editor = preferences.edit();
            if (originalToken == null) editor.remove("auth_token"); else editor.putString("auth_token", originalToken);
            editor.commit();
        }
    }

    @Test
    public void brandsFinishingFirstDoNotShowRetryWhileCategoriesArePending() {
        checkCompletionOrder(true);
    }

    @Test
    public void categoriesFinishingFirstDoNotShowRetryWhileBrandsArePending() {
        checkCompletionOrder(false);
    }

    private void checkCompletionOrder(boolean brandsFirst) {
        try (ActivityScenario<NewCustomDishActivity> scenario = ActivityScenario.launch(NewCustomDishActivity.class)) {
            await(() -> brandRequests.get() == 1 && categoryRequests.get() == 1);
            assertLoading(scenario);
            if (brandsFirst) brandsGate.countDown(); else categoriesGate.countDown();
            int first = brandsFirst ? R.id.brandSpinner : R.id.categorySpinner;
            await(() -> optionCount(scenario, first) > 0);
            assertLoading(scenario);
            if (brandsFirst) categoriesGate.countDown(); else brandsGate.countDown();
            await(() -> enabled(scenario, R.id.saveNewCustomDish));
            scenario.onActivity(activity -> {
                assertEquals(View.GONE, activity.findViewById(R.id.retryOptions).getVisibility());
                assertEquals(View.GONE, activity.findViewById(R.id.optionsProgress).getVisibility());
                assertEquals(View.GONE, activity.findViewById(R.id.optionsStatus).getVisibility());
            });
        }
    }

    @Test
    public void actualFailureOffersRetryOnlyAfterLoadingAndKeepsTheSuccessfulList() {
        failFirstCategory = true;
        try (ActivityScenario<NewCustomDishActivity> scenario = ActivityScenario.launch(NewCustomDishActivity.class)) {
            await(() -> brandRequests.get() == 1 && categoryRequests.get() == 1);
            categoriesGate.countDown();
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            assertLoading(scenario);
            brandsGate.countDown();
            await(() -> visible(scenario, R.id.retryOptions));
            scenario.onActivity(activity -> {
                assertFalse(activity.findViewById(R.id.saveNewCustomDish).isEnabled());
                assertEquals(View.GONE, activity.findViewById(R.id.optionsProgress).getVisibility());
                ((TextView) activity.findViewById(R.id.nameDish)).setText("Сохранённое название");
                ((Spinner) activity.findViewById(R.id.brandSpinner)).setSelection(1);
                activity.findViewById(R.id.retryOptions).performClick();
            });
            await(() -> enabled(scenario, R.id.saveNewCustomDish));
            scenario.onActivity(activity -> {
                assertEquals(View.GONE, activity.findViewById(R.id.retryOptions).getVisibility());
                assertEquals("Сохранённое название", ((TextView) activity.findViewById(R.id.nameDish)).getText().toString());
                assertEquals(1, ((Spinner) activity.findViewById(R.id.brandSpinner)).getSelectedItemPosition());
            });
            assertEquals(1, brandRequests.get());
            assertEquals(2, categoryRequests.get());
        }
    }

    @Test
    public void savingFailureReenablesSaveWithoutOfferingAnOptionsRetry() {
        brandsGate.countDown();
        categoriesGate.countDown();
        try (ActivityScenario<NewCustomDishActivity> scenario = ActivityScenario.launch(NewCustomDishActivity.class)) {
            await(() -> enabled(scenario, R.id.saveNewCustomDish));
            scenario.onActivity(activity -> {
                ((TextView) activity.findViewById(R.id.nameDish)).setText("Тестовое блюдо");
                ((TextView) activity.findViewById(R.id.caloriesInput)).setText("200");
                ((TextView) activity.findViewById(R.id.proteinsInput)).setText("10");
                ((TextView) activity.findViewById(R.id.fatsInput)).setText("5");
                ((TextView) activity.findViewById(R.id.carbsInput)).setText("25");
                activity.findViewById(R.id.saveNewCustomDish).performClick();
            });
            await(() -> saveRequests.get() == 1 && enabled(scenario, R.id.saveNewCustomDish));
            scenario.onActivity(activity -> {
                assertEquals(View.GONE, activity.findViewById(R.id.retryOptions).getVisibility());
                assertEquals("Тестовое блюдо", ((TextView) activity.findViewById(R.id.nameDish)).getText().toString());
            });
            assertEquals(1, brandRequests.get());
            assertEquals(1, categoryRequests.get());
        }
    }

    private void assertLoading(ActivityScenario<NewCustomDishActivity> scenario) {
        scenario.onActivity(activity -> {
            assertEquals(View.GONE, activity.findViewById(R.id.retryOptions).getVisibility());
            assertEquals(View.VISIBLE, activity.findViewById(R.id.optionsProgress).getVisibility());
            assertFalse(activity.findViewById(R.id.saveNewCustomDish).isEnabled());
        });
    }

    private int optionCount(ActivityScenario<NewCustomDishActivity> scenario, int id) {
        int[] value = {0};
        scenario.onActivity(activity -> value[0] = ((Spinner) activity.findViewById(id)).getCount());
        return value[0];
    }

    private boolean visible(ActivityScenario<NewCustomDishActivity> scenario, int id) {
        boolean[] value = {false};
        scenario.onActivity(activity -> value[0] = activity.findViewById(id).getVisibility() == View.VISIBLE);
        return value[0];
    }

    private boolean enabled(ActivityScenario<NewCustomDishActivity> scenario, int id) {
        boolean[] value = {false};
        scenario.onActivity(activity -> value[0] = activity.findViewById(id).isEnabled());
        return value[0];
    }

    private void await(BooleanSupplier condition) {
        long deadline = android.os.SystemClock.elapsedRealtime() + 5000;
        while (android.os.SystemClock.elapsedRealtime() < deadline) {
            if (condition.getAsBoolean()) return;
            android.os.SystemClock.sleep(30);
        }
        fail("Timed out waiting for form state");
    }

    private Response respond(Request request) throws IOException {
        String path = request.url().encodedPath();
        String body;
        int status = 200;
        if (path.equals("/api/brand")) {
            brandRequests.incrementAndGet();
            waitFor(brandsGate);
            body = "{\"member\":[{\"id\":1,\"name\":\"Первый бренд\"},{\"id\":2,\"name\":\"Второй бренд\"}]}";
        } else if (path.equals("/api/category")) {
            int attempt = categoryRequests.incrementAndGet();
            waitFor(categoriesGate);
            if (failFirstCategory && attempt == 1) { status = 503; body = "{}"; }
            else body = "{\"member\":[{\"id\":3,\"name\":\"Категория\"}]}";
        } else if (path.equals("/api/food") && request.method().equals("POST")) {
            saveRequests.incrementAndGet();
            status = 503;
            body = "{}";
        } else throw new IOException("Unexpected fixture request: " + request.url());
        return new Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(status).message("Fixture")
                .body(ResponseBody.create(MediaType.get("application/json"), body)).build();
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
