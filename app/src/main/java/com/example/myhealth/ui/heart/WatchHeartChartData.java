package com.example.myhealth.ui.heart;

import com.example.myhealth.health.HealthSync;
import com.example.myhealth.health.WatchHeartPoint;
import com.example.myhealth.health.WatchHeartSummary;
import java.util.ArrayList;
import java.util.List;

/** Time-based points, bounded on the server; absent buckets stay as line breaks. */
final class WatchHeartChartData {
    /** Leave roughly 8dp per aggregate; broader periods show an overview, not raw noise. */
    static int maxPoints(long from, long to, int plotWidthDp) {
        long days = (long) Math.ceil((to - from) / 86400000.0);
        int periodLimit = days <= 2 ? 96 : days <= 14 ? 56 : days <= 62 ? 62 : 92;
        return Math.min(periodLimit, Math.max(24, Math.min(96, plotWidthDp / 8)));
    }
    static boolean valid(WatchHeartSummary data, long from, long to) {
        if (data.getFromMs() != from || data.getToMs() != to || data.getBucketMs() <= 0 ||
                !HealthSync.FITBIT.equals(data.getSourcePackage()) || data.getPoints() == null || data.getPoints().size() > 512) return false;
        long previous = from - 1;
        long count = 0;
        for (WatchHeartPoint p : data.getPoints()) {
            if (p == null || p.getStartMs() < from || p.getEndMs() > to || p.getEndMs() <= p.getStartMs() ||
                    p.getStartMs() <= previous || p.getCount() <= 0 || p.getMinimum() < 1 || p.getMaximum() > 300 ||
                    p.getMinimum() > p.getMaximum() || !Double.isFinite(p.getAverage()) ||
                    p.getAverage() < p.getMinimum() || p.getAverage() > p.getMaximum() ||
                    p.getFirstSampleMs() < p.getStartMs() || p.getLastSampleMs() >= p.getEndMs() ||
                    p.getFirstSampleMs() > p.getLastSampleMs()) return false;
            previous = p.getStartMs(); count += p.getCount();
        }
        return count == data.getTotalSamples();
    }
    static float x(long from, WatchHeartPoint point) {
        return ((point.getFirstSampleMs() - from) + (point.getLastSampleMs() - point.getFirstSampleMs()) / 2f) / 60000f;
    }
    static List<List<WatchHeartPoint>> segments(WatchHeartSummary summary) {
        List<List<WatchHeartPoint>> segments = new ArrayList<>();
        WatchHeartPoint previous = null;
        List<WatchHeartPoint> current = null;
        for (WatchHeartPoint point : summary.getPoints()) {
            if (previous == null || point.getStartMs() > previous.getEndMs() ||
                    point.getFirstSampleMs() - previous.getLastSampleMs() > Math.max(300000, 2 * summary.getBucketMs())) {
                current = new ArrayList<>(); segments.add(current);
            }
            current.add(point); previous = point;
        }
        return segments;
    }
}
