package com.example.myhealth.ui.diary

import androidx.core.content.ContextCompat
import com.example.myhealth.R
import com.example.myhealth.ui.ChartAppearance
import com.github.mikephil.charting.data.PieData
import com.github.mikephil.charting.data.PieDataSet
import com.github.mikephil.charting.data.PieEntry
import com.github.mikephil.charting.formatter.PercentFormatter

internal fun renderDiaryNutrients(chart: com.github.mikephil.charting.charts.PieChart, totals: FoodDiarySource.Nutrients?) {
    val context = chart.context
    chart.clear()
    ChartAppearance.apply(chart)
    chart.setNoDataText(context.getString(R.string.diary_no_nutrients))
    if (totals == null) { chart.invalidate(); return }
    val values = listOf(Triple(totals.proteins, R.string.protein, R.color.protein_color),
        Triple(totals.fats, R.string.fats, R.color.fat_color), Triple(totals.carbs, R.string.carbonites, R.color.carb_color)).filter { it.first > 0 }
    if (values.isEmpty()) { chart.invalidate(); return }
    val dataSet = PieDataSet(values.map { PieEntry(it.first.toFloat(), context.getString(it.second)) }, "").apply {
        colors = values.map { ContextCompat.getColor(context, it.third) }
        valueTextSize = 14f; sliceSpace = 3f
    }
    chart.data = PieData(dataSet).apply { setValueFormatter(PercentFormatter(chart)) }
    chart.setUsePercentValues(true); ChartAppearance.apply(chart); chart.invalidate()
}
