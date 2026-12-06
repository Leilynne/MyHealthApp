package com.example.myhealth.ui.activity;

import com.example.myhealth.ui.charts.ChartDateRange;
import com.example.myhealth.models.FoodItem;
import com.example.myhealth.models.WeightParameterResponse;
import com.example.myhealth.time.ApiDateTime;
import com.example.myhealth.ui.diary.FoodIntakeItem;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** Calories use daily totals; weight keeps every individual measurement. */
final class ActivityChartData {
    static final class Point {
        final String label, datetime;
        double spent, consumed, weight;
        Point(String label, String datetime) { this.label = label; this.datetime = datetime; }
    }
    final boolean weightMode;
    final List<Point> points = new ArrayList<>();
    private ActivityChartData(boolean weightMode) { this.weightMode = weightMode; }

    static LocalDate start(LocalDate today, TimePeriod period) {
        if (period == TimePeriod.WEEK) return today.minusDays(6);
        if (period == TimePeriod.MONTH) return today.minusMonths(1).plusDays(1);
        return today;
    }

    static ActivityChartData calories(LocalDate start, LocalDate end, List<ExerciseSessionDto> sessions,
                                      List<FoodIntakeItem> meals, Map<Integer, FoodItem> foods, ZoneId zone) {
        ActivityChartData result = new ActivityChartData(false);
        Map<LocalDate, Point> days = new LinkedHashMap<>();
        for (LocalDate day = start; !day.isAfter(end); day = day.plusDays(1)) {
            days.put(day, new Point(day.format(DateTimeFormatter.ofPattern("dd.MM")), day.toString()));
        }
        boolean hasData = false;
        for (ExerciseSessionDto session : sessions) {
            LocalDate date = ApiDateTime.parse(session.performedAt).atZone(zone).toLocalDate();
            Point point = days.get(date);
            if (point != null) { point.spent += session.totalKcal; hasData = true; }
        }
        for (FoodIntakeItem meal : meals) {
            if (meal.getDate() == null) throw new IllegalArgumentException("Missing meal date");
            Point point = days.get(LocalDate.parse(meal.getDate()));
            if (point == null) continue;
            FoodItem food = foods.get(meal.getFoodId());
            if (food == null) throw new IllegalArgumentException("Missing food details");
            point.consumed += food.getCalories() * (meal.getAmount() / 100.0);
            hasData = true;
        }
        if (hasData) result.points.addAll(days.values());
        return result;
    }

    static ActivityChartData weights(List<WeightParameterResponse> rows, TimePeriod period) {
        return weights(rows, null, period == TimePeriod.DAY);
    }

    static ActivityChartData weights(List<WeightParameterResponse> rows, ChartDateRange range) {
        return weights(rows, range, range.singleDay());
    }

    private static ActivityChartData weights(List<WeightParameterResponse> rows, ChartDateRange range, boolean singleDay) {
        ActivityChartData result = new ActivityChartData(true);
        List<WeightParameterResponse> sorted = new ArrayList<>(rows);
        sorted.sort(Comparator.comparing(row -> ApiDateTime.parse(row.datetime)));
        for (WeightParameterResponse row : sorted) {
            if (range != null && !range.contains(row.datetime, ZoneId.systemDefault())) continue;
            Point point = new Point(ApiDateTime.format(row.datetime,
                    singleDay ? "HH:mm" : "dd.MM HH:mm"), row.datetime);
            point.weight = row.weight;
            result.points.add(point);
        }
        return result;
    }
}
