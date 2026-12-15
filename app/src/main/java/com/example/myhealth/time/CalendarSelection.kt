package com.example.myhealth.time

import com.example.myhealth.ui.charts.ChartDateRange
import java.time.LocalDate
import java.time.ZoneId

class CalendarSelection(
    @JvmField var range: ChartDateRange,
    @JvmField var preset: Int,
    @JvmField var followsToday: Boolean
) {
    fun refresh(today: LocalDate, zone: ZoneId): Boolean {
        val end = if (followsToday) today else range.to
        val next = if (preset == 3) ChartDateRange(range.from, range.to, zone)
                   else ChartDateRange.preset(end, preset, zone)
        if (range.from == next.from && range.to == next.to && range.zone == zone) return false
        range = next
        return true
    }
}
