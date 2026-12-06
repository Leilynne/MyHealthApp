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
    // These endpoints support a lower-bound period only. Historical ranges require all pages;
    // recent ranges can use a broader month query, then the exact local-date bounds above.
    public String apiPeriod() {
        return from.isAfter(LocalDate.now().minusMonths(1)) ? "month" : null;
    }
}
