package com.example.myhealth.ui.activity;

import com.github.mikephil.charting.charts.BarLineChartBase;
import com.github.mikephil.charting.data.LineData;
import com.github.mikephil.charting.data.LineDataSet;
import com.github.mikephil.charting.formatter.ValueFormatter;
import android.view.View;


import com.example.myhealth.R;
import com.example.myhealth.time.ApiDateTime;
import com.github.mikephil.charting.charts.BarChart;
import com.github.mikephil.charting.charts.LineChart;
import java.util.function.Consumer;
import com.example.myhealth.validation.DecimalInput;
import com.github.mikephil.charting.animation.Easing;
import com.github.mikephil.charting.components.XAxis;
import com.github.mikephil.charting.data.BarData;
import com.github.mikephil.charting.data.BarDataSet;
import com.github.mikephil.charting.data.BarEntry;
import com.github.mikephil.charting.formatter.IndexAxisValueFormatter;
import com.github.mikephil.charting.data.Entry;
import com.github.mikephil.charting.highlight.Highlight;
import com.github.mikephil.charting.interfaces.datasets.IBarDataSet;
import com.github.mikephil.charting.listener.OnChartValueSelectedListener;

import java.util.ArrayList;
import java.util.List;

final class ActivityChartRenderer {
    private final android.content.Context context;
    private final BarChart barChart;
    private final LineChart weightLineChart;
    private final Consumer<String> onDetails;
    private int selectedMode;
    private com.example.myhealth.ui.charts.ChartDateRange range;
    ActivityChartRenderer(android.content.Context context, BarChart barChart, LineChart weightLineChart, Consumer<String> onDetails) {
        this.context = context; this.barChart = barChart; this.weightLineChart = weightLineChart; this.onDetails = onDetails;
    }
    private void details(int resource) { onDetails.accept(getString(resource)); }
    private String getString(int id, Object... args) { return args.length == 0 ? context.getString(id) : context.getString(id, args); }
    void render(ActivityOverviewSource.Chart chart, int mode, com.example.myhealth.ui.charts.ChartDateRange range, boolean loading, boolean failed) {
        this.range = range; selectedMode = mode;
        barChart.setVisibility(mode == 1 ? View.GONE : View.VISIBLE);
        weightLineChart.setVisibility(mode == 1 ? View.VISIBLE : View.GONE);
        activeChart().clear();
        com.example.myhealth.ui.ChartAppearance.apply(activeChart());
        activeChart().setNoDataText(getString(loading ? R.string.activity_chart_loading : failed ? R.string.activity_chart_failed : R.string.page_empty));
        onDetails.accept(loading || failed ? getString(loading ? R.string.activity_chart_loading : R.string.activity_chart_failed) : null);
        if (chart != null) drawChart(chart);
        activeChart().invalidate();
    }
    void dispose() {
        barChart.setOnChartValueSelectedListener(null); weightLineChart.setOnChartValueSelectedListener(null);
        barChart.clear(); weightLineChart.clear();
    }
    private BarLineChartBase<?> activeChart() {
        return selectedMode == 1 ? weightLineChart : barChart;
    }

    private void drawChart(ActivityOverviewSource.Chart model) {
        final java.time.ZoneId zone = range.zone;
        if (model.weightMode) { drawWeightLine(model); return; }
        barChart.highlightValues(null);
        com.example.myhealth.ui.ChartAppearance.apply(barChart);
        onDetails.accept(model.points.isEmpty() ? null : getString(R.string.activity_chart_tap_hint));
        if (model.points.isEmpty()) {
            barChart.clear();
            barChart.invalidate();
            return;
        }
        List<BarEntry> first = new ArrayList<>(), second = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        float maxY = 0;
        for (int i = 0; i < model.points.size(); i++) {
            ActivityOverviewSource.Point point = model.points.get(i);
            labels.add(point.label);
            float value = (float) (model.weightMode ? point.weight : point.spent);
            if (model.weightMode || point.spentKnown) first.add(new BarEntry(model.weightMode ? i : i - 0.18f, value, point));
            maxY = Math.max(maxY, value);
            if (!model.weightMode) {
                second.add(new BarEntry(i + 0.18f, (float) point.consumed, point));
                maxY = Math.max(maxY, (float) point.consumed);
            }
        }
        BarDataSet primary = new BarDataSet(first, getString(model.weightMode
                ? R.string.activity_chart_weight_series : R.string.activity_chart_spent));
        primary.setColor(androidx.core.content.ContextCompat.getColor(context, R.color.food_action));
        List<IBarDataSet> sets = new ArrayList<>();
        sets.add(primary);
        if (!model.weightMode) {
            BarDataSet consumed = new BarDataSet(second, getString(R.string.activity_chart_consumed));
            consumed.setColor(androidx.core.content.ContextCompat.getColor(context, R.color.chart_secondary));
            sets.add(consumed);
        }
        BarData data = new BarData(sets);
        data.setBarWidth(model.weightMode ? 0.4f : 0.3f);
        data.setDrawValues(false);
        barChart.setData(data);
        com.example.myhealth.ui.ChartAppearance.apply(barChart);
        barChart.getLegend().setTextSize(12f);
        barChart.getLegend().setWordWrapEnabled(true);
        barChart.getLegend().setXEntrySpace(12f);
        barChart.getLegend().setYEntrySpace(6f);
        XAxis xAxis = barChart.getXAxis();
        xAxis.setPosition(XAxis.XAxisPosition.BOTTOM);
        xAxis.setGranularity(1f);
        xAxis.setAxisMinimum(-0.5f);
        xAxis.setAxisMaximum(model.points.size() - 0.5f);
        xAxis.setValueFormatter(new IndexAxisValueFormatter(labels));
        xAxis.setLabelRotationAngle(-45f);
        xAxis.setDrawLabels(true);
        xAxis.setLabelCount(Math.min(5, Math.max(2, labels.size())), false);
        barChart.getAxisLeft().setGranularity(1f);
        barChart.getAxisLeft().setValueFormatter(new ValueFormatter() {
            @Override public String getFormattedValue(float value) {
                return DecimalInput.formatCalories(value);
            }
        });
        barChart.getAxisLeft().setAxisMinimum(0);
        barChart.getAxisLeft().setAxisMaximum(Math.max(1, maxY * 1.15f));
        barChart.notifyDataSetChanged();
        barChart.fitScreen();
        barChart.setVisibleXRangeMaximum(range.singleDay() ? 6f : 4f);
        // Daily calorie ranges include quiet days: open the most recent days first.
        barChart.moveViewToX(model.weightMode ? 0 : Math.max(0,
                model.points.size() - (range.singleDay() ? 6 : 4)));
        barChart.setOnChartValueSelectedListener(new OnChartValueSelectedListener() {
            @Override public void onValueSelected(Entry entry, Highlight highlight) {
                ActivityOverviewSource.Point point = (ActivityOverviewSource.Point) entry.getData();
                onDetails.accept(model.weightMode
                        ? getString(R.string.activity_chart_weight_details,
                                ApiDateTime.format(point.datetime, "dd.MM.yyyy HH:mm", zone), DecimalInput.format(point.weight))
                        : getString(point.manualOnly ? R.string.activity_chart_manual_calorie_details : R.string.activity_chart_calorie_details,
                                java.time.LocalDate.parse(point.datetime).format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy")),
                                point.spentKnown ? DecimalInput.formatCalories(point.spent) : getString(R.string.activity_missing_energy), DecimalInput.formatCalories(point.consumed)));
            }
            @Override public void onNothingSelected() {
                details(R.string.activity_chart_tap_hint);
            }
        });
        barChart.invalidate();
        barChart.animateY(500, Easing.EaseInOutCubic);
    }

    private void drawWeightLine(ActivityOverviewSource.Chart model) {
        final java.time.ZoneId zone = range.zone;
        com.example.myhealth.ui.ChartAppearance.apply(weightLineChart);
        weightLineChart.highlightValues(null);
        onDetails.accept(model.points.isEmpty() ? null : getString(R.string.weight_chart_tap_hint));
        if (model.points.isEmpty()) {
            weightLineChart.clear(); weightLineChart.invalidate(); return;
        }
        java.time.Instant origin = ApiDateTime.parse(model.points.get(0).datetime);
        List<Entry> entries = new ArrayList<>();
        float minY = Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        for (ActivityOverviewSource.Point point : model.points) {
            float x = java.time.Duration.between(origin, ApiDateTime.parse(point.datetime)).toMillis() / 3600000f;
            entries.add(new Entry(x, (float) point.weight, point));
            minY = Math.min(minY, (float) point.weight); maxY = Math.max(maxY, (float) point.weight);
        }
        LineDataSet series = new LineDataSet(entries, getString(R.string.activity_chart_weight_series));
        int color = androidx.core.content.ContextCompat.getColor(context, R.color.food_action);
        series.setColor(color); series.setCircleColor(color); series.setHighLightColor(color);
        series.setLineWidth(2.5f); series.setCircleRadius(4f); series.setDrawCircleHole(false);
        series.setMode(LineDataSet.Mode.LINEAR); series.setDrawValues(false);
        weightLineChart.setData(new LineData(series));
        XAxis axis = weightLineChart.getXAxis();
        axis.setPosition(XAxis.XAxisPosition.BOTTOM);
        float lastX = entries.get(entries.size() - 1).getX();
        float pad = Math.max(0.1f, lastX * 0.04f);
        axis.setAxisMinimum(-pad); axis.setAxisMaximum(lastX + pad);
        axis.setLabelCount(4, false); axis.setLabelRotationAngle(-45f);
        boolean singleDay = range.singleDay();
        axis.setValueFormatter(new ValueFormatter() {
            @Override public String getFormattedValue(float x) {
                return ApiDateTime.format(origin.plusMillis(Math.round(x * 3600000d)).toString(),
                        singleDay ? "HH:mm" : "dd.MM HH:mm", zone);
            }
        });
        float margin = Math.max(0.5f, (maxY - minY) * 0.15f);
        weightLineChart.getAxisLeft().setAxisMinimum(Math.max(0, minY - margin));
        weightLineChart.getAxisLeft().setAxisMaximum(maxY + margin);
        weightLineChart.getLegend().setTextSize(12f);
        weightLineChart.setExtraBottomOffset(20f);
        weightLineChart.notifyDataSetChanged(); weightLineChart.fitScreen();
        weightLineChart.setOnChartValueSelectedListener(new OnChartValueSelectedListener() {
            @Override public void onValueSelected(Entry entry, Highlight highlight) {
                ActivityOverviewSource.Point point = (ActivityOverviewSource.Point) entry.getData();
                onDetails.accept(getString(R.string.activity_chart_weight_details,
                        ApiDateTime.format(point.datetime, "dd.MM.yyyy HH:mm", zone), DecimalInput.format(point.weight)));
            }
            @Override public void onNothingSelected() {
                details(R.string.weight_chart_tap_hint);
            }
        });
        weightLineChart.invalidate(); weightLineChart.animateY(500);
    }

}
