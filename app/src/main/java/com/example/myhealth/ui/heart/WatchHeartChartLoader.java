package com.example.myhealth.ui.heart;

import android.content.Context;
import com.example.myhealth.health.HealthSync;
import com.example.myhealth.health.WatchHeartSummary;
import com.example.myhealth.network.ApiService;
import com.example.myhealth.network.SessionScope;
import com.example.myhealth.ui.charts.ChartDateRange;
import java.time.Instant;
import java.util.function.Consumer;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

final class WatchHeartChartLoader {
    private final Context context;
    private final ApiService api;
    private Call<WatchHeartSummary> request;
    private int generation;
    WatchHeartChartLoader(Context context, ApiService api) { this.context = context.getApplicationContext(); this.api = api; }
    void cancel() { generation++; if (request != null) request.cancel(); request = null; }
    void load(ChartDateRange range, int plotWidthDp, Consumer<WatchHeartSummary> success, Consumer<Integer> failed) {
        cancel();
        int id = generation;
        long from = Instant.parse(range.datetimeFrom()).toEpochMilli(), to = Instant.parse(range.datetimeTo()).toEpochMilli();
        if (to - from > 366L * 86400000) { failed.accept(400); return; }
        String session = context.getSharedPreferences("MyHealthPrefs", 0).getString("health_session_id", null);
        if (session == null) { failed.accept(401); return; }
        request = api.getWatchHeartSummary(from, to, WatchHeartChartData.maxPoints(from, to, plotWidthDp), HealthSync.FITBIT, new SessionScope(session));
        request.enqueue(new Callback<WatchHeartSummary>() {
            @Override public void onResponse(Call<WatchHeartSummary> call, Response<WatchHeartSummary> response) {
                if (id != generation) return;
                if (!session.equals(context.getSharedPreferences("MyHealthPrefs", 0).getString("health_session_id", null))) {
                    failed.accept(401); return;
                }
                WatchHeartSummary body = response.body();
                if (!response.isSuccessful() || body == null) { failed.accept(response.code()); return; }
                if (!WatchHeartChartData.valid(body, from, to)) { failed.accept(502); return; }
                success.accept(body);
            }
            @Override public void onFailure(Call<WatchHeartSummary> call, Throwable error) {
                if (id == generation && !call.isCanceled()) failed.accept(0);
            }
        });
    }
}
