package com.example.myhealth.time;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Locale;

public final class ApiDateTime {
    private ApiDateTime() {}

    public static Instant parse(String value) {
        String normalized = value == null ? "" : value.trim().replace(' ', 'T');
        try {
            return OffsetDateTime.parse(normalized).toInstant();
        } catch (DateTimeParseException e) {
            // The legacy API omitted the offset, but stored and returned UTC.
            return LocalDateTime.parse(normalized).toInstant(ZoneOffset.UTC);
        }
    }

    public static String format(String value, String pattern) {
        return format(value, pattern, ZoneId.systemDefault());
    }

    public static String format(String value, String pattern, ZoneId zone) {
        try {
            return DateTimeFormatter.ofPattern(pattern, Locale.ROOT)
                    .withZone(zone)
                    .format(parse(value));
        } catch (DateTimeParseException e) {
            return "—";
        }
    }
}
