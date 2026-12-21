package com.example.myhealth.ui.heart;

import android.content.Context;
import android.view.View;
import com.example.myhealth.R;
import com.example.myhealth.time.ApiDateTime;
import com.github.mikephil.charting.charts.BarChart;
import java.util.function.Consumer;
import com.github.mikephil.charting.animation.Easing;
import com.github.mikephil.charting.components.XAxis;
import com.github.mikephil.charting.data.BarData;
import com.github.mikephil.charting.data.BarDataSet;
import com.github.mikephil.charting.data.BarEntry;
import com.github.mikephil.charting.data.Entry;
import com.github.mikephil.charting.highlight.Highlight;
import com.github.mikephil.charting.interfaces.datasets.IBarDataSet;
import com.github.mikephil.charting.listener.OnChartValueSelectedListener;
import com.github.mikephil.charting.formatter.IndexAxisValueFormatter;

import java.util.ArrayList;
import java.util.List;

/** Drawing only; loading and selection belong to HeartViewModel. */
final class HeartChartRenderer {
    private final Context context;
    private final BarChart chart;
    private final Consumer<String> details;
    HeartChartRenderer(Context context, BarChart chart, Consumer<String> details) { this.context = context; this.chart = chart; this.details = details; }
    void draw(List<HeartParameterDto> data, boolean pressure, com.example.myhealth.ui.charts.ChartDateRange range) {
        boolean singleDay = range.singleDay();
        com.example.myhealth.ui.ChartAppearance.apply(chart);
        chart.highlightValues(null);
        details.accept(data == null || data.isEmpty() ? null : context.getString(R.string.heart_chart_tap_hint));
        if (data == null || data.isEmpty()) {
            chart.clear();
            chart.invalidate();
            return;
        }

        final java.time.ZoneId zone = range.zone;
        HeartChartData model = HeartChartData.build(data, pressure, singleDay, zone);
        List<IBarDataSet> sets = new ArrayList<>();
        float maxY = 0;
        for (HeartChartData.Series series : model.series) {
            List<BarEntry> entries = new ArrayList<>();
            for (HeartChartData.Point point : series.points) {
                entries.add(new BarEntry(point.x, point.value, point.measurement));
                maxY = Math.max(maxY, point.value);
            }
            BarDataSet set = new BarDataSet(entries, series.label);
            int color = R.color.food_action;
            if (pressure) {
                if ("left".equals(series.arm)) {
                    color = series.upper ? R.color.heart_left_upper : R.color.heart_left_lower;
                } else if ("right".equals(series.arm)) {
                    color = series.upper ? R.color.heart_right_upper : R.color.heart_right_lower;
                } else {
                    color = series.upper ? R.color.app_text : R.color.app_text_secondary;
                }
            }
            set.setColor(androidx.core.content.ContextCompat.getColor(context, color));
            sets.add(set);
        }
        BarData barData = new BarData(sets);
        barData.setBarWidth(pressure ? 0.3f : 0.4f);
        barData.setDrawValues(false);
        chart.setData(barData);
        com.example.myhealth.ui.ChartAppearance.apply(chart);
        chart.getLegend().setTextSize(12f);
        chart.getLegend().setWordWrapEnabled(true);
        chart.getLegend().setXEntrySpace(12f);
        chart.getLegend().setYEntrySpace(6f);

        XAxis xAxis = chart.getXAxis();
        xAxis.setPosition(XAxis.XAxisPosition.BOTTOM);
        xAxis.setGranularity(1f);
        xAxis.setAxisMinimum(-0.5f);
        xAxis.setAxisMaximum(model.labels.size() - 0.5f);
        xAxis.setValueFormatter(new IndexAxisValueFormatter(model.labels));
        xAxis.setLabelRotationAngle(-45f);
        xAxis.setDrawLabels(true);
        xAxis.setLabelCount(Math.min(5, Math.max(2, model.labels.size())), false);

        // Bars represent absolute values, so their baseline stays at zero.
        chart.getAxisLeft().setAxisMinimum(0);
        chart.getAxisLeft().setAxisMaximum(Math.max(1, maxY * 1.15f));
        chart.notifyDataSetChanged();
        chart.fitScreen();
        chart.setVisibleXRangeMaximum(singleDay ? 6f : 4f);
        chart.moveViewToX(0);
        chart.setOnChartValueSelectedListener(new OnChartValueSelectedListener() {
            @Override
            public void onValueSelected(Entry entry, Highlight highlight) {
                HeartParameterDto item = (HeartParameterDto) entry.getData();
                String time = ApiDateTime.format(item.datetime, "dd.MM.yyyy HH:mm", zone);
                details.accept(pressure
                        ? context.getString(R.string.heart_chart_pressure_details, time,
                                HeartChartData.armLabel(item.arm), item.systola, item.diastola)
                        : context.getString(R.string.heart_chart_pulse_details, time, item.heartbeat));
            }

            @Override
            public void onNothingSelected() {
                details.accept(context.getString(R.string.heart_chart_tap_hint));
            }
        });
        chart.invalidate();
        chart.animateY(500, Easing.EaseInOutCubic);
    }

}
