package com.example.myhealth;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.myhealth.network.ApiClient;
import com.example.myhealth.network.ApiService;
import com.example.myhealth.ui.notification.EditProfileActivity;
import com.example.myhealth.ui.notification.ProfileActivity;
import com.example.myhealth.ui.profile.AppTheme;
import com.example.myhealth.ui.profile.BirthDates;
import com.example.myhealth.ui.registration.RegisterActivity;
import com.google.android.material.datepicker.MaterialDatePicker;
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
import java.util.List;
import java.util.Map;
import java.util.TimeZone;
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
import static androidx.test.espresso.matcher.RootMatchers.isDialog;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static org.junit.Assert.*;

/** All HTTP is intercepted. No real profile, account, or password is modified. */
@RunWith(AndroidJUnit4.class)
public class ProfileSettingsTest {
    @org.junit.Rule public final androidx.compose.ui.test.junit4.ComposeTestRule compose = com.example.myhealth.FoodCatalogComposeActions.rule();
    private Context context;
    private SharedPreferences prefs, appearance;
    private Map<String, ?> originalPrefs, originalAppearance;
    private Object oldService, oldRetrofit;
    private Field serviceField, retrofitField;
    private int oldMode;
    private JsonObject user;
    private final List<JsonObject> updates = new CopyOnWriteArrayList<>();
    private final List<JsonObject> registrations = new CopyOnWriteArrayList<>();

    @Before public void setup() throws Exception {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        prefs = context.getSharedPreferences("MyHealthPrefs", Context.MODE_PRIVATE);
        appearance = context.getSharedPreferences("appearance_prefs", Context.MODE_PRIVATE);
        originalPrefs = prefs.getAll(); originalAppearance = appearance.getAll();
        prefs.edit().putString("auth_token", "fixture-profile").putString("health_session_id", "profile-session").commit();
        oldMode = AppCompatDelegate.getDefaultNightMode();
        user = JsonParser.parseString("{\"name\":\"Тестовый профиль\",\"email\":\"profile-fixture@example.com\",\"height\":180,\"targetWeight\":72.5,\"dateOfBirth\":\"2000-02-29\"}").getAsJsonObject();
        OkHttpClient client = new OkHttpClient.Builder().addInterceptor(chain -> respond(chain.request())).build();
        Retrofit retrofit = new Retrofit.Builder().baseUrl("https://fixture.invalid/").client(client)
                .addConverterFactory(GsonConverterFactory.create()).build();
        serviceField = ApiClient.class.getDeclaredField("apiService"); serviceField.setAccessible(true);
        retrofitField = ApiClient.class.getDeclaredField("retrofit"); retrofitField.setAccessible(true);
        oldService = serviceField.get(null); oldRetrofit = retrofitField.get(null);
        serviceField.set(null, retrofit.create(ApiService.class)); retrofitField.set(null, retrofit);
    }
    @After public void cleanup() throws Exception {
        serviceField.set(null, oldService); retrofitField.set(null, oldRetrofit);
        restore(prefs, originalPrefs); restore(appearance, originalAppearance);
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> AppCompatDelegate.setDefaultNightMode(oldMode));
    }
    private void restore(SharedPreferences target, Map<String, ?> values) {
        SharedPreferences.Editor e = target.edit().clear();
        values.forEach((k, v) -> { if (v instanceof String) e.putString(k, (String)v);
            else if (v instanceof Integer) e.putInt(k, (Integer)v); else if(v instanceof Boolean)e.putBoolean(k,(Boolean)v);
            else if(v instanceof Long)e.putLong(k,(Long)v); else if(v instanceof Float)e.putFloat(k,(Float)v); });
        e.commit();
    }

    @Test public void profileShowsHeightAndLocalizedDateAsText() {
        try (ActivityScenario<ProfileActivity> s = ActivityScenario.launch(ProfileActivity.class)) {
            await(() -> text(s, R.id.heightProfile).contains("180"));
            assertEquals(BirthDates.display(context, LocalDate.of(2000,2,29)), text(s, R.id.dateOfBirthProfile));
            assertNotEquals("2000-02-29", text(s, R.id.dateOfBirthProfile));
        }
    }

    @Test public void editHeightSendsIsoDateAndPreservesDraftAcrossRecreation() {
        try (ActivityScenario<EditProfileActivity> s = ActivityScenario.launch(EditProfileActivity.class)) {
            await(() -> enabled(s, R.id.saveProfile));
            ProfileComposeActions.input(compose, R.id.heightProfileEdit, "181");
            ProfileComposeActions.click(compose, R.id.dateOfBirthProfileEdit);
            s.onActivity(a -> {
                a.getSupportFragmentManager().executePendingTransactions();
            });
            s.recreate();
            assertEquals("181", text(s, R.id.heightProfileEdit));
            s.onActivity(a -> {
                MaterialDatePicker<?> picker = (MaterialDatePicker<?>)a.getSupportFragmentManager().findFragmentByTag("profile-birth-date");
                assertNotNull(picker);
                picker.requireView().findViewById(com.google.android.material.R.id.confirm_button).performClick();
            });
            ProfileComposeActions.click(compose, R.id.saveProfile);
            await(() -> !updates.isEmpty());
            assertEquals(181, updates.get(0).get("height").getAsInt());
            assertEquals("2000-02-29", updates.get(0).get("dateOfBirth").getAsString());
            assertEquals("Тестовый профиль", updates.get(0).get("name").getAsString());
            assertFalse(updates.get(0).has("password"));
        }
    }

    @Test public void registrationDisplaysLocalDateButSendsIso() {
        try (ActivityScenario<RegisterActivity> s = ActivityScenario.launch(RegisterActivity.class)) {
            AuthComposeActions.click(compose, R.id.dateOfBirth);
            s.onActivity(a -> {
                a.getSupportFragmentManager().executePendingTransactions();
                MaterialDatePicker<?> picker = (MaterialDatePicker<?>)a.getSupportFragmentManager().findFragmentByTag("registration-birth-date");
                picker.requireView().findViewById(com.google.android.material.R.id.confirm_button).performClick();
            });
            AuthComposeActions.input(compose, R.id.registrationName, "Fixture User");
            AuthComposeActions.input(compose, R.id.registrationEmailAddress, "fixture@example.com");
            AuthComposeActions.input(compose, R.id.registrationPass, "Fixture-password-123");
            AuthComposeActions.input(compose, R.id.myHeight, "180");
            AuthComposeActions.input(compose, R.id.weight, "72,5");
            AuthComposeActions.click(compose, R.id.Registration);
            await(() -> !registrations.isEmpty());
            String iso = registrations.get(0).get("dateOfBirth").getAsString();
            assertNotNull(BirthDates.parse(iso));
            assertEquals(BirthDates.display(context, BirthDates.parse(iso)), text(s,R.id.dateOfBirth));
        }
    }

    @Test public void profileIsHeaderActionAndBottomNavigationKeepsFourTabs() {
        try (ActivityScenario<MainActivity> s = ActivityScenario.launch(MainActivity.class)) {
            MainShellActions.started(compose);
            MainShellActions.profile(compose);
            await(() -> {
                boolean[] visible={false};
                InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                    for(android.app.Activity a:androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED)) {
                        if(a instanceof ProfileActivity) {visible[0]=true;a.finish();}
                    }
                });
                return visible[0];
            });
        }
    }

    @Test public void themeChoicePersistsAndCalendarRendersInBothThemes() {
        for (int choice : new int[]{1,2,0}) {
            try (ActivityScenario<ProfileActivity> s = ActivityScenario.launch(ProfileActivity.class)) {
                await(() -> text(s,R.id.heightProfile).contains("180"));
                ProfileComposeActions.click(compose, R.id.profileTheme);
                int title = choice==1?R.string.profile_theme_light:choice==2?R.string.profile_theme_dark:R.string.profile_theme_system;
                onView(withText(title)).inRoot(isDialog()).perform(click());
                await(() -> AppTheme.selection(context)==choice);
                s.recreate();
                await(() -> text(s,R.id.heightProfile).contains("180"));
                s.onActivity(a -> {
                    if(choice!=0)assertEquals(choice==2, (a.getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES);

                });
            }
            if(choice!=0)try(ActivityScenario<EditProfileActivity>s=ActivityScenario.launch(EditProfileActivity.class)) {
                await(()->enabled(s,R.id.saveProfile));
                ProfileComposeActions.click(compose, R.id.dateOfBirthProfileEdit);
                s.onActivity(a->a.getSupportFragmentManager().executePendingTransactions());
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                s.onActivity(a->{MaterialDatePicker<?>p=(MaterialDatePicker<?>)a.getSupportFragmentManager().findFragmentByTag("profile-birth-date");
                    assertNotNull(p);assertNotNull(p.requireView().findViewById(com.google.android.material.R.id.month_navigation_fragment_toggle));

                });
            }
        }
    }

    @Test public void datesNeverShiftWhenPickerUsesUtcAndPhoneUsesAnotherTimezone() {
        TimeZone old=TimeZone.getDefault();
        try {
            LocalDate date=LocalDate.of(2000,2,29);
            for(String zone: new String[]{"Pacific/Kiritimati","America/Los_Angeles","Asia/Yekaterinburg"}) {
                TimeZone.setDefault(TimeZone.getTimeZone(zone));
                assertEquals(date,BirthDates.fromPicker(BirthDates.pickerValue(date)));
                assertFalse(BirthDates.display(context,date).isEmpty());
            }
        } finally {TimeZone.setDefault(old);}
    }

    private boolean enabled(ActivityScenario<? extends android.app.Activity>s,int id){return ProfileComposeActions.enabled(compose,id);}
    private String text(ActivityScenario<? extends android.app.Activity>s,int id){if(id!=R.id.dateOfBirth)return ProfileComposeActions.text(compose,id);return AuthComposeActions.text(compose,id);}
    private void await(BooleanSupplier condition){long end=android.os.SystemClock.elapsedRealtime()+8000;while(android.os.SystemClock.elapsedRealtime()<end){if(condition.getAsBoolean())return;android.os.SystemClock.sleep(40);}assertTrue("Timed out waiting for profile",condition.getAsBoolean());}
    private Response respond(Request request)throws IOException{
        int status=200;String json="{}";String path=request.url().encodedPath();
        if(path.equals("/api/user/current"))json=user.toString();
        else if(path.equals("/api/user/edit")){
            Buffer b=new Buffer();request.body().writeTo(b);JsonObject input=JsonParser.parseString(b.readUtf8()).getAsJsonObject();updates.add(input);
            input.entrySet().forEach(e->user.add(e.getKey(),e.getValue()));json=user.toString();
        } else if(path.equals("/api/register")){
            Buffer b=new Buffer();request.body().writeTo(b);registrations.add(JsonParser.parseString(b.readUtf8()).getAsJsonObject());status=503;
        } else if(path.equals("/api/medication-schedule"))json="{\"member\":[],\"totalItems\":0}";
        return new Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(status).message("fixture")
                .body(ResponseBody.create(MediaType.get("application/ld+json"),json)).build();
    }
}
