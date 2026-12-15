package com.example.myhealth.ui.activity;

import com.example.myhealth.models.FoodItem;
import com.example.myhealth.ui.charts.ChartDateRange;
import com.example.myhealth.models.WeightParameterResponse;
import com.example.myhealth.ui.diary.FoodIntakeItem;
import com.google.gson.Gson;
import org.junit.Test;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import static org.junit.Assert.*;

public class ActivityChartDataTest {
    private final Gson gson = new Gson();
    private ExerciseSessionDto session(String date, int kcal) {
        ExerciseSessionDto row = new ExerciseSessionDto(); row.performedAt = date; row.totalKcal = kcal; return row;
    }
    private FoodIntakeItem meal(String date, int grams) {
        return gson.fromJson("{\"foodId\":1,\"amount\":" + grams + ",\"date\":\"" + date + "\"}", FoodIntakeItem.class);
    }
    @Test public void pairsDailyTotalsUsingLocalExerciseDatesAndFractionalFoodPortions() {
        FoodItem food = new FoodItem(); food.setCalories(47);
        LocalDate start = LocalDate.of(2026,12,5), end = start.plusDays(2);
        ActivityChartData data = ActivityChartData.calories(start, end,
                Arrays.asList(session("2026-12-04T22:00:00Z",100), session("2026-12-05T09:00:00Z",200),
                        session("2026-12-06T22:00:00Z",50), session("2026-12-03T22:00:00Z",999)),
                Arrays.asList(meal("2026-12-05",50),meal("2026-12-05",25)),
                Collections.singletonMap(1,food), ZoneId.of("Asia/Yekaterinburg"));
        assertEquals(3,data.points.size());
        assertEquals(300,data.points.get(0).spent,0);
        assertEquals(35.25,data.points.get(0).consumed,0);
        assertEquals(0,data.points.get(1).spent,0);
        assertEquals(0,data.points.get(1).consumed,0);
        assertEquals(50,data.points.get(2).spent,0);
    }
    @Test public void foodOnlyDaysAreIncludedAndTrulyEmptyRangeIsEmpty() {
        LocalDate day = LocalDate.of(2026,12,5);
        FoodItem food = new FoodItem(); food.setCalories(160);
        ActivityChartData data = ActivityChartData.calories(day,day,Collections.emptyList(),
                Collections.singletonList(meal(day.toString(),150)),Collections.singletonMap(1,food),ZoneId.of("UTC"));
        assertEquals(0,data.points.get(0).spent,0);
        assertEquals(240,data.points.get(0).consumed,0);
        assertTrue(ActivityChartData.calories(day,day,Collections.emptyList(),Collections.emptyList(),
                Collections.emptyMap(),ZoneId.of("UTC")).points.isEmpty());
    }
    @Test(expected=IllegalArgumentException.class) public void missingFoodMustNotProduceMisleadingZeroCalories() {
        LocalDate day = LocalDate.of(2026,12,5);
        ActivityChartData.calories(day,day,Collections.emptyList(),Collections.singletonList(meal(day.toString(),100)),
                Collections.emptyMap(),ZoneId.of("UTC"));
    }
    @Test public void weightRetainsFractionalMeasurementsIncludingSameTimestampInChronologicalOrder() {
        WeightParameterResponse a = new WeightParameterResponse(); a.datetime="2026-12-05T12:00:00Z"; a.weight=72.5;
        WeightParameterResponse b = new WeightParameterResponse(); b.datetime="2026-12-05T09:00:00Z"; b.weight=73.25;
        ActivityChartData data=ActivityChartData.weights(Arrays.asList(a,b,a),new ChartDateRange(LocalDate.of(2026,12,4), LocalDate.of(2026,12,6)));
        assertTrue(data.weightMode);
        assertEquals(3,data.points.size());
        assertEquals(73.25,data.points.get(0).weight,0);
        assertEquals(72.5,data.points.get(1).weight,0);
        assertEquals(72.5,data.points.get(2).weight,0);
    }
    @Test public void periodsUseCalendarDaysAndIncludeBothRangeEnds() {
        LocalDate day=LocalDate.of(2026,12,6);
        assertEquals(day,ChartDateRange.preset(day,0).from);
        assertEquals(LocalDate.of(2026,11,30),ChartDateRange.preset(day,1).from);
        assertEquals(LocalDate.of(2026,12,1),ChartDateRange.preset(day,2).from);
    }
    @Test public void providerTotalsAndManualCaloriesAreCombinedOnlyOnce() {
        LocalDate day = LocalDate.of(2026,12,8);
        var summary = new com.example.myhealth.health.ActivitySummary("UTC", List.of(
                new com.example.myhealth.health.ActivitySummaryDay(day.toString(), 60, 100.0, 160.0, true, 3600000, 86400000)));
        ActivityChartData data = ActivityChartData.caloriesWithSummary(day,day,summary,List.of(),Map.of(),ZoneId.of("UTC"));
        assertEquals(160,data.points.get(0).spent,0);
        assertTrue(data.points.get(0).spentKnown);
    }
    @Test public void missingProviderDataIsDifferentFromZeroAndNoCalorieWorkoutsDoNotCreateBars() {
        LocalDate day = LocalDate.of(2026,12,8);
        var unknown = new com.example.myhealth.health.ActivitySummary("UTC", List.of(
                new com.example.myhealth.health.ActivitySummaryDay(day.toString(),0,null,null,false,0,86400000)));
        assertTrue(ActivityChartData.caloriesWithSummary(day,day,unknown,List.of(),Map.of(),ZoneId.of("UTC")).points.isEmpty());
        var zero = new com.example.myhealth.health.ActivitySummary("UTC", List.of(
                new com.example.myhealth.health.ActivitySummaryDay(day.toString(),0,0.0,0.0,true,60000,86400000)));
        var data = ActivityChartData.caloriesWithSummary(day,day,zero,List.of(),Map.of(),ZoneId.of("UTC"));
        assertEquals(1,data.points.size()); assertEquals(0,data.points.get(0).spent,0); assertTrue(data.points.get(0).spentKnown);
    }
}
