package com.example.myhealth.ui.heart;

import android.content.*;
import android.view.*;
import android.widget.Spinner;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.myhealth.R;
import com.example.myhealth.network.*;
import com.example.myhealth.ui.charts.ChartDateRange;
import com.example.myhealth.ui.registration.RegisterActivity;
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
    private SharedPreferences prefs; private String token;
    private Field field; private Object original;
    private volatile String requestedPeriod;
    @Before public void setup() throws Exception {
        Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
        prefs=context.getSharedPreferences("MyHealthPrefs",0);token=prefs.getString("auth_token",null);
        prefs.edit().putString("auth_token","heart-range-fixture").commit();
        ApiService mock=new Retrofit.Builder().baseUrl("https://fixture.invalid/")
                .client(new OkHttpClient.Builder().addInterceptor(chain -> {
                    Request request=chain.request();
                    if(!request.url().encodedPath().equals("/api/heart-parameters"))throw new java.io.IOException("Unexpected request");
                    requestedPeriod=request.url().queryParameter("period");
                    LocalDate day=LocalDate.now().minusDays("2".equals(request.url().queryParameter("page"))?0:1);
                    String json="{\"totalItems\":2,\"member\":[{\"datetime\":\""+day+"T12:00:00Z\",\"arm\":\"left\",\"systola\":120,\"diastola\":80,\"heartbeat\":72}]}";
                    return new Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("Fixture")
                            .body(ResponseBody.create(MediaType.get("application/json"),json)).build();
                }).build()).addConverterFactory(GsonConverterFactory.create()).build().create(ApiService.class);
        field=ApiClient.class.getDeclaredField("apiService");field.setAccessible(true);original=field.get(null);field.set(null,mock);
    }
    @After public void cleanup() throws Exception {
        field.set(null,original);SharedPreferences.Editor e=prefs.edit();if(token==null)e.remove("auth_token");else e.putString("auth_token",token);e.commit();
    }
    @Test public void presetsFilterExactDatesAcrossAllPagesAndPulseUsesTheSameRange() {
        try(ActivityScenario<RegisterActivity> scenario=ActivityScenario.launch(RegisterActivity.class)) {
            scenario.onActivity(activity -> {
                ((ViewGroup)activity.findViewById(android.R.id.content)).removeAllViews();
                activity.getSupportFragmentManager().beginTransaction().replace(android.R.id.content,new HeartFragment()).commitNow();
            });
            await(() -> points(scenario,1));
            scenario.onActivity(activity -> ((Spinner)activity.findViewById(R.id.dayWeekMonthEnum)).setSelection(1));
            await(() -> points(scenario,2));
            scenario.onActivity(activity -> ((Spinner)activity.findViewById(R.id.heartParameterEnum)).setSelection(1));
            await(() -> {
                boolean[] ready={false};scenario.onActivity(activity -> {
                    BarData data=((BarChart)activity.findViewById(R.id.heartChart)).getData();
                    ready[0]=data!=null&&data.getDataSetCount()==1&&data.getDataSetByIndex(0).getEntryCount()==2;
                });return ready[0];
            });
            scenario.recreate();
            await(() -> points(scenario,2));
            scenario.onActivity(activity -> assertEquals(1,((Spinner)activity.findViewById(R.id.dayWeekMonthEnum)).getSelectedItemPosition()));
        }
    }
    @Test public void historicalRangeLoadsUnboundedHistoryAndExcludesOutsideDates() throws Exception {
        Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
        CountDownLatch done=new CountDownLatch(1);final int[] count={-1};
        Class<?> type=Class.forName("com.example.myhealth.ui.heart.HeartChartLoader");
        java.lang.reflect.Constructor<?> ctor=type.getDeclaredConstructor(Context.class,ApiService.class);
        ctor.setAccessible(true);Object loader=ctor.newInstance(context,ApiClient.getApiService());
        java.lang.reflect.Method load=type.getDeclaredMethod("load",ChartDateRange.class,
                java.util.function.Consumer.class,Runnable.class);load.setAccessible(true);
        LocalDate old=LocalDate.now().minusYears(1);
        java.util.function.Consumer<List<HeartParameterDto>> success=rows -> {count[0]=rows.size();done.countDown();};
        Runnable failed=done::countDown;
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            try {load.invoke(loader,new ChartDateRange(old,old),success,failed);}
            catch(ReflectiveOperationException error){throw new AssertionError(error);}
        });
        assertTrue(done.await(8,TimeUnit.SECONDS));assertEquals(0,count[0]);assertNull(requestedPeriod);
    }
    private boolean points(ActivityScenario<RegisterActivity> scenario,int count) {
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
