package com.example.myhealth.ui.heart;

import android.view.View;
import java.util.function.Consumer;
import android.widget.TextView;
import androidx.core.content.ContextCompat;
import com.example.myhealth.R;
import com.example.myhealth.health.WatchHeartPoint;
import com.example.myhealth.health.WatchHeartSummary;
import com.example.myhealth.time.ApiDateTime;
import com.github.mikephil.charting.charts.LineChart;
import com.github.mikephil.charting.components.XAxis;
import com.github.mikephil.charting.data.*;
import com.github.mikephil.charting.formatter.ValueFormatter;
import com.github.mikephil.charting.highlight.Highlight;
import com.github.mikephil.charting.interfaces.datasets.ILineDataSet;
import com.github.mikephil.charting.listener.OnChartValueSelectedListener;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

final class WatchHeartChart {
    static void draw(LineChart chart, TextView placeholder, TextView details, WatchHeartSummary summary, boolean singleDay) {
        draw(chart, placeholder, details, summary, singleDay, java.time.ZoneId.systemDefault());
    }
    static void draw(LineChart chart, TextView placeholder, TextView details, WatchHeartSummary summary, boolean singleDay, java.time.ZoneId zone) {
        draw(chart, value -> { placeholder.setText(value); placeholder.setVisibility(value == null ? View.GONE : View.VISIBLE); },
                value -> { details.setText(value); details.setVisibility(value == null ? View.GONE : View.VISIBLE); }, summary, singleDay, zone);
    }
    static void draw(LineChart chart, Consumer<String> placeholder, Consumer<String> details, WatchHeartSummary summary, boolean singleDay, java.time.ZoneId zone) {
        com.example.myhealth.ui.ChartAppearance.apply(chart);
        chart.clear();
        if (summary.getPoints().isEmpty()) {
            chart.setVisibility(View.GONE);
            placeholder.accept(chart.getContext().getString(R.string.watch_heart_empty));
            details.accept(null);
            return;
        }
        chart.setVisibility(View.VISIBLE);
        placeholder.accept(null);
        List<ILineDataSet> sets = new ArrayList<>();
        int averageColor = ContextCompat.getColor(chart.getContext(), R.color.food_action);
        for (List<WatchHeartPoint> segment : WatchHeartChartData.segments(summary)) {
            List<Entry> entries = new ArrayList<>();
            for (WatchHeartPoint p : segment) entries.add(new Entry(WatchHeartChartData.x(summary.getFromMs(), p),
                    (float) p.getAverage(), p));
            LineDataSet set = new LineDataSet(entries, chart.getContext().getString(R.string.watch_heart_average));
            set.setColor(averageColor);
            set.setLineWidth(2f);
            set.setDrawValues(false);
            set.setDrawCircles(segment.size() == 1);
            set.setCircleColor(averageColor); set.setCircleRadius(3f); set.setDrawCircleHole(false);
            set.setHighlightEnabled(true); set.setMode(LineDataSet.Mode.LINEAR);
            set.setHighLightColor(averageColor);
            set.setDrawHorizontalHighlightIndicator(false);
            sets.add(set);
        }
        chart.setData(new LineData(sets));
        chart.getLegend().setEnabled(false);
        chart.getAxisLeft().resetAxisMinimum(); chart.getAxisLeft().resetAxisMaximum();
        XAxis axis = chart.getXAxis(); axis.setPosition(XAxis.XAxisPosition.BOTTOM); axis.setLabelCount(4, false);
        axis.setAxisMinimum(0); axis.setAxisMaximum((summary.getToMs() - summary.getFromMs()) / 60000f);
        axis.setGranularity(singleDay ? 60 : 1440); axis.setLabelRotationAngle(0);
        axis.setAvoidFirstLastClipping(true);
        axis.setValueFormatter(new ValueFormatter() {
            @Override public String getFormattedValue(float value) {
                return format(summary.getFromMs() + (long) (value * 60000), singleDay ? "HH:mm" : "dd.MM", zone);
            }
        });
        details.accept(chart.getContext().getString(R.string.watch_heart_tap_hint));
        chart.setOnChartValueSelectedListener(new OnChartValueSelectedListener() {
            @Override public void onValueSelected(Entry entry, Highlight highlight) {
                WatchHeartPoint point = (WatchHeartPoint) entry.getData();
                details.accept(chart.getContext().getString(R.string.watch_heart_details,
                        format(point.getFirstSampleMs(), "dd.MM HH:mm", zone), format(point.getLastSampleMs(), "dd.MM HH:mm", zone),
                        point.getAverage(), point.getMinimum(), point.getMaximum()));
            }
            @Override public void onNothingSelected() { details.accept(chart.getContext().getString(R.string.watch_heart_tap_hint)); }
        });
        chart.notifyDataSetChanged(); chart.fitScreen(); chart.invalidate();
    }
    private static String format(long millis, String pattern, java.time.ZoneId zone) { return ApiDateTime.format(Instant.ofEpochMilli(millis).toString(), pattern, zone); }
}
