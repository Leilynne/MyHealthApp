package com.example.myhealth;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatDelegate;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.example.myhealth.network.ApiClient;
import com.example.myhealth.network.ApiService;
import com.example.myhealth.network.ExplicitPaginationInterceptor;
import com.example.myhealth.ui.notification.AddLsDiaryActivity;
import com.example.myhealth.ui.notification.MedicationTimeSlot;
import com.example.myhealth.ui.notification.NotificationFragment;
import com.example.myhealth.ui.registration.RegisterActivity;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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

/** In-memory HTTP fixtures only. Never accesses the deployed API or a real user's medicines. */
@RunWith(AndroidJUnit4.class)
public class MedicationScheduleTest {
    private final List<JsonObject> entries = new CopyOnWriteArrayList<>();
    private final List<Request> requests = new CopyOnWriteArrayList<>();
    private SharedPreferences preferences, reminders;
    private Map<String, ?> originalPreferences, originalReminders;
    private Field serviceField;
    private Object originalService;
    private volatile boolean failLoad, failDelete, failSave;
    private int originalNightMode;

    @Before public void setUp() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        preferences = context.getSharedPreferences("MyHealthPrefs", Context.MODE_PRIVATE);
        reminders = context.getSharedPreferences("notification_prefs", Context.MODE_PRIVATE);
        originalPreferences = preferences.getAll();
        originalReminders = reminders.getAll();
        preferences.edit().clear().putString("auth_token", "fixture-only").commit();
        reminders.edit().clear().putInt("morning_time_hour", 8).putInt("morning_time_minute", 15)
                .putInt("lunch_time_hour", 12).putInt("lunch_time_minute", 30).commit();
        entries.add(entry(501, "morning", 11, "Первое лекарство"));
        entries.add(entry(502, "morning", 12, "Второе лекарство с длинным названием и уточнением дозировки"));
        entries.add(entry(503, "noon", 13, "Обеденное лекарство"));
        entries.add(entry(504, "evening", 14, "Вечернее лекарство"));
        OkHttpClient client = new OkHttpClient.Builder().addInterceptor(new ExplicitPaginationInterceptor())
                .addInterceptor(chain -> respond(chain.request())).build();
        ApiService fixture = new Retrofit.Builder().baseUrl("https://fixture.invalid/").client(client)
                .addConverterFactory(GsonConverterFactory.create()).build().create(ApiService.class);
        serviceField = ApiClient.class.getDeclaredField("apiService");
        serviceField.setAccessible(true);
        originalService = serviceField.get(null);
        serviceField.set(null, fixture);
        originalNightMode = AppCompatDelegate.getDefaultNightMode();
    }

    @After public void tearDown() throws Exception {
        if (serviceField != null) serviceField.set(null, originalService);
        restore(preferences, originalPreferences);
        restore(reminders, originalReminders);
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> AppCompatDelegate.setDefaultNightMode(originalNightMode));
    }

    private void restore(SharedPreferences preferences, Map<String, ?> values) {
        if (preferences == null || values == null) return;
        SharedPreferences.Editor editor = preferences.edit().clear();
        for (Map.Entry<String, ?> item : values.entrySet()) {
            Object v = item.getValue();
            if (v instanceof String) editor.putString(item.getKey(), (String) v);
            else if (v instanceof Integer) editor.putInt(item.getKey(), (Integer) v);
            else if (v instanceof Long) editor.putLong(item.getKey(), (Long) v);
            else if (v instanceof Boolean) editor.putBoolean(item.getKey(), (Boolean) v);
            else if (v instanceof Float) editor.putFloat(item.getKey(), (Float) v);
        }
        editor.commit();
    }

    private ActivityScenario<RegisterActivity> launch() {
        ActivityScenario<RegisterActivity> scenario = ActivityScenario.launch(RegisterActivity.class);
        scenario.onActivity(activity -> {
            activity.setTitle(R.string.ls);
            ((ViewGroup) activity.findViewById(android.R.id.content)).removeAllViews();
            activity.getSupportFragmentManager().beginTransaction()
                    .replace(android.R.id.content, new NotificationFragment(), "medicines").commitNow();
        });
        return scenario;
    }

    @Test public void pageIsGroupedAndDeletingOneKeepsOtherMedicinesAndReminders() {
        try (ActivityScenario<RegisterActivity> scenario = launch()) {
            await(() -> rowCount(scenario, R.id.morningCard) == 2);
            assertFalse(requests.stream().anyMatch(r -> "2".equals(r.url().queryParameter("page"))));
            assertEquals(1, rowCount(scenario, R.id.lunchCard));
            assertEquals(1, rowCount(scenario, R.id.dinnerCard));
            scenario.onActivity(activity -> {
                View card = activity.findViewById(R.id.morningCard);
                assertTrue(((TextView) card.findViewById(R.id.reminderTime)).getText().toString().contains("08:15"));
                View time = card.findViewById(R.id.reminderTime), clear = card.findViewById(R.id.clearReminder);
                int[] timeLocation = new int[2], clearLocation = new int[2];
                time.getLocationOnScreen(timeLocation); clear.getLocationOnScreen(clearLocation);
                assertEquals("Clear icon must be centered on the time button",
                        timeLocation[1] + time.getHeight() / 2f, clearLocation[1] + clear.getHeight() / 2f, 1f);
                ((LinearLayout) card.findViewById(R.id.medicineEntries)).getChildAt(0).findViewById(R.id.deleteMedicine).performClick();
            });
            onView(withText(R.string.diary_delete)).inRoot(androidx.test.espresso.matcher.RootMatchers.isDialog()).perform(click());
            await(() -> rowCount(scenario, R.id.morningCard) == 1);
            assertTrue(requests.stream().anyMatch(r -> r.method().equals("DELETE") && r.url().encodedPath().endsWith("/501")));
            assertEquals(1, rowCount(scenario, R.id.lunchCard));
            assertEquals(1, rowCount(scenario, R.id.dinnerCard));
            assertEquals(8, reminders.getInt("morning_time_hour", -1));
            scenario.recreate();
            await(() -> rowCount(scenario, R.id.morningCard) == 1);
            scenario.onActivity(activity -> activity.findViewById(R.id.morningCard).findViewById(R.id.clearReminder).performClick());
            onView(withText(R.string.diary_delete)).inRoot(androidx.test.espresso.matcher.RootMatchers.isDialog()).perform(click());
            assertFalse(reminders.contains("morning_time_hour"));
            assertEquals(12, reminders.getInt("lunch_time_hour", -1));
            assertEquals(1, rowCount(scenario, R.id.morningCard));
        }
    }

    @Test public void failedDeleteKeepsRowAndLoadFailureCanBeRetried() {
        failLoad = true;
        try (ActivityScenario<RegisterActivity> scenario = launch()) {
            await(() -> visible(scenario, R.id.pageRetry));
            failLoad = false;
            scenario.onActivity(activity -> activity.findViewById(R.id.pageRetry).performClick());
            await(() -> rowCount(scenario, R.id.morningCard) == 2);
            failDelete = true;
            scenario.onActivity(activity -> rows(activity.findViewById(R.id.morningCard)).getChildAt(0).findViewById(R.id.deleteMedicine).performClick());
            onView(withText(R.string.diary_delete)).inRoot(androidx.test.espresso.matcher.RootMatchers.isDialog()).perform(click());
            await(() -> requests.stream().anyMatch(r -> r.method().equals("DELETE")));
            await(() -> deleteEnabled(scenario));
            assertEquals(2, rowCount(scenario, R.id.morningCard));
            assertEquals(4, entries.size());
        }
    }

    @Test public void legacyLocalEntryIsPreservedAndRemovedIndependently() {
        preferences.edit().putString("morning_medicine_name", "Старое лекарство")
                .putString("morning_medicine_description", "Старое описание").commit();
        try (ActivityScenario<RegisterActivity> scenario = launch()) {
            await(() -> rowCount(scenario, R.id.morningCard) == 3);
            scenario.onActivity(activity -> {
                View local = rows(activity.findViewById(R.id.morningCard)).getChildAt(2);
                assertEquals(View.VISIBLE, local.findViewById(R.id.legacyMedicineNote).getVisibility());
                local.findViewById(R.id.deleteMedicine).performClick();
            });
            onView(withText(R.string.diary_delete)).inRoot(androidx.test.espresso.matcher.RootMatchers.isDialog()).perform(click());
            await(() -> rowCount(scenario, R.id.morningCard) == 2);
            assertFalse(preferences.contains("morning_medicine_name"));
            assertFalse(requests.stream().anyMatch(r -> r.method().equals("DELETE")));
            assertEquals(4, entries.size());
        }
    }

    @Test public void saveMapsLegacyEveningValueAndDoesNotOverwriteLocalMedicine() {
        assertEquals(MedicationTimeSlot.NOON, MedicationTimeSlot.fromExtra("lunch"));
        assertEquals(MedicationTimeSlot.EVENING, MedicationTimeSlot.fromExtra("dinner"));
        preferences.edit().putString("dinner_medicine_name", "Legacy stays").commit();
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        Intent intent = new Intent(context, AddLsDiaryActivity.class).putExtra("medicine_id", 22)
                .putExtra("medicine_name", "Новое лекарство").putExtra("time_of_day", "dinner");
        failSave = true;
        try (ActivityScenario<AddLsDiaryActivity> scenario = ActivityScenario.launch(intent)) {
            scenario.onActivity(activity -> {
                activity.findViewById(R.id.saveLs).performClick();
                assertFalse(activity.findViewById(R.id.saveLs).isEnabled());
            });
            await(() -> {
                boolean[] enabled = {false};
                scenario.onActivity(activity -> enabled[0] = activity.findViewById(R.id.saveLs).isEnabled());
                return enabled[0];
            });
            assertEquals(4, entries.size());
            failSave = false;
            scenario.onActivity(activity -> activity.findViewById(R.id.saveLs).performClick());
            await(() -> entries.size() == 5);
            assertEquals("evening", entries.get(4).get("timeOfDay").getAsString());
            assertEquals(22, entries.get(4).get("medicineId").getAsInt());
            assertEquals("Legacy stays", preferences.getString("dinner_medicine_name", null));
        }
    }

    @Test public void currentTabSurvivesRecreationAfterLogin() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        Intent intent = new Intent(context, MainActivity.class).putExtra("open_screen", "heart");
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(intent)) {
            scenario.onActivity(activity -> ((com.google.android.material.bottomnavigation.BottomNavigationView)
                    activity.findViewById(R.id.nav_view)).setSelectedItemId(R.id.navigation_notification));
            await(() -> {
                boolean[] loaded = {false};
                scenario.onActivity(activity -> {
                    View card = activity.findViewById(R.id.morningCard);
                    loaded[0] = card != null && rows(card).getChildCount() == 2;
                });
                return loaded[0];
            });
            scenario.recreate();
            scenario.onActivity(activity -> {
                androidx.navigation.NavController controller = androidx.navigation.Navigation.findNavController(
                        activity, R.id.nav_host_fragment_activity_main);
                assertEquals(R.id.navigation_notification, controller.getCurrentDestination().getId());
                assertEquals(R.id.navigation_notification, ((com.google.android.material.bottomnavigation.BottomNavigationView)
                        activity.findViewById(R.id.nav_view)).getSelectedItemId());
            });
        }
    }

    @Test public void notificationTapOpensMedicinePage() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        try (ActivityScenario<RegisterActivity> host = launch()) {
        android.app.NotificationManager manager = context.getSystemService(android.app.NotificationManager.class);
        // POST_NOTIFICATIONS is granted explicitly on the disposable test emulator.
        new com.example.myhealth.ui.notification.NotificationReceiver().onReceive(context,
                new Intent().putExtra("requestCode", 100));
        android.app.Notification[] posted = {null};
        await(() -> {
            for (android.service.notification.StatusBarNotification item : manager.getActiveNotifications()) {
                if (item.getId() == 100) posted[0] = item.getNotification();
            }
            return posted[0] != null;
        });
        assertNotNull(posted[0].contentIntent);
        posted[0].contentIntent.send();
        await(() -> {
            boolean[] opened = {false};
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                for (android.app.Activity activity : androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
                        .getInstance().getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED)) {
                    if (activity instanceof MainActivity) {
                        opened[0] = androidx.navigation.Navigation.findNavController(activity,
                                R.id.nav_host_fragment_activity_main).getCurrentDestination().getId() == R.id.navigation_notification;
                    }
                }
            });
            return opened[0];
        });
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            for (android.app.Activity activity : new ArrayList<>(androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
                    .getInstance().getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED))) activity.finish();
        });
        manager.cancel(100);
        }
    }

    @Test public void systemEventsRestoreConfiguredRemindersWithoutChangingPreferences() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        Map<String, ?> before = reminders.getAll();
        com.example.myhealth.ui.notification.MedicationReminderRestoreReceiver receiver =
                new com.example.myhealth.ui.notification.MedicationReminderRestoreReceiver();
        for (String action : new String[]{Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
                Intent.ACTION_TIMEZONE_CHANGED, android.app.AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED}) {
            receiver.onReceive(context, new Intent(action));
            assertEquals(before, reminders.getAll());
        }
        android.content.pm.PackageManager packages = context.getPackageManager();
        try {
            android.content.pm.ActivityInfo info = packages.getReceiverInfo(new android.content.ComponentName(
                    context, com.example.myhealth.ui.notification.MedicationReminderRestoreReceiver.class), 0);
            assertFalse(info.exported);
            assertEquals(android.content.pm.PackageManager.PERMISSION_GRANTED,
                    packages.checkPermission(android.Manifest.permission.RECEIVE_BOOT_COMPLETED, context.getPackageName()));
        } catch (android.content.pm.PackageManager.NameNotFoundException error) { throw new AssertionError(error); }
    }

    @Test public void permissionHelpIsHiddenWhenEverythingIsAllowed() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        boolean ready = com.example.myhealth.ui.notification.MedicationReminders.notificationsEnabled(context)
                && com.example.myhealth.ui.notification.MedicationReminders.isExactAllowed(context);
        try (ActivityScenario<RegisterActivity> scenario = launch()) {
            await(() -> rowCount(scenario, R.id.morningCard) == 2);
            scenario.onActivity(activity -> {
                int expected = ready ? View.GONE : View.VISIBLE;
                assertEquals(expected, activity.findViewById(R.id.reminderStatus).getVisibility());
                assertEquals(expected, activity.findViewById(R.id.reminderSettings).getVisibility());
            });
        }
    }

    @Test public void renderUnifiedCardsInBothThemes() throws Exception {
        for (int mode : new int[]{AppCompatDelegate.MODE_NIGHT_NO, AppCompatDelegate.MODE_NIGHT_YES}) {
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> AppCompatDelegate.setDefaultNightMode(mode));
            try (ActivityScenario<RegisterActivity> scenario = launch()) {
                await(() -> rowCount(scenario, R.id.morningCard) == 2);
                scenario.onActivity(activity -> ((androidx.core.widget.NestedScrollView) activity.findViewById(R.id.medicationScheduleScroll)).scrollTo(0, 0));
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                scenario.onActivity(activity -> {
                    View view = activity.getWindow().getDecorView();
                    Bitmap bitmap = Bitmap.createBitmap(view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888);
                    view.draw(new Canvas(bitmap));
                    File directory = new File(activity.getCacheDir(), "medication-review");
                    assertTrue(directory.isDirectory() || directory.mkdirs());
                    try (FileOutputStream output = new FileOutputStream(new File(directory, mode == AppCompatDelegate.MODE_NIGHT_NO ? "light.png" : "dark.png"))) {
                        assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output));
                    } catch (IOException error) { throw new AssertionError(error); }
                    bitmap.recycle();
                });
            }
        }
    }

    private LinearLayout rows(View card) { return card.findViewById(R.id.medicineEntries); }
    private int rowCount(ActivityScenario<RegisterActivity> scenario, int card) {
        int[] count = {0};
        scenario.onActivity(activity -> {
            View view = activity.findViewById(card);
            if (view != null) count[0] = rows(view).getChildCount();
        });
        return count[0];
    }
    private boolean visible(ActivityScenario<RegisterActivity> scenario, int id) {
        boolean[] visible = {false};
        scenario.onActivity(activity -> visible[0] = activity.findViewById(id).getVisibility() == View.VISIBLE);
        return visible[0];
    }
    private boolean deleteEnabled(ActivityScenario<RegisterActivity> scenario) {
        boolean[] enabled = {false};
        scenario.onActivity(activity -> enabled[0] = rows(activity.findViewById(R.id.morningCard)).getChildAt(0).findViewById(R.id.deleteMedicine).isEnabled());
        return enabled[0];
    }
    private void await(BooleanSupplier condition) {
        long end = android.os.SystemClock.elapsedRealtime() + 8000;
        while (android.os.SystemClock.elapsedRealtime() < end) {
            if (condition.getAsBoolean()) return;
            android.os.SystemClock.sleep(40);
        }
        assertTrue("Timed out waiting for the medicine screen", condition.getAsBoolean());
    }

    private Response respond(Request request) throws IOException {
        requests.add(request);
        String path = request.url().encodedPath();
        String json;
        int status = 200;
        if (request.method().equals("GET") && path.equals("/api/medication-schedule")) {
            if (failLoad) { status = 503; json = "{}"; }
            else {
                List<JsonObject> snapshot = new ArrayList<>(entries);
                int page = "2".equals(request.url().queryParameter("page")) ? 2 : 1;
                int split = Math.min(30, snapshot.size());
                JsonObject data = new JsonObject();
                data.add("member", new Gson().toJsonTree(page == 1 ? snapshot.subList(0, split) : snapshot.subList(split, snapshot.size())));
                data.addProperty("totalItems", snapshot.size());
                if (page == 1 && snapshot.size() > split) {
                    JsonObject view = new JsonObject(); view.addProperty("next", "/api/medication-schedule?page=2"); data.add("view", view);
                }
                json = data.toString();
            }
        } else if (request.method().equals("DELETE") && path.startsWith("/api/medication-schedule/")) {
            if (failDelete) { status = 503; json = "{}"; }
            else {
                int id = Integer.parseInt(path.substring(path.lastIndexOf('/') + 1));
                entries.removeIf(e -> e.get("medicationScheduleId").getAsInt() == id);
                status = 204; json = "";
            }
        } else if (request.method().equals("POST") && path.equals("/api/medication-schedule")) {
            if (failSave) { status = 503; json = "{}"; }
            else {
                Buffer body = new Buffer(); request.body().writeTo(body);
                JsonObject input = JsonParser.parseString(body.readUtf8()).getAsJsonObject();
                JsonObject created = entry(600, input.get("timeOfDay").getAsString(), input.get("medicineId").getAsInt(), "Новое лекарство");
                entries.add(created); status = 201; json = created.toString();
            }
        } else throw new IOException("Unexpected fixture request: " + request.method() + " " + path);
        return new Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(status).message("fixture")
                .body(ResponseBody.create(MediaType.get("application/ld+json"), json)).build();
    }

    private JsonObject entry(int id, String slot, int medicine, String name) {
        JsonObject data = new JsonObject();
        data.addProperty("medicationScheduleId", id); data.addProperty("timeOfDay", slot);
        data.addProperty("medicineId", medicine); data.addProperty("medicineName", name);
        data.addProperty("medicineDescription", "Описание лекарства");
        return data;
    }
}
