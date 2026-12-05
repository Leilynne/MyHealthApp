package com.example.myhealth.ui.heart;

import com.example.myhealth.time.ApiDateTime;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Each measurement keeps its own slot, including measurements at the same time. */
final class HeartChartData {
    static final class Point {
        final float x;
        final int value;
        final HeartParameterDto measurement;

        Point(float x, int value, HeartParameterDto measurement) {
            this.x = x;
            this.value = value;
            this.measurement = measurement;
        }
    }

    static final class Series {
        final String label;
        final boolean upper;
        final String arm;
        final List<Point> points = new ArrayList<>();

        Series(String label, boolean upper, String arm) {
            this.label = label;
            this.upper = upper;
            this.arm = arm;
        }
    }

    final List<String> labels = new ArrayList<>();
    final List<Series> series = new ArrayList<>();

    static HeartChartData build(List<HeartParameterDto> measurements, boolean pressure, String period) {
        HeartChartData result = new HeartChartData();
        List<HeartParameterDto> sorted = new ArrayList<>(measurements);
        sorted.sort(Comparator.comparing(item -> timestamp(item.datetime)));
        Map<String, Series> groups = new LinkedHashMap<>();
        for (int i = 0; i < sorted.size(); i++) {
            HeartParameterDto item = sorted.get(i);
            result.labels.add(ApiDateTime.format(item.datetime,
                    "day".equals(period) ? "HH:mm" : "dd.MM HH:mm"));
            if (pressure) {
                String arm = "left".equals(item.arm) ? "left" : "right".equals(item.arm) ? "right" : "unknown";
                String title = armLabel(arm);
                Series upper = groups.computeIfAbsent(arm + ":upper",
                        key -> new Series(title + " · верхнее", true, arm));
                Series lower = groups.computeIfAbsent(arm + ":lower",
                        key -> new Series(title + " · нижнее", false, arm));
                upper.points.add(new Point(i - 0.18f, item.systola, item));
                lower.points.add(new Point(i + 0.18f, item.diastola, item));
            } else {
                Series pulse = groups.computeIfAbsent("pulse", key -> new Series("ЧСС, уд/мин", false, ""));
                pulse.points.add(new Point(i, item.heartbeat, item));
            }
        }
        result.series.addAll(groups.values());
        return result;
    }

    private static Instant timestamp(String datetime) {
        try {
            return ApiDateTime.parse(datetime);
        } catch (DateTimeParseException e) {
            return Instant.MAX;
        }
    }

    static String armLabel(String arm) {
        if ("left".equals(arm)) return "Левая";
        if ("right".equals(arm)) return "Правая";
        return "Рука не указана";
    }
}
