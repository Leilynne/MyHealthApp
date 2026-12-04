package com.example.myhealth.time;

import org.junit.Test;

import java.time.Instant;
import java.time.ZoneId;
import java.util.TimeZone;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

public class ApiDateTimeTest {
    private static final ZoneId YEKATERINBURG = ZoneId.of("Asia/Yekaterinburg");

    @Test
    public void legacyAndRfc3339ValuesRepresentTheSameInstant() {
        Instant expected = Instant.parse("2026-12-04T22:58:33Z");
        for (String value : new String[]{
                "2026-12-04 22:58:33", "2026-12-04T22:58:33+00:00",
                "2026-12-04T22:58:33Z", "2026-12-05T03:58:33+05:00"
        }) {
            assertEquals(value, expected, ApiDateTime.parse(value));
            assertEquals(value, "03:58", ApiDateTime.format(value, "HH:mm", YEKATERINBURG));
            assertEquals(value, "05.12.2026", ApiDateTime.format(value, "dd.MM.yyyy", YEKATERINBURG));
            assertEquals(value, "05.12", ApiDateTime.format(value, "dd.MM", YEKATERINBURG));
        }
    }

    @Test
    public void preservesFractionalSecondsAndNonWholeHourOffsets() {
        assertEquals(Instant.parse("2026-12-04T22:58:33.123456Z"),
                ApiDateTime.parse("2026-12-05T04:28:33.123456+05:30"));
        assertEquals(Instant.parse("2026-12-04T22:58:33.123Z"),
                ApiDateTime.parse("2026-12-04 22:58:33.123"));
    }

    @Test
    public void convertsAcrossPreviousDayAndDaylightSavingBoundaries() {
        ZoneId newYork = ZoneId.of("America/New_York");
        assertEquals("04.12.2026 17:58", ApiDateTime.format(
                "2026-12-05T03:58:33+05:00", "dd.MM.yyyy HH:mm", newYork));
        assertEquals("01:30", ApiDateTime.format("2026-03-08T06:30:00Z", "HH:mm", newYork));
        assertEquals("03:30", ApiDateTime.format("2026-03-08T07:30:00Z", "HH:mm", newYork));
    }

    @Test
    public void usesTheCurrentDeviceTimezoneForBothFormats() {
        TimeZone original = TimeZone.getDefault();
        try {
            for (String value : new String[]{"2026-12-04 22:58:33", "2026-12-04T22:58:33+00:00"}) {
                TimeZone.setDefault(TimeZone.getTimeZone("Asia/Yekaterinburg"));
                assertEquals("05.12.2026 03:58", ApiDateTime.format(value, "dd.MM.yyyy HH:mm"));
                TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
                assertEquals("04.12.2026 22:58", ApiDateTime.format(value, "dd.MM.yyyy HH:mm"));
            }
        } finally {
            TimeZone.setDefault(original);
        }
    }

    @Test
    public void malformedTimestampsShowAPlaceholder() {
        for (String value : new String[]{null, "", "invalid", "2026-02-30 22:58:33", "2026-12-04"}) {
            assertEquals("—", ApiDateTime.format(value, "HH:mm", YEKATERINBURG));
            assertThrows(java.time.format.DateTimeParseException.class, () -> ApiDateTime.parse(value));
        }
    }
}
