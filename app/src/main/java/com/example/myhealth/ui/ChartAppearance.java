package com.example.myhealth.ui;

import androidx.core.content.ContextCompat;

import com.example.myhealth.R;
import com.github.mikephil.charting.charts.BarLineChartBase;
import com.github.mikephil.charting.charts.Chart;
import com.github.mikephil.charting.charts.PieChart;

/** Shared chart colors follow the same day/night palette as the surrounding cards. */
public final class ChartAppearance {
    private ChartAppearance() {}

    private static void common(Chart<?> chart) {
        int text = ContextCompat.getColor(chart.getContext(), R.color.app_text_secondary);
        chart.setNoDataText(chart.getContext().getString(R.string.ui_chart_empty));
        chart.setNoDataTextColor(text);
        chart.getDescription().setEnabled(false);
        chart.getLegend().setTextColor(text);
        chart.getLegend().setWordWrapEnabled(true);
        chart.setExtraOffsets(8, 12, 8, 12);
    }

    public static void apply(BarLineChartBase<?> chart) {
        common(chart);
        int text = ContextCompat.getColor(chart.getContext(), R.color.app_text_secondary);
        int grid = ContextCompat.getColor(chart.getContext(), R.color.app_outline);
        chart.getXAxis().setTextColor(text);
        chart.getXAxis().setDrawGridLines(false);
        chart.getAxisLeft().setTextColor(text);
        chart.getAxisLeft().setGridColor(grid);
        chart.getAxisRight().setEnabled(false);
        if (chart.getData() != null) chart.getData().setValueTextColor(text);
    }

    public static void apply(PieChart chart) {
        common(chart);
        chart.setHoleColor(ContextCompat.getColor(chart.getContext(), R.color.app_surface));
        chart.setEntryLabelColor(ContextCompat.getColor(chart.getContext(), R.color.app_text));
        chart.setDrawEntryLabels(false); // Labels stay in the wrapping legend on small screens.
        if (chart.getData() != null) {
            chart.getData().setValueTextColor(ContextCompat.getColor(chart.getContext(), R.color.white));
        }
    }
}
