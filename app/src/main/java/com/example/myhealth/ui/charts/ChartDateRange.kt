package com.example.myhealth.ui.charts

import com.example.myhealth.time.ApiDateTime
import java.time.LocalDate
import java.time.ZoneId

/** Inclusive calendar dates and the immutable viewing zone of this operation. */
class ChartDateRange @JvmOverloads constructor(
    @JvmField val from: LocalDate,
    @JvmField val to: LocalDate,
    @JvmField val zone: ZoneId = ZoneId.systemDefault()
) {
    init { require(!to.isBefore(from)) { "Reversed date range" } }
    fun singleDay() = from == to
    fun contains(datetime: String) = contains(datetime, zone)
    fun contains(datetime: String, zone: ZoneId): Boolean {
        val date = ApiDateTime.parse(datetime).atZone(zone).toLocalDate()
        return !date.isBefore(from) && !date.isAfter(to)
    }
    fun datetimeFrom(): String = from.atStartOfDay(zone).toInstant().toString()
    fun datetimeTo(): String = to.plusDays(1).atStartOfDay(zone).toInstant().toString()

    companion object {
        @JvmStatic @JvmOverloads
        fun preset(day: LocalDate, preset: Int, zone: ZoneId = ZoneId.systemDefault()): ChartDateRange {
            val from = when (preset) {
                1 -> day.minusDays(6)
                2 -> day.withDayOfMonth(1)
                else -> day
            }
            return ChartDateRange(from, day, zone)
        }
    }
}
