package com.example.myhealth.ui.heart;

import android.widget.TextView;
import androidx.core.content.ContextCompat;
import com.example.myhealth.R;
import com.example.myhealth.health.WatchHeartPoint;
import com.example.myhealth.health.WatchHeartSummary;
import com.example.myhealth.time.ApiDateTime;
import com.github.mikephil.charting.charts.LineChart;
import com.github.mikephil.charting.components.Legend;
import com.github.mikephil.charting.components.LegendEntry;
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
        int boundsColor = ContextCompat.getColor(chart.getContext(), R.color.chart_secondary);
        for (List<WatchHeartPoint> segment : WatchHeartChartData.segments(summary)) {
            for (int metric = 0; metric < 3; metric++) {
                List<Entry> entries = new ArrayList<>();
                for (WatchHeartPoint p : segment) entries.add(new Entry(WatchHeartChartData.x(summary.getFromMs(), p),
                        metric == 0 ? (float) p.getAverage() : metric == 1 ? p.getMinimum() : p.getMaximum(), p));
                LineDataSet set = new LineDataSet(entries, "");
                set.setColor(metric == 0 ? averageColor : boundsColor);
                set.setLineWidth(metric == 0 ? 2f : 1f);
                set.setDrawValues(false); set.setDrawCircles(segment.size() == 1 || (metric == 0 && summary.getPoints().size() < 30));
                set.setCircleColor(metric == 0 ? averageColor : boundsColor); set.setCircleRadius(3f); set.setDrawCircleHole(false);
                set.setHighlightEnabled(metric == 0); set.setMode(LineDataSet.Mode.LINEAR);
                if (metric != 0) set.enableDashedLine(5f, 4f, 0f);
                sets.add(set);
            }
        }
        chart.setData(new LineData(sets));
        chart.getLegend().setCustom(new LegendEntry[]{
                new LegendEntry(chart.getContext().getString(R.string.watch_heart_average), Legend.LegendForm.LINE, Float.NaN, 2f, null, averageColor),
                new LegendEntry(chart.getContext().getString(R.string.watch_heart_bounds), Legend.LegendForm.LINE, Float.NaN, 1f, null, boundsColor)
        });
        chart.getAxisLeft().resetAxisMinimum(); chart.getAxisLeft().resetAxisMaximum();
        XAxis axis = chart.getXAxis(); axis.setPosition(XAxis.XAxisPosition.BOTTOM); axis.setLabelCount(4, false);
        axis.setAxisMinimum(0); axis.setAxisMaximum((summary.getToMs() - summary.getFromMs()) / 60000f);
        axis.setGranularity(1); axis.setLabelRotationAngle(-30f);
        axis.setValueFormatter(new ValueFormatter() {
            @Override public String getFormattedValue(float value) {
                return format(summary.getFromMs() + (long) (value * 60000), singleDay ? "HH:mm" : "dd.MM HH:mm");
            }
        });
        String last = summary.getLastSampleMs() == null ? "—" : format(summary.getLastSampleMs(), "dd.MM.yyyy HH:mm");
        String overview = chart.getContext().getString(R.string.watch_heart_summary, summary.getTotalSamples(), last);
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
