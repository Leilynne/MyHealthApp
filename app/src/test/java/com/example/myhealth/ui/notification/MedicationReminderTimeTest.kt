package com.example.myhealth.ui.notification

import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class MedicationReminderTimeTest {
    private fun next(now: String, zone: String, hour: Int = 8, minute: Int = 15) =
        MedicationReminderTime.next(Instant.parse(now), ZoneId.of(zone), hour, minute).toString()
    @Test fun usesConfiguredLocalMinuteAndStrictlyFutureOccurrence() {
        assertEquals("2026-12-20T03:15:00Z", next("2026-12-20T03:14:59Z", "Asia/Yekaterinburg"))
        assertEquals("2026-12-21T03:15:00Z", next("2026-12-20T03:15:00Z", "Asia/Yekaterinburg"))
        assertEquals("2026-12-21T03:15:00Z", next("2026-12-20T03:15:01Z", "Asia/Yekaterinburg"))
    }
    @Test fun rollsOverMonthYearAndLeapDay() {
        assertEquals("2027-01-01T00:00:00Z", next("2026-12-31T23:59:59Z", "UTC", 0, 0))
        assertEquals("2028-02-29T08:15:00Z", next("2028-02-28T12:00:00Z", "UTC"))
        assertEquals("2028-03-01T08:15:00Z", next("2028-02-29T12:00:00Z", "UTC"))
    }
    @Test fun springGapMovesForwardThenReturnsToConfiguredTimeNextDay() {
        assertEquals("2026-03-29T01:30:00Z", next("2026-03-28T23:00:00Z", "Europe/Berlin", 2, 30))
        assertEquals("2026-03-29T01:30:00Z", next("2026-03-29T01:10:00Z", "Europe/Berlin", 2, 30))
        assertEquals("2026-03-30T00:30:00Z", next("2026-03-29T02:00:00Z", "Europe/Berlin", 2, 30))
    }
    @Test fun fallOverlapUsesFirstOccurrenceOnlyOncePerLocalDate() {
        assertEquals("2026-10-25T00:30:00Z", next("2026-10-24T23:00:00Z", "Europe/Berlin", 2, 30))
        assertEquals("2026-10-26T01:30:00Z", next("2026-10-25T00:30:00Z", "Europe/Berlin", 2, 30))
        assertEquals("2026-10-26T01:30:00Z", next("2026-10-25T01:10:00Z", "Europe/Berlin", 2, 30))
    }
    @Test fun localDaysCanHaveTwentyThreeOrTwentyFiveHours() {
        val before = Instant.parse("2026-03-28T07:15:00Z")
        assertEquals(23 * 3600L, MedicationReminderTime.next(before, ZoneId.of("Europe/Berlin"), 8, 15).epochSecond - before.epochSecond)
        val fall = Instant.parse("2026-10-24T06:15:00Z")
        assertEquals(25 * 3600L, MedicationReminderTime.next(fall, ZoneId.of("Europe/Berlin"), 8, 15).epochSecond - fall.epochSecond)
    }
    @Test fun timezoneChangeRecomputesSameLocalTime() {
        val now = "2026-12-20T00:00:00Z"
        assertEquals("2026-12-20T03:15:00Z", next(now, "Asia/Yekaterinburg"))
        assertEquals("2026-12-20T07:15:00Z", next(now, "Europe/Berlin"))
        assertEquals("2026-12-20T13:15:00Z", next(now, "America/New_York"))
    }
    @Test fun rejectsIncompleteOrInvalidTimesInsteadOfNormalizing() {
        for ((hour, minute) in listOf(-1 to 15, 24 to 0, 8 to -1, 8 to 60, Int.MAX_VALUE to 0)) {
            assertFalse(MedicationReminderTime.valid(hour, minute))
            assertTrue(runCatching { next("2026-12-20T00:00:00Z", "UTC", hour, minute) }.exceptionOrNull() is IllegalArgumentException)
        }
        assertTrue(MedicationReminderTime.valid(0, 0)); assertTrue(MedicationReminderTime.valid(23, 59))
    }
}
