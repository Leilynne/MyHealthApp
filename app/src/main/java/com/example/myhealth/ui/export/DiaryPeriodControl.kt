package com.example.myhealth.ui.export

import android.os.Bundle
import androidx.core.util.Pair
import androidx.fragment.app.Fragment
import com.example.myhealth.R
import com.example.myhealth.time.CalendarSelection
import com.example.myhealth.time.DayChangeObserver
import com.example.myhealth.ui.charts.ChartDateRange
import com.example.myhealth.ui.diary.DiaryDates
import com.google.android.material.button.MaterialButton
import com.google.android.material.datepicker.MaterialDatePicker
import java.time.LocalDate
import java.time.ZoneId

class DiaryPeriodControl(private val owner: Fragment, private val button: MaterialButton,
                         state: Bundle?, private val changed: Runnable) {
    private var observing = false
    private val selection: CalendarSelection
    init {
        val saved = state?.getBundle(RANGE) ?: owner.arguments?.getBundle(RANGE)
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val range = if (saved == null) ChartDateRange.preset(today, 0, zone)
                    else ChartDateRange(LocalDate.parse(saved.getString("from")), LocalDate.parse(saved.getString("to")), zone)
        selection = CalendarSelection(range, saved?.getInt("preset", 3) ?: 0, saved?.getBoolean("followToday", false) ?: true)
        selection.refresh(today, zone)
        updateLabel(); button.setOnClickListener { showPicker() }
    }
    fun setEnabled(enabled: Boolean) { button.isEnabled = enabled }
    fun save() = Bundle().apply {
        putString("from", selection.range.from.toString()); putString("to", selection.range.to.toString())
        putString("zone", selection.range.zone.id)
        putInt("preset", selection.preset); putBoolean("followToday", selection.followsToday)
    }
    fun snapshot() = save().apply {
        putString("datetimeFrom", selection.range.datetimeFrom()); putString("datetimeTo", selection.range.datetimeTo())
    }
    fun filters(): Map<String, String> = mapOf("datetimeFrom" to selection.range.datetimeFrom(), "datetimeTo" to selection.range.datetimeTo())
    private fun updateLabel() {
        button.text = owner.getString(R.string.diary_period_dates, DiaryDates.display(selection.range.from), DiaryDates.display(selection.range.to))
    }
    private fun showPicker() {
        if (owner.childFragmentManager.findFragmentByTag(PICKER) != null) return
        val picker = MaterialDatePicker.Builder.dateRangePicker().setTitleText(R.string.diary_choose_period)
            .setSelection(Pair(DiaryDates.pickerValue(selection.range.from), DiaryDates.pickerValue(selection.range.to))).build()
        attach(picker); picker.show(owner.childFragmentManager, PICKER)
    }
    @Suppress("UNCHECKED_CAST") fun reconnect() {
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
        picker.clearOnPositiveButtonClickListeners()
        picker.addOnPositiveButtonClickListener { value ->
            val from = value.first; val to = value.second
            if (from != null && to != null && owner.view != null) {
                selection.range = ChartDateRange(DiaryDates.fromPicker(from), DiaryDates.fromPicker(to))
                selection.preset = 3; selection.followsToday = false
                updateLabel(); changed.run()
            }
        }
    }
    companion object { const val RANGE = "diary_range"; private const val PICKER = "diary-export-period" }
}
