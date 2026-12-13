package com.example.myhealth.ui.heart;

import com.example.myhealth.health.*;
import org.junit.Test;
import java.util.List;
import static org.junit.Assert.*;

public class WatchHeartChartDataTest {
    private WatchHeartPoint point(long start, long time) { return new WatchHeartPoint(start,start+60000,60,100,80,2,time,time); }
    private WatchHeartSummary summary(List<WatchHeartPoint> points) { return new WatchHeartSummary(0,86400000,60000,HealthSync.FITBIT,points.size()*2L,points.isEmpty()?null:points.get(points.size()-1).getLastSampleMs(),points); }
    @Test public void realTimeSpacingAndGapsSurviveAggregation() {
        WatchHeartPoint first=point(0,1000), next=point(60000,61000), distant=point(3600000,3601000);
        WatchHeartSummary data=summary(List.of(first,next,distant));
        assertTrue(WatchHeartChartData.valid(data,0,86400000));
        assertEquals(2,WatchHeartChartData.segments(data).size());
        assertEquals(2,WatchHeartChartData.segments(data).get(0).size());
        assertEquals(1,WatchHeartChartData.x(0,next)-WatchHeartChartData.x(0,first),0.001);
        assertEquals(60,WatchHeartChartData.x(0,distant)-WatchHeartChartData.x(0,first),0.001);
    }
    @Test public void invalidSummariesNeverReachChartRendering() {
        assertFalse(WatchHeartChartData.valid(summary(List.of(point(0,60000))),0,86400000));
        assertFalse(WatchHeartChartData.valid(summary(List.of(point(60000,61000),point(0,1000))),0,86400000));
        assertFalse(WatchHeartChartData.valid(summary(List.of(new WatchHeartPoint(0,60000,60,100,Double.NaN,2,0,1000))),0,86400000));
        assertTrue(WatchHeartChartData.valid(summary(List.of()),0,86400000));
    }
}
