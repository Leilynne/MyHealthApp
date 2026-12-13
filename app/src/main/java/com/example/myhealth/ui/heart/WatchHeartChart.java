package com.example.myhealth.ui.heart;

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
    static void draw(LineChart chart, TextView details, WatchHeartSummary summary, boolean singleDay) {
        com.example.myhealth.ui.ChartAppearance.apply(chart);
        chart.clear();
        if (summary.getPoints().isEmpty()) {
            chart.setNoDataText(chart.getContext().getString(R.string.watch_heart_empty));
            details.setText(R.string.watch_heart_empty); chart.invalidate(); return;
        }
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
                return format(summary.getFromMs() + (long) (value * 60000), singleDay ? "HH:mm" : "dd.MM");
            }
        });
        String last = summary.getLastSampleMs() == null ? "—" : format(summary.getLastSampleMs(), "dd.MM.yyyy HH:mm");
        long minutes = summary.getBucketMs() / 60000;
        String interval = minutes < 60 ? chart.getContext().getString(R.string.watch_heart_interval_minutes, minutes)
                : minutes % 60 == 0 ? chart.getContext().getString(R.string.watch_heart_interval_hours, minutes / 60)
                : chart.getContext().getString(R.string.watch_heart_interval_hours_minutes, minutes / 60, minutes % 60);
        String overview = chart.getContext().getString(R.string.watch_heart_aggregation, interval) + "\n"
                + chart.getContext().getString(R.string.watch_heart_summary, summary.getTotalSamples(), last);
        details.setText(overview);
        chart.setOnChartValueSelectedListener(new OnChartValueSelectedListener() {
            @Override public void onValueSelected(Entry entry, Highlight highlight) {
                WatchHeartPoint point = (WatchHeartPoint) entry.getData();
                details.setText(chart.getContext().getString(R.string.watch_heart_details,
                        format(point.getFirstSampleMs(), "dd.MM HH:mm"), format(point.getLastSampleMs(), "dd.MM HH:mm"),
                        point.getAverage(), point.getMinimum(), point.getMaximum(), point.getCount()));
            }
            @Override public void onNothingSelected() { details.setText(overview); }
        });
        chart.notifyDataSetChanged(); chart.fitScreen(); chart.invalidate();
    }
    private static String format(long millis, String pattern) { return ApiDateTime.format(Instant.ofEpochMilli(millis).toString(), pattern); }
}
