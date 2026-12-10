package com.example.myhealth.ui.charts;

import org.junit.Test;
import java.time.LocalDate;
import java.time.ZoneId;
import static org.junit.Assert.*;

public class ChartDateRangeTest {
    @Test public void inclusiveLocalDaysHandleBothUtcBoundaries() {
        LocalDate day=LocalDate.of(2026,12,6);
        ChartDateRange range=new ChartDateRange(day,day);
        ZoneId zone=ZoneId.of("Asia/Yekaterinburg");
        assertTrue(range.contains("2026-12-05T19:00:00Z",zone));
        assertTrue(range.contains("2026-12-06T18:59:59Z",zone));
        assertFalse(range.contains("2026-12-05T18:59:59Z",zone));
        assertFalse(range.contains("2026-12-06T19:00:00Z",zone));
        assertTrue(range.singleDay());
    }
    @Test public void presetsMatchNutritionAndHistoricalQueriesHaveExactBounds() {
        LocalDate day=LocalDate.of(2026,12,6);
        assertEquals(day,ChartDateRange.preset(day,0).from);
        assertEquals(LocalDate.of(2026,11,30),ChartDateRange.preset(day,1).from);
        assertEquals(LocalDate.of(2026,11,7),ChartDateRange.preset(day,2).from);
        LocalDate old=LocalDate.now().minusYears(1);
        ChartDateRange historical=new ChartDateRange(old,old.plusDays(3));
        assertEquals(old.atStartOfDay(ZoneId.systemDefault()).toInstant().toString(),historical.datetimeFrom());
        assertEquals(old.plusDays(4).atStartOfDay(ZoneId.systemDefault()).toInstant().toString(),historical.datetimeTo());
    }
    @Test(expected=IllegalArgumentException.class) public void reversedRangesAreRejected() {
        new ChartDateRange(LocalDate.of(2026,12,6),LocalDate.of(2026,12,5));
    }
    @Test public void dateBoundariesFollowDstWithoutAssuming24HourDays() {
        ChartDateRange range=new ChartDateRange(LocalDate.of(2026,3,29),LocalDate.of(2026,3,29));
        ZoneId zone=ZoneId.of("Europe/Berlin");
        assertTrue(range.contains("2026-03-28T23:00:00Z",zone));
        assertTrue(range.contains("2026-03-29T21:59:59Z",zone));
        assertFalse(range.contains("2026-03-29T22:00:00Z",zone));
    }
}
