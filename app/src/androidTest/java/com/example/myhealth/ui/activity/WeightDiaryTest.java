package com.example.myhealth.ui.activity;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.myhealth.R;
import com.example.myhealth.ActivityComposeActions;
import com.example.myhealth.FoodComposeActions;
import com.example.myhealth.network.ApiClient;
import com.example.myhealth.network.ApiService;
import com.example.myhealth.testing.DiaryTestHostActivity;
import org.junit.*;
import org.junit.runner.RunWith;
import java.lang.reflect.Field;
import java.util.function.BooleanSupplier;
import okhttp3.*;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class WeightDiaryTest {
    @org.junit.Rule public final androidx.compose.ui.test.junit4.ComposeTestRule compose = com.example.myhealth.FoodCatalogComposeActions.rule();

    private SharedPreferences preferences;
    private String originalToken, originalSession;
    private Field serviceField;
    private Object originalService;
    private volatile boolean fail = true;
    private volatile String period;
    private volatile boolean empty;
    private volatile String authorization;

    @Before public void setUp() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        preferences = context.getSharedPreferences("MyHealthPrefs", 0);
        originalToken = preferences.getString("auth_token", null);
        originalSession = preferences.getString("health_session_id", null);
        preferences.edit().putString("auth_token", "weight-fixture").putString("health_session_id", "weight-session").commit();
        ApiService mock = new Retrofit.Builder().baseUrl("https://fixture.invalid/")
                .client(new OkHttpClient.Builder().addInterceptor(chain -> {
                    Request request = chain.request();
                    if (!"/api/weight-parameters".equals(request.url().encodedPath())
                            || !"GET".equals(request.method())) throw new java.io.IOException("Unexpected request");
                    period = request.url().queryParameter("period");
                    authorization = request.header("Authorization");
                    String json = empty ? "{\"totalItems\":0,\"member\":[]}"
                            : "{\"totalItems\":1,\"member\":[{\"id\":1,\"weight\":72.5,\"datetime\":\"" + request.url().queryParameter("datetimeFrom") + "\"}]}";
                    return new Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                            .code(fail ? 503 : 200).message("Fixture")
                            .body(ResponseBody.create(MediaType.get("application/json"), fail ? "{}" : json)).build();
                }).build()).addConverterFactory(GsonConverterFactory.create()).build().create(ApiService.class);
        serviceField = ApiClient.class.getDeclaredField("apiService");
        serviceField.setAccessible(true);
        originalService = serviceField.get(null);
        serviceField.set(null, mock);
    }

    @After public void tearDown() throws Exception {
        if (serviceField != null) serviceField.set(null, originalService);
        SharedPreferences.Editor editor = preferences.edit();
        if (originalSession == null) editor.remove("health_session_id"); else editor.putString("health_session_id", originalSession);
        if (originalToken == null) editor.remove("auth_token"); else editor.putString("auth_token", originalToken);
        editor.commit();
    }

    @Test public void retriesFailurePreservesFractionalWeightOnRecreationAndRefreshesExplicitly() {
        try (ActivityScenario<DiaryTestHostActivity> scenario = ActivityScenario.launch(DiaryTestHostActivity.class)) {
            scenario.onActivity(activity -> {
                ((ViewGroup) activity.findViewById(R.id.diaryTestContainer)).removeAllViews();
                activity.getSupportFragmentManager().beginTransaction()
                        .replace(R.id.diaryTestContainer, new WeightDiaryFragment()).commitNow();
            });
            await(() -> visible(scenario, R.id.pageRetry));
            assertNull(period);
            assertNull(authorization); // The fixture replaces ApiClient including its session interceptor.
            fail = false;
            ActivityComposeActions.click(compose, R.id.pageRetry);
            await(() -> visible(scenario, R.id.weightDiaryValue));
            assertEquals("72.5", ActivityComposeActions.weightText(compose));
            assertTrue(ActivityComposeActions.enabled(compose, R.id.exportWeightPdf));
            assertBelowBar(scenario);
            empty = true;
            scenario.recreate();
            assertEquals("72.5", ActivityComposeActions.weightText(compose));
            scenario.onActivity(activity -> {
                new androidx.lifecycle.ViewModelProvider(activity.getSupportFragmentManager().findFragmentById(R.id.diaryTestContainer))
                    .get(WeightDiaryViewModel.class).retry();
            });
            await(() -> {
                boolean[] empty = {false};
                empty[0] = InstrumentationRegistry.getInstrumentation().getTargetContext().getString(R.string.page_empty).equals(
                        ActivityComposeActions.text(compose, R.id.pageStatus));
                return empty[0];
            });
            assertTrue(ActivityComposeActions.enabled(compose, R.id.exportWeightPdf));
            assertEquals(InstrumentationRegistry.getInstrumentation().getTargetContext().getString(R.string.page_empty),
                        ActivityComposeActions.text(compose, R.id.pageStatus));
            assertEquals(0, ActivityComposeActions.rows(compose, "weight"));

        }
    }

    private boolean visible(ActivityScenario<DiaryTestHostActivity> scenario, int id) {
        return id == R.id.weightDiaryValue ? !ActivityComposeActions.weightText(compose).isEmpty() : ActivityComposeActions.exists(compose, id);
    }
    private void assertBelowBar(ActivityScenario<DiaryTestHostActivity> scenario) {
        int[] bottom = {0};
        scenario.onActivity(activity -> {
            View bar = activity.findViewById(androidx.appcompat.R.id.action_bar);
            int[] point = new int[2]; bar.getLocationOnScreen(point); bottom[0] = point[1] + bar.getHeight();
        });
        ActivityComposeActions.assertBelow(compose, R.id.diaryDateRange, bottom[0]);
    }
    private void await(BooleanSupplier condition) {
        long end = android.os.SystemClock.elapsedRealtime() + 6000;
        while (android.os.SystemClock.elapsedRealtime() < end) {
            if (condition.getAsBoolean()) return;
            android.os.SystemClock.sleep(40);
        }
        org.junit.Assert.fail("Timed out waiting for weight diary");
    }
}
