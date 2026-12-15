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
    private SharedPreferences preferences;
    private String originalToken;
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
        preferences.edit().putString("auth_token", "weight-fixture").commit();
        ApiService mock = new Retrofit.Builder().baseUrl("https://fixture.invalid/")
                .client(new OkHttpClient.Builder().addInterceptor(chain -> {
                    Request request = chain.request();
                    if (!"/api/weight-parameters".equals(request.url().encodedPath())
                            || !"GET".equals(request.method())) throw new java.io.IOException("Unexpected request");
                    period = request.url().queryParameter("period");
                    authorization = request.header("Authorization");
                    String json = empty ? "{\"totalItems\":0,\"member\":[]}"
                            : "{\"totalItems\":1,\"member\":[{\"id\":1,\"weight\":72.5,\"datetime\":\"2026-12-05T12:00:00+00:00\"}]}";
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
        if (originalToken == null) editor.remove("auth_token"); else editor.putString("auth_token", originalToken);
        editor.commit();
    }

    @Test public void retriesFailureLoadsFractionalWeightAndReloadsAfterRecreation() {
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
            scenario.onActivity(activity -> activity.findViewById(R.id.pageRetry).performClick());
            await(() -> visible(scenario, R.id.weightDiaryValue));
            scenario.onActivity(activity -> {
                assertEquals("72.5", ((TextView) activity.findViewById(R.id.weightDiaryValue)).getText().toString());
                assertTrue(activity.findViewById(R.id.exportWeightPdf).isEnabled());
                android.view.View toolbar = activity.findViewById(androidx.appcompat.R.id.action_bar);
                android.view.View periodButton = activity.findViewById(R.id.diaryDateRange);
                int[] bar = new int[2], button = new int[2];
                toolbar.getLocationOnScreen(bar);
                periodButton.getLocationOnScreen(button);
                assertTrue("The test host must keep diary buttons below the app bar",
                        button[1] >= bar[1] + toolbar.getHeight());

            });
            empty = true;
            scenario.recreate();
            await(() -> {
                boolean[] empty = {false};
                scenario.onActivity(activity -> empty[0] = activity.getString(R.string.page_empty).equals(
                        ((TextView) activity.findViewById(R.id.pageStatus)).getText().toString()));
                return empty[0];
            });
            scenario.onActivity(activity -> {
                assertTrue(activity.findViewById(R.id.exportWeightPdf).isEnabled());
                assertEquals(activity.getString(R.string.page_empty),
                        ((TextView) activity.findViewById(R.id.pageStatus)).getText().toString());
                assertEquals(0, ((RecyclerView) activity.findViewById(R.id.weightDiaryRecyclerView)).getAdapter().getItemCount());
            });

        }
    }

    private boolean visible(ActivityScenario<DiaryTestHostActivity> scenario, int id) {
        boolean[] result = {false};
        scenario.onActivity(activity -> {
            View view = activity.findViewById(id);
            result[0] = view != null && view.getVisibility() == View.VISIBLE;
        });
        return result[0];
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
