package com.example.myhealth.ui.charts;

import com.example.myhealth.time.ApiDateTime;
import java.time.LocalDate;
import java.time.ZoneId;

/** Inclusive calendar dates in the user's timezone, shared by all measurement charts. */
public final class ChartDateRange {
    public final LocalDate from, to;
    public ChartDateRange(LocalDate from, LocalDate to) {
        if (to.isBefore(from)) throw new IllegalArgumentException("Reversed date range");
        this.from = from; this.to = to;
    }
    public static ChartDateRange preset(LocalDate day, int preset) {
        LocalDate from = preset == 1 ? day.minusDays(6) : preset == 2 ? day.minusMonths(1).plusDays(1) : day;
        return new ChartDateRange(from, day);
    }
    public boolean singleDay() { return from.equals(to); }
    public boolean contains(String datetime, ZoneId zone) {
        LocalDate date = ApiDateTime.parse(datetime).atZone(zone).toLocalDate();
        return !date.isBefore(from) && !date.isAfter(to);
    }
    public String datetimeFrom() { return from.atStartOfDay(ZoneId.systemDefault()).toInstant().toString(); }
    public String datetimeTo() { return to.plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toString(); }
}
