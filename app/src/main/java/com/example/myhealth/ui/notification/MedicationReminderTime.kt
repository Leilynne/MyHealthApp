package com.example.myhealth.ui.notification

import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/** One occurrence per local date. Gaps move forward; overlaps use the first occurrence. */
object MedicationReminderTime {
    @JvmStatic fun valid(hour: Int, minute: Int) = hour in 0..23 && minute in 0..59

    @JvmStatic fun next(now: Instant, zone: ZoneId, hour: Int, minute: Int): Instant {
        require(valid(hour, minute))
        val time = LocalTime.of(hour, minute)
        val date = now.atZone(zone).toLocalDate()
        val today = date.atTime(time).atZone(zone).toInstant()
        // Rebuild the next date from the configured time, not from a DST-adjusted occurrence.
        return if (today.isAfter(now)) today else date.plusDays(1).atTime(time).atZone(zone).toInstant()
    }
}
