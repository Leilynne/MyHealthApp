package com.example.myhealth.time

import com.example.myhealth.ui.charts.ChartDateRange
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.TimeZone
import org.junit.Assert.*
import org.junit.Test

class CalendarSelectionTest {
    @Test fun midnightMovesTodayButPreservesHistoryAndCustomRanges() {
        val zone = ZoneId.of("Asia/Yekaterinburg")
        val day = LocalDate.of(2026, 12, 15)
        val live = CalendarSelection(ChartDateRange.preset(day, 1, zone), 1, true)
        assertTrue(live.refresh(day.plusDays(1), zone))
        assertEquals(day.plusDays(1), live.range.to)
        assertEquals(day.minusDays(5), live.range.from)
        assertFalse(live.refresh(day.plusDays(1), zone))
        val historical = CalendarSelection(ChartDateRange.preset(day, 0, zone), 0, false)
        assertFalse(historical.refresh(day.plusDays(1), zone))
        val custom = CalendarSelection(ChartDateRange(day.minusDays(3), day, zone), 3, false)
        assertFalse(custom.refresh(day.plusDays(1), zone))
    }
    @Test fun capturedZoneSurvivesADeviceTimezoneChange() {
        val original = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Yekaterinburg"))
            val range = ChartDateRange(LocalDate.of(2026, 12, 15), LocalDate.of(2026, 12, 15))
            TimeZone.setDefault(TimeZone.getTimeZone("America/Los_Angeles"))
            assertEquals("2026-12-14T19:00:00Z", range.datetimeFrom())
            assertTrue(range.contains("2026-12-14T19:00:00Z"))
            assertFalse(range.contains("2026-12-15T19:00:00Z"))
            val selection = CalendarSelection(range, 0, false)
            assertTrue(selection.refresh(LocalDate.of(2026, 12, 16), ZoneId.systemDefault()))
            assertEquals(range.from, selection.range.from)
            assertEquals("2026-12-15T08:00:00Z", selection.range.datetimeFrom())
        } finally { TimeZone.setDefault(original) }
    }
    @Test fun calendarPresetsAndDstUseCalendarArithmetic() {
        val berlin = ZoneId.of("Europe/Berlin")
        for ((date, hours) in listOf("2026-03-29" to 23L, "2026-10-25" to 25L)) {
            val day = LocalDate.parse(date)
            val range = ChartDateRange(day, day, berlin)
            assertEquals(hours, Duration.between(Instant.parse(range.datetimeFrom()), Instant.parse(range.datetimeTo())).toHours())
        }
        for (date in listOf("2024-02-29", "2026-02-28", "2026-03-31", "2026-04-30")) {
            val day = LocalDate.parse(date)
            assertEquals(day.withDayOfMonth(1), ChartDateRange.preset(day, 2).from)
            assertEquals(day.minusDays(6), ChartDateRange.preset(day, 1).from)
        }
    }
}
