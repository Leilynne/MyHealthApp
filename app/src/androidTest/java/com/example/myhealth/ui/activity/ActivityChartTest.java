package com.example.myhealth.ui.activity;

import android.content.*;
import android.view.*;
import android.widget.*;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.myhealth.R;
import com.example.myhealth.ActivityComposeActions;
import com.example.myhealth.FoodComposeActions;
import com.example.myhealth.network.*;
import com.example.myhealth.testing.DiaryTestHostActivity;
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
    @org.junit.Rule public final androidx.compose.ui.test.junit4.ComposeTestRule compose = com.example.myhealth.FoodCatalogComposeActions.rule();

    private SharedPreferences prefs;
    private String originalToken;
    private String originalSession;
    private Field field;
    private Object originalApi;
    private volatile boolean failFood, holdFood;
    private final CountDownLatch foodGate = new CountDownLatch(1);
    private final AtomicInteger pages = new AtomicInteger();
    private volatile String weightPeriod;
    private volatile String chartState = "not inspected";
    private final String today = LocalDate.now().toString();

    @Before public void setup() throws Exception {
        Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
        prefs=context.getSharedPreferences("MyHealthPrefs",0);
        originalToken=prefs.getString("auth_token",null);
        originalSession = prefs.getString("health_session_id", null);
        prefs.edit().putString("auth_token","chart-fixture").putString("health_session_id","chart-session").commit();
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
                        json="{\"totalItems\":2,\"member\":[{\"id\":1,\"foodId\":1,\"amount\":150,\"date\":\""+today+"\"},{\"id\":2,\"foodId\":1,\"amount\":50,\"date\":\""+today+"\"}]}";
                    } else if(path.equals("/api/food/1")) {
                        if(holdFood) try { foodGate.await(8,TimeUnit.SECONDS); }
                        catch(InterruptedException e){ Thread.currentThread().interrupt(); throw new java.io.IOException(e); }
                        status=failFood?503:200; json="{\"id\":1,\"calories\":47}";
                    } else if(path.equals("/api/weight-parameters")) {
                        weightPeriod=request.url().queryParameter("period");
                        json="{\"totalItems\":1,\"member\":[{\"id\":1,\"weight\":72.5,\"datetime\":\""+today+"T01:00:00Z\"}]}";
                    } else throw new java.io.IOException("Unexpected fixture request "+path);
                    return new Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(status)
                            .message("Fixture").body(ResponseBody.create(MediaType.get("application/json"),json)).build();
                }).build()).addConverterFactory(GsonConverterFactory.create()).build().create(ApiService.class);
        field=ApiClient.class.getDeclaredField("apiService");field.setAccessible(true);
        originalApi=field.get(null);field.set(null,mock);
    }
    @After public void cleanup() throws Exception {
        foodGate.countDown(); field.set(null,originalApi);
        SharedPreferences.Editor e=prefs.edit(); if(originalSession==null)e.remove("health_session_id");else e.putString("health_session_id",originalSession);if(originalToken==null)e.remove("auth_token");else e.putString("auth_token",originalToken);e.commit();
    }
    private ActivityScenario<DiaryTestHostActivity> launch() {
        ActivityScenario<DiaryTestHostActivity> scenario=ActivityScenario.launch(DiaryTestHostActivity.class);
        scenario.onActivity(activity -> {
            ((ViewGroup)activity.findViewById(android.R.id.content)).removeAllViews();
            activity.getSupportFragmentManager().beginTransaction().replace(android.R.id.content,new ActivityFragment()).commitNow();
        });
        com.example.myhealth.ActivityComposeActions.scrollChart(compose);
        return scenario;
    }
    @Test public void pairsCompleteDailyCaloriesAndSwitchesToWeightForSelectedPeriod() {
        try(ActivityScenario<DiaryTestHostActivity> scenario=launch()) {
            await(() -> dataReady(scenario,2));
            scenario.onActivity(activity -> {
                ChartData<?> data=activeChart(activity) == null ? null : activeChart(activity).getData();
                assertEquals(300,data.getDataSetByIndex(0).getEntryForIndex(0).getY(),0);
                assertEquals(94,data.getDataSetByIndex(1).getEntryForIndex(0).getY(),0);
                assertTrue(data.getDataSetByIndex(0).getEntryForIndex(0).getX()<data.getDataSetByIndex(1).getEntryForIndex(0).getX());
            });
            assertEquals("Дневник",ActivityComposeActions.text(compose, R.id.toWeightDiary));
            ActivityComposeActions.selectSpinner(compose, scenario, R.id.timeForGraphic, 1);
            ActivityComposeActions.scrollChart(compose);
            await(() -> {
                boolean[] ready={false};scenario.onActivity(activity -> {
                    ChartData<?> data=activeChart(activity) == null ? null : activeChart(activity).getData();
                    ready[0]=data!=null&&data.getDataSetByIndex(0).getEntryCount()==7;
                });return ready[0];
            });
            assertTrue(pages.get()>=4);
            ActivityComposeActions.selectSpinner(compose, scenario, R.id.activityParameterEnum, 1);
            await(() -> dataReady(scenario,1));
            assertNull(weightPeriod);
            scenario.onActivity(activity -> assertEquals(72.5,
                    activeChart(activity).getData().getDataSetByIndex(0).getEntryForIndex(0).getY(),0));
            scenario.onActivity(activity -> {

                assertTrue(activeChart(activity) instanceof LineChart);
                assertEquals(View.GONE, activity.findViewById(R.id.barChart).getVisibility());
                assertEquals(View.VISIBLE, activity.findViewById(R.id.weightLineChart).getVisibility());
            });
            ActivityComposeActions.selectSpinner(compose, scenario, R.id.timeForGraphic, 3);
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
            ActivityComposeActions.click(compose, R.id.activityDateRange);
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
        try(ActivityScenario<DiaryTestHostActivity> scenario=launch()) {
            await(() -> visible(scenario,R.id.retryActivityChart));
            assertFalse(dataReady(scenario,2));
            failFood=false;
            ActivityComposeActions.click(compose, R.id.retryActivityChart);
            await(() -> dataReady(scenario,2));
            holdFood=true;
            scenario.onActivity(activity -> new androidx.lifecycle.ViewModelProvider(activity.getSupportFragmentManager().findFragmentById(android.R.id.content))
                    .get(ActivityOverviewViewModel.class).retryChart());
            ActivityComposeActions.selectSpinner(compose, scenario, R.id.activityParameterEnum, 1);
            await(() -> dataReady(scenario,1));
            foodGate.countDown();
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            assertTrue(dataReady(scenario,1));
        }
    }
    @Test public void selectedPointDetailsSurviveAnUnrelatedInputUpdateAndSwitchToWeight() {
        try (ActivityScenario<DiaryTestHostActivity> scenario=launch()) {
            await(() -> dataReady(scenario,2));
            scenario.onActivity(activity -> {
                BarLineChartBase<?> chart=activeChart(activity);
                chart.highlightValue(chart.getData().getDataSetByIndex(0).getEntryForIndex(0).getX(),0,true);
            });
            String selected=ActivityComposeActions.text(compose,R.id.activityChartDetails);
            assertTrue(selected.contains("300"));
            ActivityComposeActions.input(compose,"73");
            assertEquals(selected,ActivityComposeActions.text(compose,R.id.activityChartDetails));
            scenario.onActivity(activity -> {

                assertNotNull(activeChart(activity).getHighlighted());
            });
            ActivityComposeActions.selectSpinner(compose, scenario, R.id.activityParameterEnum, 1);
            await(() -> dataReady(scenario,1));
            scenario.onActivity(activity -> {
                BarLineChartBase<?> chart=activeChart(activity);
                chart.highlightValue(chart.getData().getDataSetByIndex(0).getEntryForIndex(0).getX(),0,true);
            });
            assertTrue(ActivityComposeActions.text(compose,R.id.activityChartDetails).contains("72.5"));
        }
    }
    @Test public void historicalWeightRangeDoesNotFallBackToCurrentMonth() throws Exception {
        try(ActivityScenario<DiaryTestHostActivity> scenario=launch()) {
            scenario.onActivity(activity -> {
                androidx.fragment.app.Fragment fragment = activity.getSupportFragmentManager().findFragmentById(android.R.id.content);
                ActivityOverviewViewModel model = new androidx.lifecycle.ViewModelProvider(fragment).get(ActivityOverviewViewModel.class);
                model.setMode(1);
                model.selectRange(LocalDate.now().minusYears(1), LocalDate.now().minusYears(1), "chart-session");
            });
            await(() -> {
                boolean[] ready = {false};
                scenario.onActivity(activity -> {
                    ActivityOverviewViewModel model = new androidx.lifecycle.ViewModelProvider(activity.getSupportFragmentManager().findFragmentById(android.R.id.content)).get(ActivityOverviewViewModel.class);
                    var state = model.getState().getValue();
                    ready[0] = !state.getChartLoading() && state.getChart() != null && state.getChart().points.isEmpty();
                });
                return ready[0];
            });
            assertNull(weightPeriod);
        }
    }

    private BarLineChartBase<?> activeChart(android.app.Activity activity) {
        return (BarLineChartBase<?>)activity.findViewById(
                new androidx.lifecycle.ViewModelProvider(((DiaryTestHostActivity)activity).getSupportFragmentManager().findFragmentById(android.R.id.content))
                    .get(ActivityOverviewViewModel.class).getState().getValue().getMode()==1 ?R.id.weightLineChart:R.id.barChart);
    }
    private boolean pickerOpen(ActivityScenario<DiaryTestHostActivity> scenario) {
        boolean[] open={false};scenario.onActivity(activity -> {
            androidx.fragment.app.Fragment fragment=activity.getSupportFragmentManager().findFragmentById(android.R.id.content);
            open[0]=fragment.getChildFragmentManager().findFragmentByTag("chart-date-range")!=null;
        });return open[0];
    }
    private boolean dataReady(ActivityScenario<DiaryTestHostActivity> scenario,int count) {
        ActivityComposeActions.scrollChart(compose);
        compose.waitForIdle();
        boolean[] ready={false};scenario.onActivity(activity -> {
            ChartData<?> data=activeChart(activity) == null ? null : activeChart(activity).getData();
            var state = new androidx.lifecycle.ViewModelProvider(activity.getSupportFragmentManager().findFragmentById(android.R.id.content))
                    .get(ActivityOverviewViewModel.class).getState().getValue();
            chartState = "mode="+state.getMode()+" loading="+state.getChartLoading()+" failed="+state.getChartError()+" points="+(state.getChart()==null?-1:state.getChart().points.size())+" native="+(activeChart(activity)!=null);
            ready[0]=!state.getChartLoading()&&data!=null&&data.getDataSetCount()==count;
        });return ready[0];
    }
    private boolean visible(ActivityScenario<DiaryTestHostActivity> scenario,int id) {
        return ActivityComposeActions.exists(compose, id);
    }
    private void await(BooleanSupplier condition) {
        long end=android.os.SystemClock.elapsedRealtime()+8000;
        while(android.os.SystemClock.elapsedRealtime()<end){if(condition.getAsBoolean())return;android.os.SystemClock.sleep(40);}
        fail("Timed out waiting for activity chart: "+chartState);
    }
}
