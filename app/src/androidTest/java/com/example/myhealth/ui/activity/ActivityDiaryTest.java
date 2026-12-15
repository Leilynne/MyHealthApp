package com.example.myhealth.ui.activity;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.View;
import android.view.ViewGroup;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.recyclerview.widget.RecyclerView;
import com.example.myhealth.R;
import com.example.myhealth.network.ApiClient;
import com.example.myhealth.network.ApiService;
import com.example.myhealth.network.SessionScope;
import com.example.myhealth.testing.DiaryTestHostActivity;
import java.lang.reflect.Field;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import okhttp3.*;
import org.junit.*;
import org.junit.runner.RunWith;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;
import static org.junit.Assert.*;
import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static androidx.test.espresso.matcher.RootMatchers.isDialog;
import static androidx.test.espresso.action.ViewActions.click;

/** All HTTP traffic is intercepted. No production account or server records are changed. */
@RunWith(AndroidJUnit4.class)
public class ActivityDiaryTest {
    private Field field;
    private Object original;
    private SharedPreferences prefs;
    private String token, owner;
    private final AtomicBoolean deleted = new AtomicBoolean();
    @Before public void setup() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        prefs = context.getSharedPreferences("MyHealthPrefs", 0);
        token = prefs.getString("auth_token", null); owner = prefs.getString("health_session_id", null);
        prefs.edit().putString("auth_token", "fixture").putString("health_session_id", "diary-fixture").commit();
        ApiService api = new Retrofit.Builder().baseUrl("https://fixture.invalid/")
                .client(new OkHttpClient.Builder().addInterceptor(chain -> {
                    Request request = chain.request();
                    assertEquals("diary-fixture", request.tag(SessionScope.class).getId());
                    String path = request.url().encodedPath(), json; int code = 200;
                    if (path.equals("/api/activity-diary")) {
                        assertNotNull(request.url().queryParameter("dateFrom")); assertNotNull(request.url().queryParameter("dateTo"));
                        long start = LocalDate.parse(request.url().queryParameter("dateFrom")).atStartOfDay(ZoneId.of(request.url().queryParameter("timeZone"))).toInstant().toEpochMilli();
                        String watch = item(1,"watch","Watch walk",start,"null");
                        String manual = item(1,"manual","Manual run",start,"60.0");
                        json = "{\"member\":[" + (deleted.get() ? manual : watch+","+manual) + "],\"totalItems\":" + (deleted.get()?1:2) + ",\"page\":1,\"itemsPerPage\":30}";
                    } else if (path.equals("/api/activity-diary/watch/1") && request.method().equals("DELETE")) {
                        deleted.set(true); code = 204; json = "";
                    } else throw new java.io.IOException("Unexpected fixture request " + path);
                    return new Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(code).message("Fixture")
                            .body(ResponseBody.create(MediaType.get("application/json"),json)).build();
                }).build()).addConverterFactory(GsonConverterFactory.create()).build().create(ApiService.class);
        field = ApiClient.class.getDeclaredField("apiService"); field.setAccessible(true); original=field.get(null); field.set(null,api);
    }
    private String item(int id, String source, String name, long start, String calories) {
        return "{\"id\":"+id+",\"source\":\""+source+"\",\"name\":\""+name+"\",\"startMs\":"+start+",\"endMs\":"+(start+3600000)+",\"durationSeconds\":3600,\"calories\":"+calories+"}";
    }
    @After public void cleanup() throws Exception {
        field.set(null,original); SharedPreferences.Editor edit=prefs.edit();
        if(token==null)edit.remove("auth_token");else edit.putString("auth_token",token);
        if(owner==null)edit.remove("health_session_id");else edit.putString("health_session_id",owner);edit.commit();
    }
    @Test public void diaryShowsNullCaloriesWithoutZeroAndDeletesOnlyTheSelectedSource() {
        try(ActivityScenario<DiaryTestHostActivity> scenario = ActivityScenario.launch(DiaryTestHostActivity.class)) {
            scenario.onActivity(activity -> {
                ((ViewGroup)activity.findViewById(R.id.diaryTestContainer)).removeAllViews();
                activity.getSupportFragmentManager().beginTransaction().replace(R.id.diaryTestContainer,new ActivityDiaryFragment()).commitNow();
            });
            await(() -> ready(scenario,2));
            scenario.onActivity(activity -> {
                RecyclerView list=activity.findViewById(R.id.activityDiaryList);
                View watch=list.findViewHolderForAdapterPosition(0).itemView;
                View manual=list.findViewHolderForAdapterPosition(1).itemView;
                assertEquals(View.GONE,watch.findViewById(R.id.activityEntryCalories).getVisibility());
                assertEquals(View.VISIBLE,manual.findViewById(R.id.activityEntryCalories).getVisibility());
                watch.findViewById(R.id.deleteActivityEntry).performClick();
            });
            onView(withId(android.R.id.button1)).inRoot(isDialog()).perform(click());
            await(() -> ready(scenario,1)); assertTrue(deleted.get());
        }
    }
    private boolean ready(ActivityScenario<DiaryTestHostActivity> scenario,int count) {
        boolean[] ready={false};scenario.onActivity(activity -> {
            RecyclerView list=activity.findViewById(R.id.activityDiaryList);
            ready[0]=list!=null&&list.getAdapter().getItemCount()==count&&list.findViewHolderForAdapterPosition(count-1)!=null;
        });return ready[0];
    }
    private void await(BooleanSupplier condition) {
        long end=android.os.SystemClock.elapsedRealtime()+8000;
        while(android.os.SystemClock.elapsedRealtime()<end){if(condition.getAsBoolean())return;android.os.SystemClock.sleep(50);}
        fail("Diary did not reach expected state");
    }
}
