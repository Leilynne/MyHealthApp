package com.example.myhealth;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.matcher.RootMatchers.isDialog;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static org.junit.Assert.*;

import android.view.*;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import com.example.myhealth.network.*;
import com.example.myhealth.ui.activity.WeightDiaryFragment;
import com.example.myhealth.ui.heart.HeartDiaryFragment;
import com.example.myhealth.testing.DiaryTestHostActivity;
import com.google.gson.*;
import java.lang.reflect.Field;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;
import okhttp3.*;
import org.junit.*;
import org.junit.runner.RunWith;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;

@RunWith(AndroidJUnit4.class)
public class PagedDiaryInteractionTest {
    private Field field;
    private Object original;
    private final List<Integer> records = new CopyOnWriteArrayList<>();
    private final List<Request> requests = new CopyOnWriteArrayList<>();
    private volatile boolean failDelete;
    @Before
    public void setup() throws Exception {
        for (int i = 1; i <= 31; i++) records.add(i);
        ApiService api =
                new Retrofit.Builder()
                        .baseUrl("https://fixture.invalid/")
                        .client(new OkHttpClient.Builder()
                                        .addInterceptor(chain -> {
                                            Request request = chain.request();
                                            requests.add(request);
                                            JsonObject body = new JsonObject();
                                            int code = 200;
                                            if (request.method().equals("DELETE")) {
                                                if (failDelete)
                                                    code = 503;
                                                else {
                                                    records.remove(Integer.valueOf(
                                                            request.url().pathSegments().get(2)));
                                                    code = 204;
                                                }
                                            } else {
                                                assertEquals("30",
                                                        request.url().queryParameter(
                                                                "itemsPerPage"));
                                                int page = Integer.parseInt(
                                                        request.url().queryParameter("page"));
                                                JsonArray rows = new JsonArray();
                                                List<Integer> snapshot = new ArrayList<>(records);
                                                for (int i = (page - 1) * 30;
                                                        i < Math.min(page * 30, snapshot.size());
                                                        i++) {
                                                    JsonObject row = new JsonObject();
                                                    row.addProperty("id", snapshot.get(i));
                                                    row.addProperty("weight", 72.5);
                                                    row.addProperty(
                                                            "datetime", "2026-12-10T12:00:00Z");
                                                    row.addProperty("arm", "left");
                                                    row.addProperty("heartbeat", 72);
                                                    row.addProperty("systola", 120);
                                                    row.addProperty("diastola", 80);
                                                    rows.add(row);
                                                }
                                                body.add("member", rows);
                                                body.addProperty("totalItems", snapshot.size());
                                            }
                                            return new Response.Builder()
                                                    .request(request)
                                                    .protocol(Protocol.HTTP_1_1)
                                                    .code(code)
                                                    .message("Fixture")
                                                    .body(ResponseBody.create(
                                                            MediaType.get("application/json"),
                                                            code == 204 ? "" : body.toString()))
                                                    .build();
                                        })
                                        .build())
                        .addConverterFactory(GsonConverterFactory.create())
                        .build()
                        .create(ApiService.class);
        field = ApiClient.class.getDeclaredField("apiService");
        field.setAccessible(true);
        original = field.get(null);
        field.set(null, api);
    }
    @After
    public void cleanup() throws Exception {
        field.set(null, original);
    }
    @Test
    public void weightDeletionHandlesCancelFailureAndLastPage() {
        check(new WeightDiaryFragment(), R.id.weightDiaryRecyclerView);
    }
    @Test
    public void heartDeletionHandlesCancelFailureAndLastPage() {
        check(new HeartDiaryFragment(), R.id.heartDiaryRecyclerView);
    }
    private void check(Fragment fragment, int listId) {
        try (ActivityScenario<DiaryTestHostActivity> scenario =
                        ActivityScenario.launch(DiaryTestHostActivity.class)) {
            scenario.onActivity(activity -> {
                ((ViewGroup) activity.findViewById(R.id.diaryTestContainer)).removeAllViews();
                activity.getSupportFragmentManager()
                        .beginTransaction()
                        .replace(R.id.diaryTestContainer, fragment)
                        .commitNow();
            });
            await(() -> count(scenario, listId) == 30);
            assertEquals(1, requests.size());
            scenario.onActivity(activity -> activity.findViewById(R.id.pageNext).performClick());
            await(() -> count(scenario, listId) == 1);
            scenario.onActivity(
                    activity -> activity.findViewById(R.id.deleteMeasurement).performClick());
            onView(withText(R.string.diary_cancel)).inRoot(isDialog()).perform(click());
            assertEquals(0, deletes());
            failDelete = true;
            scenario.onActivity(
                    activity -> activity.findViewById(R.id.deleteMeasurement).performClick());
            onView(withText(R.string.diary_delete)).inRoot(isDialog()).perform(click());
            await(() -> deletes() == 1 && deleteEnabled(scenario));
            assertEquals(1, count(scenario, listId));
            failDelete = false;
            scenario.onActivity(
                    activity -> activity.findViewById(R.id.deleteMeasurement).performClick());
            onView(withText(R.string.diary_delete)).inRoot(isDialog()).perform(click());
            await(() -> count(scenario, listId) == 30);
            assertEquals(2, deletes());
            assertEquals(30, records.size());
            assertFalse(records.contains(31));
        }
    }
    private int deletes() {
        return (int) requests.stream().filter(r -> r.method().equals("DELETE")).count();
    }
    private int count(ActivityScenario<DiaryTestHostActivity> scenario, int id) {
        int[] result = {-1};
        scenario.onActivity(a -> {
            RecyclerView list = a.findViewById(id);
            if (list != null)
                result[0] = list.getAdapter().getItemCount();
        });
        return result[0];
    }
    private boolean deleteEnabled(ActivityScenario<DiaryTestHostActivity> scenario) {
        boolean[] result = {false};
        scenario.onActivity(a -> {
            View v = a.findViewById(R.id.deleteMeasurement);
            result[0] = v != null && v.isEnabled();
        });
        return result[0];
    }
    private void await(BooleanSupplier condition) {
        long end = android.os.SystemClock.elapsedRealtime() + 8000;
        while (android.os.SystemClock.elapsedRealtime() < end) {
            if (condition.getAsBoolean())
                return;
            android.os.SystemClock.sleep(40);
        }
        assertTrue(condition.getAsBoolean());
    }
}
