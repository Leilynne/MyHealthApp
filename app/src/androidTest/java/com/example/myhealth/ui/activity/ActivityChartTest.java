package com.example.myhealth.ui.activity;

import android.content.*;
import android.view.*;
import android.widget.*;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.myhealth.R;
import com.example.myhealth.network.*;
import com.example.myhealth.ui.registration.RegisterActivity;
import com.github.mikephil.charting.charts.BarChart;
import com.github.mikephil.charting.data.ChartData;
import com.github.mikephil.charting.charts.BarLineChartBase;
import com.github.mikephil.charting.charts.LineChart;
import com.example.myhealth.ui.charts.ChartDateRange;
import com.google.android.material.datepicker.MaterialDatePicker;
import org.junit.*;
import org.junit.runner.RunWith;
import java.lang.reflect.Field;
import java.time.LocalDate;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import okhttp3.*;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class ActivityChartTest {
    private SharedPreferences prefs;
    private String originalToken;
    private Field field;
    private Object originalApi;
    private volatile boolean failFood, holdFood;
    private final CountDownLatch foodGate = new CountDownLatch(1);
    private final AtomicInteger pages = new AtomicInteger();
    private volatile String weightPeriod;
    private final String today = LocalDate.now().toString();

    @Before public void setup() throws Exception {
        Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
        prefs=context.getSharedPreferences("MyHealthPrefs",0);
        originalToken=prefs.getString("auth_token",null);
        prefs.edit().putString("auth_token","chart-fixture").commit();
        ApiService mock=new Retrofit.Builder().baseUrl("https://fixture.invalid/")
                .client(new OkHttpClient.Builder().addInterceptor(chain -> {
                    Request request=chain.request(); String path=request.url().encodedPath();
                    String json; int status=200;
                    if (path.equals("/api/user/current")) json="{\"height\":180,\"targetWeight\":70}";
                    else if(path.equals("/api/activity-summary")) { status=404; json="{}"; }
                    else if(path.equals("/api/exercise-session/today-total")) json="{\"totalTodayKcal\":300}";
                    else if(path.equals("/api/exercise-session")) {
                        pages.incrementAndGet();
                        int kcal="2".equals(request.url().queryParameter("page"))?200:100;
                        json="{\"totalItems\":2,\"member\":[{\"totalKcal\":"+kcal+",\"performedAt\":\""+today+"T00:00:00Z\"}]}";
                    } else if(path.equals("/api/food-intake")) {
                        assertNotNull(request.url().queryParameter("dateFrom"));
                        assertNotNull(request.url().queryParameter("dateTo"));
                        json="{\"totalItems\":2,\"member\":[{\"foodId\":1,\"amount\":150,\"date\":\""+today+"\"},{\"foodId\":1,\"amount\":50,\"date\":\""+today+"\"}]}";
                    } else if(path.equals("/api/food/1")) {
                        if(holdFood) try { foodGate.await(8,TimeUnit.SECONDS); }
                        catch(InterruptedException e){ Thread.currentThread().interrupt(); throw new java.io.IOException(e); }
                        status=failFood?503:200; json="{\"id\":1,\"calories\":47}";
                    } else if(path.equals("/api/weight-parameters")) {
                        weightPeriod=request.url().queryParameter("period");
                        json="{\"totalItems\":1,\"member\":[{\"weight\":72.5,\"datetime\":\""+today+"T01:00:00Z\"}]}";
                    } else throw new java.io.IOException("Unexpected fixture request "+path);
                    return new Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(status)
                            .message("Fixture").body(ResponseBody.create(MediaType.get("application/json"),json)).build();
                }).build()).addConverterFactory(GsonConverterFactory.create()).build().create(ApiService.class);
        field=ApiClient.class.getDeclaredField("apiService");field.setAccessible(true);
        originalApi=field.get(null);field.set(null,mock);
    }
    @After public void cleanup() throws Exception {
        foodGate.countDown(); field.set(null,originalApi);
        SharedPreferences.Editor e=prefs.edit();if(originalToken==null)e.remove("auth_token");else e.putString("auth_token",originalToken);e.commit();
    }
    private ActivityScenario<RegisterActivity> launch() {
        ActivityScenario<RegisterActivity> scenario=ActivityScenario.launch(RegisterActivity.class);
        scenario.onActivity(activity -> {
            ((ViewGroup)activity.findViewById(android.R.id.content)).removeAllViews();
            activity.getSupportFragmentManager().beginTransaction().replace(android.R.id.content,new ActivityFragment()).commitNow();
        });return scenario;
    }
    @Test public void pairsCompleteDailyCaloriesAndSwitchesToWeightForSelectedPeriod() {
        try(ActivityScenario<RegisterActivity> scenario=launch()) {
            await(() -> dataReady(scenario,2));
            scenario.onActivity(activity -> {
                ChartData<?> data=activeChart(activity).getData();
                assertEquals(300,data.getDataSetByIndex(0).getEntryForIndex(0).getY(),0);
                assertEquals(94,data.getDataSetByIndex(1).getEntryForIndex(0).getY(),0);
                assertTrue(data.getDataSetByIndex(0).getEntryForIndex(0).getX()<data.getDataSetByIndex(1).getEntryForIndex(0).getX());
                assertEquals("Дневник",((TextView)activity.findViewById(R.id.toWeightDiary)).getText().toString());
                ((Spinner)activity.findViewById(R.id.timeForGraphic)).setSelection(1);
            });
            await(() -> {
                boolean[] ready={false};scenario.onActivity(activity -> {
                    ChartData<?> data=activeChart(activity).getData();
                    ready[0]=data!=null&&data.getDataSetByIndex(0).getEntryCount()==7;
                });return ready[0];
            });
            assertTrue(pages.get()>=4);
            scenario.onActivity(activity -> ((Spinner)activity.findViewById(R.id.activityParameterEnum)).setSelection(1));
            await(() -> dataReady(scenario,1));
            assertNull(weightPeriod);
            scenario.onActivity(activity -> assertEquals(72.5,
                    activeChart(activity).getData().getDataSetByIndex(0).getEntryForIndex(0).getY(),0));
            scenario.onActivity(activity -> {
                assertTrue(activeChart(activity) instanceof LineChart);
                assertEquals(View.GONE, activity.findViewById(R.id.barChart).getVisibility());
                assertEquals(View.VISIBLE, activity.findViewById(R.id.weightLineChart).getVisibility());
                ((Spinner)activity.findViewById(R.id.timeForGraphic)).setSelection(3);
            });
            await(() -> pickerOpen(scenario));
            // Cancel preserves the applied preset and its graph.
            scenario.onActivity(activity -> ((MaterialDatePicker<?>) activity.getSupportFragmentManager()
                    .findFragmentById(android.R.id.content).getChildFragmentManager()
                    .findFragmentByTag("chart-date-range")).dismiss());
            await(() -> {
                boolean[] restored={false};scenario.onActivity(activity -> restored[0]=
                        ((Spinner)activity.findViewById(R.id.timeForGraphic)).getSelectedItemPosition()==1);
                return restored[0];
            });
            scenario.onActivity(activity -> activity.findViewById(R.id.activityDateRange).performClick());
            await(() -> pickerOpen(scenario));
            scenario.recreate();
            await(() -> pickerOpen(scenario));
            scenario.onActivity(activity -> {
                MaterialDatePicker<?> picker=(MaterialDatePicker<?>)activity.getSupportFragmentManager()
                        .findFragmentById(android.R.id.content).getChildFragmentManager().findFragmentByTag("chart-date-range");
                picker.requireDialog().findViewById(com.google.android.material.R.id.confirm_button).performClick();
            });
            await(() -> dataReady(scenario,1));
            scenario.recreate();
            await(() -> dataReady(scenario,1));
            scenario.onActivity(activity -> {
                assertEquals(1,((Spinner)activity.findViewById(R.id.activityParameterEnum)).getSelectedItemPosition());
                assertEquals(3,((Spinner)activity.findViewById(R.id.timeForGraphic)).getSelectedItemPosition());
            });
        }
    }
    @Test public void failedFoodIsRetryableAndOldCalorieLoadCannotReplaceWeightChart() {
        failFood=true;
        try(ActivityScenario<RegisterActivity> scenario=launch()) {
            await(() -> visible(scenario,R.id.retryActivityChart));
            assertFalse(dataReady(scenario,2));
            failFood=false;
            scenario.onActivity(activity -> activity.findViewById(R.id.retryActivityChart).performClick());
            await(() -> dataReady(scenario,2));
            holdFood=true;
            scenario.onActivity(activity -> {
                activity.findViewById(R.id.retryActivityChart).performClick();
                ((Spinner)activity.findViewById(R.id.activityParameterEnum)).setSelection(1);
            });
            await(() -> dataReady(scenario,1));
            foodGate.countDown();
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            assertTrue(dataReady(scenario,1));
        }
    }
    @Test public void historicalWeightRangeDoesNotFallBackToCurrentMonth() throws Exception {
        Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
        CountDownLatch ready=new CountDownLatch(1);
        final int[] count={-1};
        // Instrumentation lives in a separate APK/classloader; access the package-private loader reflectively.
        Class<?> type=Class.forName("com.example.myhealth.ui.activity.ActivityChartLoader");
        java.lang.reflect.Constructor<?> ctor=type.getDeclaredConstructor(Context.class,ApiService.class);
        ctor.setAccessible(true);Object loader=ctor.newInstance(context,ApiClient.getApiService());
        Class<?> listenerType=Class.forName(type.getName()+"$Listener");
        Object listener=java.lang.reflect.Proxy.newProxyInstance(listenerType.getClassLoader(),new Class<?>[]{listenerType},
                (proxy,method,args) -> {
                    if(method.getName().equals("loaded")) {
                        Field points=args[0].getClass().getDeclaredField("points");points.setAccessible(true);
                        count[0]=((java.util.List<?>)points.get(args[0])).size();ready.countDown();
                    } else if(method.getName().equals("failed"))ready.countDown();
                    return null;
                });
        java.lang.reflect.Method load=type.getDeclaredMethod("load",boolean.class,ChartDateRange.class,listenerType);
        load.setAccessible(true);
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            try {load.invoke(loader,true,new ChartDateRange(LocalDate.now().minusYears(1),LocalDate.now().minusYears(1)),listener);}
            catch(ReflectiveOperationException error){throw new AssertionError(error);}
        });
        assertTrue(ready.await(8,TimeUnit.SECONDS));assertEquals(0,count[0]);assertNull(weightPeriod);
    }
    private BarLineChartBase<?> activeChart(android.app.Activity activity) {
        return (BarLineChartBase<?>)activity.findViewById(
                ((Spinner)activity.findViewById(R.id.activityParameterEnum)).getSelectedItemPosition()==1
                        ?R.id.weightLineChart:R.id.barChart);
    }
    private boolean pickerOpen(ActivityScenario<RegisterActivity> scenario) {
        boolean[] open={false};scenario.onActivity(activity -> {
            androidx.fragment.app.Fragment fragment=activity.getSupportFragmentManager().findFragmentById(android.R.id.content);
            open[0]=fragment.getChildFragmentManager().findFragmentByTag("chart-date-range")!=null;
        });return open[0];
    }
    private boolean dataReady(ActivityScenario<RegisterActivity> scenario,int count) {
        boolean[] ready={false};scenario.onActivity(activity -> {
            ChartData<?> data=activeChart(activity).getData();
            ready[0]=data!=null&&data.getDataSetCount()==count;
        });return ready[0];
    }
    private boolean visible(ActivityScenario<RegisterActivity> scenario,int id) {
        boolean[] value={false};scenario.onActivity(activity -> value[0]=activity.findViewById(id).getVisibility()==View.VISIBLE);return value[0];
    }
    private void await(BooleanSupplier condition) {
        long end=android.os.SystemClock.elapsedRealtime()+8000;
        while(android.os.SystemClock.elapsedRealtime()<end){if(condition.getAsBoolean())return;android.os.SystemClock.sleep(40);}
        fail("Timed out waiting for activity chart");
    }
}
