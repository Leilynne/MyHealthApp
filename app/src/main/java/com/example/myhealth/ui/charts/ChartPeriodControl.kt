package com.example.myhealth.ui.charts

import android.os.Bundle
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Spinner
import androidx.core.util.Pair
import androidx.fragment.app.Fragment
import com.example.myhealth.R
import com.example.myhealth.time.CalendarSelection
import com.example.myhealth.time.DayChangeObserver
import com.example.myhealth.ui.diary.DiaryDates
import com.google.android.material.button.MaterialButton
import com.google.android.material.datepicker.MaterialDatePicker
import java.time.LocalDate
import java.time.ZoneId

class ChartPeriodControl(
    private val owner: Fragment, private val spinner: Spinner,
    private val button: MaterialButton, state: Bundle?, private val changed: Runnable
) {
    private var observing = false
    private val selection: CalendarSelection
    init {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val preset = state?.getInt("preset", 0) ?: 0
        val range = if (state == null) ChartDateRange.preset(today, preset, zone)
            else ChartDateRange(LocalDate.parse(state.getString("from")), LocalDate.parse(state.getString("to")), zone)
        selection = CalendarSelection(range, preset, state?.getBoolean("followToday", false) ?: true)
        selection.refresh(today, zone)
        val adapter = ArrayAdapter(owner.requireContext(), android.R.layout.simple_spinner_item,
            arrayOf(owner.getString(R.string.diary_day), owner.getString(R.string.diary_week),
                owner.getString(R.string.diary_month), owner.getString(R.string.diary_custom_period)))
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        spinner.adapter = adapter
        spinner.setSelection(selection.preset)
        updateLabel()
        spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (position == selection.preset) return
                if (position == 3) { showPicker(); return }
                selection.preset = position
                selection.followsToday = selection.range.to == LocalDate.now(selection.range.zone)
                selection.range = ChartDateRange.preset(selection.range.to, position, selection.range.zone)
                updateLabel(); changed.run()
            }
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
        button.setOnClickListener { showPicker() }
    }
    fun range(): ChartDateRange = selection.range
    fun save() = Bundle().apply {
        putInt("preset", selection.preset)
        putString("from", range().from.toString()); putString("to", range().to.toString())
        putString("zone", range().zone.id); putBoolean("followToday", selection.followsToday)
    }
    private fun updateLabel() {
        button.text = owner.getString(R.string.diary_period_dates, DiaryDates.display(range().from), DiaryDates.display(range().to))
    }
    private fun showPicker() {
        if (owner.childFragmentManager.findFragmentByTag(PICKER) != null) return
        val picker = MaterialDatePicker.Builder.dateRangePicker().setTitleText(R.string.chart_choose_period)
            .setSelection(Pair(DiaryDates.pickerValue(range().from), DiaryDates.pickerValue(range().to))).build()
        attach(picker); picker.show(owner.childFragmentManager, PICKER)
    }
    @Suppress("UNCHECKED_CAST") fun reconnectPicker() {
        if (!observing) {
            observing = true
            DayChangeObserver.bind(owner) {
                val currentZone = ZoneId.systemDefault()
                if (selection.refresh(LocalDate.now(currentZone), currentZone)) {
                    updateLabel()
                    changed.run()
                }
            }
        }
        (owner.childFragmentManager.findFragmentByTag(PICKER) as? MaterialDatePicker<Pair<Long, Long>>)?.let(::attach)
    }
    private fun attach(picker: MaterialDatePicker<Pair<Long, Long>>) {
        picker.clearOnPositiveButtonClickListeners(); picker.clearOnDismissListeners()
        picker.addOnPositiveButtonClickListener { value ->
            val from = value.first; val to = value.second
            if (from != null && to != null && owner.view != null) {
                selection.range = ChartDateRange(DiaryDates.fromPicker(from), DiaryDates.fromPicker(to))
                selection.preset = 3; selection.followsToday = false
                spinner.setSelection(3); updateLabel(); changed.run()
            }
        }
        picker.addOnDismissListener { if (owner.view != null) spinner.setSelection(selection.preset) }
    }
    companion object { private const val PICKER = "chart-date-range" }
}
