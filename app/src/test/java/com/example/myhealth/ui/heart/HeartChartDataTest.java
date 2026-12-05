package com.example.myhealth.ui.heart;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.TimeZone;

import static org.junit.Assert.*;

public class HeartChartDataTest {
    private HeartParameterDto measurement(String arm, String time, int upper, int lower) {
        HeartParameterDto item = new HeartParameterDto();
        item.arm = arm;
        item.datetime = time;
        item.systola = upper;
        item.diastola = lower;
        item.heartbeat = 72;
        return item;
    }

    @Test
    public void pressureKeepsBothValuesAndBothArmsAtTheirMeasurementSlot() {
        HeartParameterDto right = measurement("right", "2026-12-05T10:00:00Z", 130, 85);
        HeartParameterDto left = measurement("left", "2026-12-04T10:00:00Z", 120, 80);
        HeartChartData model = HeartChartData.build(Arrays.asList(right, left), true, "week");
        assertEquals(4, model.series.size());
        assertEquals("Левая · верхнее", model.series.get(0).label);
        assertEquals("Левая · нижнее", model.series.get(1).label);
        assertEquals("Правая · верхнее", model.series.get(2).label);
        assertEquals("Правая · нижнее", model.series.get(3).label);
        int[] values = {120, 80, 130, 85};
        float[] positions = {-0.18f, 0.18f, 0.82f, 1.18f};
        for (int i = 0; i < 4; i++) {
            assertEquals(values[i], model.series.get(i).points.get(0).value);
            assertEquals(positions[i], model.series.get(i).points.get(0).x, 0.001f);
            assertSame(i < 2 ? left : right, model.series.get(i).points.get(0).measurement);
        }
    }

    @Test
    public void labelsUseLocalTimeAndIncludeDatesForWeekAndMonth() {
        TimeZone original = TimeZone.getDefault();
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Yekaterinburg"));
            HeartParameterDto item = measurement("left", "2026-12-04T22:30:00Z", 120, 80);
            assertEquals("03:30", HeartChartData.build(Collections.singletonList(item), true, "day").labels.get(0));
            for (String period : Arrays.asList("week", "month")) {
                assertEquals("05.12 03:30", HeartChartData.build(Collections.singletonList(item), true, period).labels.get(0));
            }
        } finally {
            TimeZone.setDefault(original);
        }
    }

    @Test
    public void missingDateAndArmDoNotDiscardMeasurement() {
        HeartParameterDto item = measurement(null, null, 120, 80);
        HeartChartData model = HeartChartData.build(Collections.singletonList(item), true, "week");
        assertEquals("—", model.labels.get(0));
        assertEquals("Рука не указана · верхнее", model.series.get(0).label);
        assertEquals(80, model.series.get(1).points.get(0).value);
    }

    @Test
    public void pulseAndSimultaneousMeasurementsKeepSeparateSlots() {
        HeartParameterDto left = measurement("left", "2026-12-05T10:00:00Z", 120, 80);
        HeartParameterDto right = measurement("right", left.datetime, 130, 85);
        right.heartbeat = 78;
        HeartChartData model = HeartChartData.build(Arrays.asList(left, right), false, "day");
        assertEquals(1, model.series.size());
        assertEquals(2, model.labels.size());
        assertEquals(72, model.series.get(0).points.get(0).value);
        assertEquals(78, model.series.get(0).points.get(1).value);
        assertEquals(1f, model.series.get(0).points.get(1).x, 0f);
        assertTrue(HeartChartData.build(Collections.emptyList(), true, "day").series.isEmpty());
    }
}
