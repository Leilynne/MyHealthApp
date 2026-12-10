package com.example.myhealth;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.core.widget.NestedScrollView;
import androidx.lifecycle.Lifecycle;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry;
import androidx.test.runner.lifecycle.Stage;

import com.example.myhealth.network.ApiClient;
import com.example.myhealth.network.ApiService;
import com.example.myhealth.ui.diary.AddDishDiaryActivity;
import com.example.myhealth.ui.diary.AddMealActivity;
import com.example.myhealth.ui.diary.DiaryDates;
import com.example.myhealth.ui.diary.DiaryFragment;
import com.example.myhealth.ui.registration.RegisterActivity;
import com.google.android.material.datepicker.MaterialDatePicker;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.lang.reflect.Field;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CopyOnWriteArrayList;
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

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static org.junit.Assert.*;

/** All HTTP is intercepted in memory: these tests never call a live backend. */
@RunWith(AndroidJUnit4.class)
public class FoodDiaryHistoryTest {
    private final List<Request> requests = new CopyOnWriteArrayList<>();
    private final Map<LocalDate, List<JsonObject>> diary = new TreeMap<>();
    private SharedPreferences preferences;
    private String originalToken;
    private Field serviceField;
    private Object originalService;
    private final LocalDate today = LocalDate.now();

    @Before
    public void setUp() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        preferences = context.getSharedPreferences("MyHealthPrefs", Context.MODE_PRIVATE);
        originalToken = preferences.getString("auth_token", null);
        preferences.edit().putString("auth_token", "fixture-only").commit();
        diary.put(today, new ArrayList<>(List.of(entry(501, 42, today, 100), entry(502, 43, today, 100))));
        LocalDate yesterday = today.minusDays(1);
        diary.put(yesterday, new ArrayList<>(List.of(entry(601, 42, yesterday, 100), entry(602, 43, yesterday, 100))));
        OkHttpClient client = new OkHttpClient.Builder().addInterceptor(chain -> respond(chain.request())).build();
        ApiService mock = new Retrofit.Builder().baseUrl("https://fixture.invalid/").client(client)
                .addConverterFactory(GsonConverterFactory.create()).build().create(ApiService.class);
        serviceField = ApiClient.class.getDeclaredField("apiService");
        serviceField.setAccessible(true);
        originalService = serviceField.get(null);
        serviceField.set(null, mock);
    }

    @After
    public void tearDown() throws Exception {
        if (serviceField != null) serviceField.set(null, originalService);
        if (preferences != null) {
            SharedPreferences.Editor editor = preferences.edit();
            if (originalToken == null) editor.remove("auth_token"); else editor.putString("auth_token", originalToken);
            editor.commit();
        }
    }

    private ActivityScenario<RegisterActivity> launch() {
        // A neutral existing activity hosts the real fragment, avoiding unrelated start-screen requests.
        ActivityScenario<RegisterActivity> scenario = ActivityScenario.launch(RegisterActivity.class);
        scenario.onActivity(activity -> {
            ((ViewGroup) activity.findViewById(android.R.id.content)).removeAllViews();
            activity.getSupportFragmentManager().beginTransaction()
                    .replace(android.R.id.content, new DiaryFragment(), "fixture-diary").commitNow();
        });
        await(() -> rowCount(scenario) == 2);
        return scenario;
    }

    @Test
    public void selectedDaySurvivesRecreationAndPickerRestoration() {
        try (ActivityScenario<RegisterActivity> scenario = launch()) {
            scenario.onActivity(activity -> activity.findViewById(R.id.diaryPreviousDay).performClick());
            String yesterday = today.minusDays(1).toString();
            await(() -> requests.stream().anyMatch(r -> yesterday.equals(r.url().queryParameter("date"))));
            scenario.recreate();
            await(() -> rowCount(scenario) == 2);
            scenario.onActivity(activity -> {
                assertEquals(DiaryDates.display(today.minusDays(1)), ((TextView) activity.findViewById(R.id.diaryDate)).getText().toString());
                activity.findViewById(R.id.diaryDate).performClick();
                activity.getSupportFragmentManager().executePendingTransactions();
            });
            scenario.recreate();
            scenario.onActivity(activity -> {
                DiaryFragment fragment = (DiaryFragment) activity.getSupportFragmentManager().findFragmentByTag("fixture-diary");
                MaterialDatePicker<?> picker = (MaterialDatePicker<?>) fragment.getChildFragmentManager().findFragmentByTag("diary-day");
                assertNotNull(picker);
                picker.requireView().findViewById(com.google.android.material.R.id.confirm_button).performClick();
            });
            assertEquals(Lifecycle.State.RESUMED, scenario.getState());
        }
    }

    @Test
    public void deletingOneEntryKeepsTheOtherBreakfastEntryAndRefreshesTotals() {
        try (ActivityScenario<RegisterActivity> scenario = launch()) {
            scenario.onActivity(activity -> ((LinearLayout) activity.findViewById(R.id.mealEntriesMorning))
                    .getChildAt(0).findViewById(R.id.deleteFoodIntake).performClick());
            onView(withText(R.string.diary_delete)).inRoot(androidx.test.espresso.matcher.RootMatchers.isDialog()).perform(click());
            await(() -> rowCount(scenario) == 1);
            assertTrue(requests.stream().anyMatch(r -> "DELETE".equals(r.method())
                    && "/api/food-intake/501".equals(r.url().encodedPath()) && r.url().query() == null));
            await(() -> text(scenario, R.id.mealSummaryMorning).contains("100"));
            scenario.onActivity(activity -> {
                LinearLayout entries = activity.findViewById(R.id.mealEntriesMorning);
                assertTrue(((TextView) entries.getChildAt(0).findViewById(R.id.foodIntakeLabel)).getText().toString().contains("Яблоко"));
            });
        }
    }

    @Test
    public void rangePickerUsesExplicitBoundsAndRendersCalories() throws Exception {
        try (ActivityScenario<RegisterActivity> scenario = launch()) {
            scenario.onActivity(activity -> ((Spinner) activity.findViewById(R.id.timeForDishTv)).setSelection(1));
            String first = today.minusDays(6).toString();
            await(() -> requests.stream().anyMatch(r -> first.equals(r.url().queryParameter("dateFrom"))));
            scenario.onActivity(activity -> {
                activity.findViewById(R.id.nutrientsDateRange).performClick();
                DiaryFragment fragment = (DiaryFragment) activity.getSupportFragmentManager().findFragmentByTag("fixture-diary");
                fragment.getChildFragmentManager().executePendingTransactions();
                MaterialDatePicker<?> picker = (MaterialDatePicker<?>) fragment.getChildFragmentManager().findFragmentByTag("diary-range");
                picker.requireView().findViewById(com.google.android.material.R.id.confirm_button).performClick();
            });
            await(() -> text(scenario, R.id.nutrientsCalories).contains("600"));
            assertTrue(requests.stream().filter(r -> r.url().encodedPath().endsWith("/nutrients"))
                    .allMatch(r -> r.url().queryParameter("period") == null));
            scenario.recreate();
            await(() -> rowCount(scenario) == 2);
            scenario.onActivity(activity -> {
                assertEquals(3, ((Spinner) activity.findViewById(R.id.timeForDishTv)).getSelectedItemPosition());
                assertTrue(((TextView) activity.findViewById(R.id.nutrientsDateRange)).getText().toString()
                        .contains(DiaryDates.display(today.minusDays(6))));
            });
            saveScreenshots(scenario);
        }
    }

    @Test
    public void addingAPortionPreservesTheSelectedDayAcrossBothActivities() {
        try (ActivityScenario<RegisterActivity> scenario = launch()) {
            scenario.onActivity(activity -> {
                activity.findViewById(R.id.diaryPreviousDay).performClick();
                activity.findViewById(R.id.btnAddMorning).performClick();
            });
            await(() -> resumed(AddMealActivity.class) != null);
            await(() -> {
                boolean[] ready = {false};
                InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                    AddMealActivity activity = resumedOnMain(AddMealActivity.class);
                    if (activity != null) ready[0] = ((androidx.recyclerview.widget.RecyclerView) activity.findViewById(R.id.rvDishes)).getChildCount() > 0;
                });
                return ready[0];
            });
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                AddMealActivity activity = resumedOnMain(AddMealActivity.class);
                ((androidx.recyclerview.widget.RecyclerView) activity.findViewById(R.id.rvDishes)).getChildAt(0).performClick();
            });
            await(() -> resumed(AddDishDiaryActivity.class) != null);
            await(() -> requests.stream().anyMatch(r -> r.url().encodedPath().equals("/api/food/42")));
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                AddDishDiaryActivity activity = resumedOnMain(AddDishDiaryActivity.class);
                assertTrue(((TextView) activity.findViewById(R.id.foodDiaryDate)).getText().toString()
                        .contains(DiaryDates.display(today.minusDays(1))));
                ((TextView) activity.findViewById(R.id.editTextNumber)).setText("150");
            });
            await(() -> {
                boolean[] enabled = {false};
                InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                    AddDishDiaryActivity activity = resumedOnMain(AddDishDiaryActivity.class);
                    enabled[0] = activity != null && activity.findViewById(R.id.saveNewDish).isEnabled();
                });
                return enabled[0];
            });
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> resumedOnMain(AddDishDiaryActivity.class).findViewById(R.id.saveNewDish).performClick());
            await(() -> requests.stream().anyMatch(r -> "POST".equals(r.method())));
            Request create = requests.stream().filter(r -> "POST".equals(r.method())).findFirst().get();
            try {
                Buffer body = new Buffer();
                create.body().writeTo(body);
                assertEquals(today.minusDays(1).toString(), JsonParser.parseString(body.readUtf8()).getAsJsonObject().get("date").getAsString());
            } catch (IOException error) { throw new AssertionError(error); }
            await(() -> rowCount(scenario) == 3);
        }
    }

    private int rowCount(ActivityScenario<RegisterActivity> scenario) {
        int[] count = {0};
        scenario.onActivity(activity -> {
            LinearLayout entries = activity.findViewById(R.id.mealEntriesMorning);
            count[0] = entries == null ? 0 : entries.getChildCount();
        });
        return count[0];
    }

    private String text(ActivityScenario<RegisterActivity> scenario, int id) {
        String[] value = {""};
        scenario.onActivity(activity -> value[0] = ((TextView) activity.findViewById(id)).getText().toString());
        return value[0];
    }

    private <T extends android.app.Activity> T resumed(Class<T> type) {
        Object[] result = {null};
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> result[0] = resumedOnMain(type));
        return type.cast(result[0]);
    }

    private <T extends android.app.Activity> T resumedOnMain(Class<T> type) {
        for (android.app.Activity activity : ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)) {
            if (type.isInstance(activity)) return type.cast(activity);
        }
        return null;
    }

    private void await(BooleanSupplier condition) {
        long end = android.os.SystemClock.elapsedRealtime() + 8000;
        while (android.os.SystemClock.elapsedRealtime() < end) {
            if (condition.getAsBoolean()) return;
            android.os.SystemClock.sleep(50);
        }
        fail("Timed out waiting for diary UI");
    }

    private synchronized Response respond(Request request) throws IOException {
        requests.add(request);
        String path = request.url().encodedPath();
        String json;
        int status = 200;
        if (path.equals("/api/food-intake") && request.method().equals("GET")) {
            LocalDate day = LocalDate.parse(request.url().queryParameter("date"));
            json = new Gson().toJson(Map.of("totalItems",diary.getOrDefault(day,List.of()).size(),"member", diary.getOrDefault(day, List.of())));
        } else if (path.equals("/api/food-intake") && request.method().equals("POST")) {
            Buffer buffer = new Buffer();
            request.body().writeTo(buffer);
            JsonObject input = JsonParser.parseString(buffer.readUtf8()).getAsJsonObject();
            LocalDate day = LocalDate.parse(input.get("date").getAsString());
            JsonObject created = entry(700, input.get("foodId").getAsInt(), day, input.get("amount").getAsInt());
            diary.computeIfAbsent(day, key -> new ArrayList<>()).add(created);
            json = created.toString();
            status = 201;
        } else if (path.startsWith("/api/food-intake/") && request.method().equals("DELETE")) {
            int id = Integer.parseInt(path.substring(path.lastIndexOf('/') + 1));
            diary.values().forEach(items -> items.removeIf(item -> item.get("id").getAsInt() == id));
            json = "";
            status = 204;
        } else if (path.equals("/api/food-intake/nutrients")) {
            LocalDate from = LocalDate.parse(request.url().queryParameter("dateFrom"));
            LocalDate to = LocalDate.parse(request.url().queryParameter("dateTo"));
            double calories = 0, proteins = 0, fats = 0, carbs = 0;
            for (Map.Entry<LocalDate, List<JsonObject>> day : diary.entrySet()) {
                if (day.getKey().isBefore(from) || day.getKey().isAfter(to)) continue;
                for (JsonObject item : day.getValue()) {
                    JsonObject food = food(item.get("foodId").getAsInt());
                    double factor = item.get("amount").getAsDouble() / 100;
                    calories += food.get("calories").getAsDouble() * factor;
                    proteins += food.get("proteins").getAsDouble() * factor;
                    fats += food.get("fats").getAsDouble() * factor;
                    carbs += food.get("carbohydrates").getAsDouble() * factor;
                }
            }
            json = new Gson().toJson(Map.of("totalCalories", (int) calories, "totalProteins", proteins,
                    "totalFats", fats, "totalCarbohydrates", carbs));
        } else if (path.equals("/api/food")) {
            json = new Gson().toJson(Map.of("totalItems",1,"member", List.of(food(42))));
        } else if (path.startsWith("/api/food/")) {
            json = food(Integer.parseInt(path.substring(path.lastIndexOf('/') + 1))).toString();
        } else throw new IOException("Unexpected fixture request: " + request.url());
        return new Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(status).message("Fixture")
                .body(ResponseBody.create(MediaType.get("application/json"), json)).build();
    }

    private JsonObject food(int id) {
        return new Gson().toJsonTree(Map.of("id", id, "name", id == 42 ? "Каша" : "Яблоко",
                "calories", id == 42 ? 200 : 100, "proteins", id == 42 ? 10 : 2,
                "fats", id == 42 ? 5 : 1, "carbohydrates", id == 42 ? 25 : 20)).getAsJsonObject();
    }

    private JsonObject entry(int id, int foodId, LocalDate date, int amount) {
        return new Gson().toJsonTree(Map.of("id", id, "foodId", foodId, "foodName", foodId == 42 ? "Каша" : "Яблоко",
                "type", "breakfast", "date", date.toString(), "amount", amount)).getAsJsonObject();
    }

    private void saveScreenshots(ActivityScenario<RegisterActivity> scenario) throws Exception {
        scenario.onActivity(activity -> {
            snapshot(activity.getWindow().getDecorView(), new File(activity.getCacheDir(), "diary-history-day.png"));
            DiaryFragment fragment = (DiaryFragment) activity.getSupportFragmentManager().findFragmentByTag("fixture-diary");
            ((NestedScrollView) fragment.requireView()).fullScroll(View.FOCUS_DOWN);
        });
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        scenario.onActivity(activity -> snapshot(activity.getWindow().getDecorView(), new File(activity.getCacheDir(), "diary-history-summary.png")));
    }

    private void snapshot(View view, File file) {
        Bitmap bitmap = Bitmap.createBitmap(view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888);
        view.draw(new Canvas(bitmap));
        try (FileOutputStream stream = new FileOutputStream(file)) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream);
        } catch (IOException error) { throw new AssertionError(error); }
        bitmap.recycle();
    }
}
