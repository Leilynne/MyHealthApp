package com.example.myhealth.ui.diary;

import org.junit.Test;

import java.time.LocalDate;
import java.util.TimeZone;

import static org.junit.Assert.*;

public class DiaryDatesTest {
    @Test
    public void pickerDatesDoNotShiftWithThePhonesTimeZone() {
        TimeZone original = TimeZone.getDefault();
        LocalDate day = LocalDate.of(2026, 12, 5);
        try {
            for (String zone : new String[]{"Asia/Yekaterinburg", "America/Los_Angeles", "Pacific/Kiritimati"}) {
                TimeZone.setDefault(TimeZone.getTimeZone(zone));
                assertEquals(1796428800000L, DiaryDates.pickerValue(day));
                assertEquals(day, DiaryDates.fromPicker(DiaryDates.pickerValue(day)));
            }
        } finally {
            TimeZone.setDefault(original);
        }
    }

    @Test
    public void presetsEndAtSelectedDayAndCrossCalendarBoundaries() {
        LocalDate day = LocalDate.of(2024, 3, 1);
        assertEquals(day, DiaryDates.rangeStart(day, 0));
        assertEquals(LocalDate.of(2024, 2, 24), DiaryDates.rangeStart(day, 1));
        assertEquals(LocalDate.of(2024, 2, 2), DiaryDates.rangeStart(day, 2));
        assertEquals(LocalDate.of(2025, 12, 26), DiaryDates.rangeStart(LocalDate.of(2026, 1, 1), 1));
        assertEquals(LocalDate.of(2024, 3, 1), DiaryDates.rangeStart(LocalDate.of(2024, 3, 31), 2));
    }
}
