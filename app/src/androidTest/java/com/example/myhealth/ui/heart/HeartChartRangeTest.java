package com.example.myhealth.ui.heart;

import android.content.*;
import android.view.*;
import android.widget.Spinner;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.myhealth.R;
import com.example.myhealth.HeartComposeActions;
import com.example.myhealth.network.*;
import com.example.myhealth.ui.charts.ChartDateRange;
import com.example.myhealth.testing.DiaryTestHostActivity;
import com.github.mikephil.charting.charts.BarChart;
import com.github.mikephil.charting.data.BarData;
import org.junit.*;
import org.junit.runner.RunWith;
import java.lang.reflect.Field;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import okhttp3.*;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class HeartChartRangeTest {
    @org.junit.Rule public final androidx.compose.ui.test.junit4.ComposeTestRule compose = com.example.myhealth.FoodCatalogComposeActions.rule();
    private SharedPreferences prefs; private String token, session;
    private Field field; private Object original;
    private volatile String requestedPeriod;
    @Before public void setup() throws Exception {
        Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
        prefs=context.getSharedPreferences("MyHealthPrefs",0);token=prefs.getString("auth_token",null);session=prefs.getString("health_session_id",null);
        prefs.edit().putString("auth_token","heart-range-fixture").putString("health_session_id","heart-range-session").commit();
        ApiService mock=new Retrofit.Builder().baseUrl("https://fixture.invalid/")
                .client(new OkHttpClient.Builder().addInterceptor(chain -> {
                    Request request=chain.request();
                    if(!request.url().encodedPath().equals("/api/heart-parameters"))throw new java.io.IOException("Unexpected request");
                    requestedPeriod=request.url().queryParameter("period");
                    LocalDate day=LocalDate.now().minusDays("2".equals(request.url().queryParameter("page"))?0:1);
                    boolean second="2".equals(request.url().queryParameter("page"));
                    StringBuilder rows=new StringBuilder();
                    for(int id=second?101:1;id<=(second?101:100);id++) {
                        if(rows.length()>0)rows.append(',');
                        rows.append("{\"id\":").append(id).append(",\"datetime\":\"").append(day)
                            .append("T12:00:00Z\",\"arm\":\"left\",\"systola\":120,\"diastola\":80,\"heartbeat\":72}");
                    }
                    String json="{\"totalItems\":101,\"member\":["+rows+"]}";
                    return new Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("Fixture")
                            .body(ResponseBody.create(MediaType.get("application/json"),json)).build();
                }).build()).addConverterFactory(GsonConverterFactory.create()).build().create(ApiService.class);
        field=ApiClient.class.getDeclaredField("apiService");field.setAccessible(true);original=field.get(null);field.set(null,mock);
    }
    @After public void cleanup() throws Exception {
        field.set(null,original);SharedPreferences.Editor e=prefs.edit();if(token==null)e.remove("auth_token");else e.putString("auth_token",token);if(session==null)e.remove("health_session_id");else e.putString("health_session_id",session);e.commit();
    }
    @Test public void presetsFilterExactDatesAcrossAllPagesAndPulseUsesTheSameRange() {
        try(ActivityScenario<DiaryTestHostActivity> scenario=ActivityScenario.launch(DiaryTestHostActivity.class)) {
            scenario.onActivity(activity -> {
                ((ViewGroup)activity.findViewById(android.R.id.content)).removeAllViews();
                activity.getSupportFragmentManager().beginTransaction().replace(android.R.id.content,new HeartFragment()).commitNow();
            });
            await(() -> points(scenario,1));
            HeartComposeActions.spinner(compose, scenario, R.id.dayWeekMonthEnum, 1);
            await(() -> points(scenario,101));
            HeartComposeActions.spinner(compose, scenario, R.id.heartParameterEnum, 1);
            HeartComposeActions.scrollChart(compose);
            await(() -> {
                boolean[] ready={false};scenario.onActivity(activity -> {
                    BarData data=((BarChart)activity.findViewById(R.id.heartChart)).getData();
                    ready[0]=data!=null&&data.getDataSetCount()==1&&data.getDataSetByIndex(0).getEntryCount()==101;
                });return ready[0];
            });
            scenario.recreate();
            await(() -> points(scenario,101));
            scenario.onActivity(activity -> assertEquals(1,((Spinner)activity.findViewById(R.id.dayWeekMonthEnum)).getSelectedItemPosition()));
        }
    }
    private boolean points(ActivityScenario<DiaryTestHostActivity> scenario,int count) {
        HeartComposeActions.scrollChart(compose); compose.waitForIdle();
        boolean[] ready={false};scenario.onActivity(activity -> {
            BarData data=((BarChart)activity.findViewById(R.id.heartChart)).getData();
            ready[0]=data!=null&&data.getDataSetByIndex(0).getEntryCount()==count;
        });return ready[0];
    }
    private void await(BooleanSupplier condition) {
        long end=android.os.SystemClock.elapsedRealtime()+8000;
        while(android.os.SystemClock.elapsedRealtime()<end){if(condition.getAsBoolean())return;android.os.SystemClock.sleep(40);}
        fail("Timed out waiting for heart date range");
    }
}
