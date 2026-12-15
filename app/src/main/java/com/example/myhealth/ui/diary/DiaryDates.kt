package com.example.myhealth.ui.diary

import com.example.myhealth.ui.charts.ChartDateRange
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Date picker UTC is an encoding of a date, never an event timezone. */
object DiaryDates {
    const val EXTRA_DATE = "meal_date"
    @JvmStatic fun pickerValue(date: LocalDate): Long = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    @JvmStatic fun fromPicker(value: Long): LocalDate = Instant.ofEpochMilli(value).atZone(ZoneOffset.UTC).toLocalDate()
    @JvmStatic fun display(date: LocalDate): String = date.format(DateTimeFormatter.ofPattern("dd.MM.yyyy", Locale.getDefault()))
    @JvmStatic fun rangeStart(day: LocalDate, preset: Int): LocalDate = ChartDateRange.preset(day, preset).from
}
