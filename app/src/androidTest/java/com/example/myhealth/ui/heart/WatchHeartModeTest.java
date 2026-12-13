package com.example.myhealth.ui.heart;

import android.content.*;
import android.view.*;
import android.widget.*;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.myhealth.R;
import com.example.myhealth.network.*;
import com.example.myhealth.ui.registration.RegisterActivity;
import com.github.mikephil.charting.charts.*;
import org.junit.*;
import org.junit.runner.RunWith;
import java.lang.reflect.Field;
import java.util.function.BooleanSupplier;
import okhttp3.*;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;
import static org.junit.Assert.*;

/** Intercepted fixtures only. No request can reach a real health-data server. */
@RunWith(AndroidJUnit4.class)
public class WatchHeartModeTest {
    private Field field; private Object original; private SharedPreferences prefs; private String token, session;
    private volatile boolean missingServer;
    @Before public void setup() throws Exception {
        Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
        prefs=context.getSharedPreferences("MyHealthPrefs",0); token=prefs.getString("auth_token",null);session=prefs.getString("health_session_id",null);
        prefs.edit().putString("auth_token","watch-mode-fixture").putString("health_session_id","watch-mode-session").commit();
        ApiService api=new Retrofit.Builder().baseUrl("https://fixture.invalid/").client(new OkHttpClient.Builder().addInterceptor(chain -> {
            Request request=chain.request();String json;int code=200;
            if(request.url().encodedPath().equals("/api/heart-parameters")) json="{\"totalItems\":0,\"member\":[]}";
            else if(request.url().encodedPath().equals("/api/watch-heart/summary")) {
                assertEquals("com.fitbit.FitbitMobile",request.url().queryParameter("sourcePackage"));
                int maxPoints = Integer.parseInt(request.url().queryParameter("maxPoints"));
                assertTrue(maxPoints >= 24 && maxPoints <= 96);
                assertEquals("watch-mode-session",request.tag(SessionScope.class).getId());
                long from=Long.parseLong(request.url().queryParameter("fromMs")),to=Long.parseLong(request.url().queryParameter("toMs"));
                json="{\"fromMs\":"+from+",\"toMs\":"+to+",\"bucketMs\":60000,\"sourcePackage\":\"com.fitbit.FitbitMobile\",\"totalSamples\":4,\"lastSampleMs\":"+(from+7201000)+",\"points\":["+point(from+3600000)+","+point(from+7200000)+"]}";
                if(missingServer){code=404;json="{}";}
            } else throw new java.io.IOException("Unexpected fixture route");
            return new Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(code).message("Fixture").body(ResponseBody.create(MediaType.get("application/json"),json)).build();
        }).build()).addConverterFactory(GsonConverterFactory.create()).build().create(ApiService.class);
        field=ApiClient.class.getDeclaredField("apiService");field.setAccessible(true);original=field.get(null);field.set(null,api);
    }
    private static String point(long start) {return "{\"startMs\":"+start+",\"endMs\":"+(start+60000)+",\"minimum\":60,\"maximum\":100,\"average\":80,\"count\":2,\"firstSampleMs\":"+(start+1000)+",\"lastSampleMs\":"+(start+1000)+"}";}
    @After public void cleanup() throws Exception {
        field.set(null,original);SharedPreferences.Editor editor=prefs.edit();
        if(token==null)editor.remove("auth_token");else editor.putString("auth_token",token);
        if(session==null)editor.remove("health_session_id");else editor.putString("health_session_id",session);
        editor.commit();
    }
    private ActivityScenario<RegisterActivity> launch() {
        ActivityScenario<RegisterActivity> scenario=ActivityScenario.launch(RegisterActivity.class);
        scenario.onActivity(activity -> {
            ((ViewGroup)activity.findViewById(android.R.id.content)).removeAllViews();
            activity.getSupportFragmentManager().beginTransaction().replace(android.R.id.content,new HeartFragment()).commitNow();
        });
        return scenario;
    }
    @Test public void watchModeHasTimeAxisGapsNoPressureAndSurvivesRecreation() {
        try(ActivityScenario<RegisterActivity> scenario=launch()) {
            scenario.onActivity(activity -> ((Spinner)activity.findViewById(R.id.heartChartMode)).setSelection(1));
            await(() -> rendered(scenario));
            scenario.onActivity(activity -> {
                assertEquals(View.GONE,activity.findViewById(R.id.heartChart).getVisibility());
                assertEquals(View.GONE,activity.findViewById(R.id.heartParameterEnum).getVisibility());
                assertEquals(View.GONE,activity.findViewById(R.id.heartMetricLabel).getVisibility());
                assertEquals(activity.getString(R.string.watch_heart_tap_hint),((TextView)activity.findViewById(R.id.heartChartDetails)).getText().toString());
                assertEquals(1,((Spinner)activity.findViewById(R.id.heartParameterEnum)).getSelectedItemPosition());
                LineChart chart=activity.findViewById(R.id.watchHeartChart);
                assertEquals(2,chart.getData().getDataSetCount());
                assertFalse(chart.getLegend().isEnabled());
                assertEquals(60f,chart.getData().getDataSetByIndex(1).getEntryForIndex(0).getX()-chart.getData().getDataSetByIndex(0).getEntryForIndex(0).getX(),0.01f);
            });
            scenario.recreate(); await(() -> rendered(scenario));
            scenario.onActivity(activity -> {
                assertEquals(1,((Spinner)activity.findViewById(R.id.heartChartMode)).getSelectedItemPosition());
                ((Spinner)activity.findViewById(R.id.heartChartMode)).setSelection(0);
            });
            await(() -> {boolean[] ready={false};scenario.onActivity(activity -> ready[0]=activity.findViewById(R.id.heartChart).getVisibility()==View.VISIBLE&&activity.findViewById(R.id.heartParameterEnum).isEnabled()&&activity.findViewById(R.id.heartParameterEnum).getVisibility()==View.VISIBLE&&activity.findViewById(R.id.heartMetricLabel).getVisibility()==View.VISIBLE);return ready[0];});
        }
    }
    @Test public void undeployedApiShowsAnActionableStatusInsteadOfEmptyData() {
        missingServer=true;
        try(ActivityScenario<RegisterActivity> scenario=launch()) {
            scenario.onActivity(activity -> ((Spinner)activity.findViewById(R.id.heartChartMode)).setSelection(1));
            await(() -> {boolean[] ready={false};scenario.onActivity(activity -> ready[0]=((TextView)activity.findViewById(R.id.watchHeartPlaceholder)).getText().toString().equals(activity.getString(R.string.watch_heart_unavailable)));return ready[0];});
        }
    }
    private boolean rendered(ActivityScenario<RegisterActivity> scenario) {boolean[] ready={false};scenario.onActivity(activity -> {LineChart chart=activity.findViewById(R.id.watchHeartChart);ready[0]=chart!=null&&chart.getData()!=null;});return ready[0];}
    private void await(BooleanSupplier condition) {long end=android.os.SystemClock.elapsedRealtime()+8000;while(android.os.SystemClock.elapsedRealtime()<end){if(condition.getAsBoolean())return;android.os.SystemClock.sleep(50);}fail("Watch chart did not reach expected state");}
}
