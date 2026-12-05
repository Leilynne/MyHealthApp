package com.example.myhealth.ui.activity;

import android.content.Context;
import com.example.myhealth.ui.charts.ChartDateRange;
import com.example.myhealth.models.*;
import com.example.myhealth.network.ApiService;
import com.example.myhealth.ui.diary.*;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import java.util.function.Consumer;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/** One cancellable load combines complete exercise history and food portions for the same dates. */
final class ActivityChartLoader {
    interface Listener { void loaded(ActivityChartData data); void failed(); }
    private final ApiService api;
    private final Context context;
    private final List<Call<?>> calls = new ArrayList<>();
    private int generation;

    ActivityChartLoader(Context context, ApiService api) {
        this.context = context.getApplicationContext(); this.api = api;
    }
    void cancel() {
        generation++;
        for (Call<?> call : calls) call.cancel();
        calls.clear();
    }
    void load(boolean weight, ChartDateRange range, Listener listener) {
        cancel();
        String token = context.getSharedPreferences("MyHealthPrefs", 0).getString("auth_token", null);
        if (token == null) { listener.failed(); return; }
        Load load = new Load(generation, "Bearer " + token, range, listener);
        if (weight) load.weights(1); else { load.sessions(1); load.meals(); }
    }
    private final class Load {
        final int id;
        final String auth;
        final ChartDateRange range;
        final Listener listener;
        final LocalDate end;
        final LocalDate start;
        final List<ExerciseSessionDto> sessions = new ArrayList<>();
        final List<WeightParameterResponse> weights = new ArrayList<>();
        final Map<Integer, FoodItem> foods = new HashMap<>();
        List<FoodIntakeItem> meals;
        boolean sessionsReady, stopped;
        Load(int id, String auth, ChartDateRange range, Listener listener) {
            this.id = id; this.auth = auth; this.range = range; this.listener = listener;
            start = range.from; end = range.to;
        }
        boolean active() { return id == generation && !stopped; }
        void fail() {
            if (!active()) return;
            stopped = true;
            for (Call<?> call : calls) call.cancel();
            listener.failed();
        }
        <T> void fetch(Call<T> call, Consumer<T> success) {
            calls.add(call);
            call.enqueue(new Callback<T>() {
                @Override public void onResponse(Call<T> call, Response<T> response) {
                    if (!active()) return;
                    if (!response.isSuccessful() || response.body() == null) { fail(); return; }
                    try { success.accept(response.body()); } catch (java.time.DateTimeException | IllegalArgumentException error) { fail(); }
                }
                @Override public void onFailure(Call<T> call, Throwable error) {
                    if (!call.isCanceled()) fail();
                }
            });
        }
        void sessions(int page) {
            fetch(api.getExerciseSessionsPage(auth, range.apiPeriod(), page, 100), body -> {
                if (body.member == null) { fail(); return; }
                sessions.addAll(body.member);
                if (sessions.size() < body.totalItems) {
                    if (body.member.isEmpty()) { fail(); return; }
                    sessions(page + 1);
                } else { sessionsReady = true; finishCalories(); }
            });
        }
        void weights(int page) {
            fetch(api.getWeightParametersPage(auth, range.apiPeriod(), page, 100), body -> {
                if (body.member == null) { fail(); return; }
                weights.addAll(body.member);
                if (weights.size() < body.totalItems) {
                    if (body.member.isEmpty()) { fail(); return; }
                    weights(page + 1);
                } else {
                    ActivityChartData data = ActivityChartData.weights(weights, range);
                    stopped = true;
                    listener.loaded(data);
                }
            });
        }
        void meals() {
            fetch(api.getFoodIntakeForDates(auth, start.toString(), end.toString()), body -> {
                if (body.getMember() == null) { fail(); return; }
                meals = body.getMember();
                Set<Integer> ids = new HashSet<>();
                for (FoodIntakeItem meal : meals) ids.add(meal.getFoodId());
                if (ids.isEmpty()) { finishCalories(); return; }
                for (int foodId : ids) {
                    fetch(api.getFoodById(foodId, auth), food -> {
                        foods.put(foodId, food);
                        if (foods.size() == ids.size()) finishCalories();
                    });
                }
            });
        }
        void finishCalories() {
            if (!active() || !sessionsReady || meals == null) return;
            for (FoodIntakeItem meal : meals) if (!foods.containsKey(meal.getFoodId())) return;
            ActivityChartData data = ActivityChartData.calories(start, end, sessions, meals, foods, ZoneId.systemDefault());
            stopped = true;
            listener.loaded(data);
        }
    }
}
