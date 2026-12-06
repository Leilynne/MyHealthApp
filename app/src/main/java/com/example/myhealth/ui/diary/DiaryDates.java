package com.example.myhealth.ui.diary;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** API dates are calendar days. Material date pickers use UTC midnight for their selections. */
public final class DiaryDates {
    public static final String EXTRA_DATE = "meal_date";

    private DiaryDates() {}

    public static long pickerValue(LocalDate date) {
        return date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli();
    }

    public static LocalDate fromPicker(long value) {
        return Instant.ofEpochMilli(value).atZone(ZoneOffset.UTC).toLocalDate();
    }

    public static String display(LocalDate date) {
        return date.format(DateTimeFormatter.ofPattern("dd.MM.yyyy", Locale.getDefault()));
    }

    static LocalDate rangeStart(LocalDate day, int preset) {
        if (preset == 1) return day.minusDays(6);
        if (preset == 2) return day.minusMonths(1).plusDays(1);
        return day;
    }
}
