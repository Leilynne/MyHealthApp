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
        if (weight) load.weights(1); else { load.energy(); load.meals(1); }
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
        List<FoodIntakeItem> meals = new ArrayList<>();
        boolean mealsReady;
        final ArrayDeque<Integer> foodQueue=new ArrayDeque<>();
        int foodsInFlight;
        boolean sessionsReady, stopped, legacySessions;
        com.example.myhealth.health.ActivitySummary energySummary;
        final String session = context.getSharedPreferences("MyHealthPrefs", 0).getString("health_session_id", null);
        Load(int id, String auth, ChartDateRange range, Listener listener) {
            this.id = id; this.auth = auth; this.range = range; this.listener = listener;
            start = range.from; end = range.to;
        }
        boolean active() { return id == generation && !stopped && java.util.Objects.equals(session,
                context.getSharedPreferences("MyHealthPrefs", 0).getString("health_session_id", null)); }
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
                    calls.remove(call);
                    if (!active()) return;
                    if (response.code() == 404 && call.request().url().encodedPath().equals("/api/activity-summary") && !legacySessions) {
                        legacySessions = true; sessions(1); return;
                    }
                    if (!response.isSuccessful() || response.body() == null) { fail(); return; }
                    try { success.accept(response.body()); } catch (java.time.DateTimeException | IllegalArgumentException error) { fail(); }
                }
                @Override public void onFailure(Call<T> call, Throwable error) {
                    calls.remove(call);
                    if (!call.isCanceled()) fail();
                }
            });
        }
        void energy() {
            fetch(api.getActivitySummary(start.toString(), end.toString(), ZoneId.systemDefault().getId(),
                    session == null ? null : new com.example.myhealth.network.SessionScope(session)), body -> {
                energySummary = body; sessionsReady = true; finishCalories();
            });
        }
        void sessions(int page) {
            fetch(api.getExerciseSessionsPage(auth, range.datetimeFrom(), range.datetimeTo(), page, 100), body -> {
                if (body.member == null) { fail(); return; }
                sessions.addAll(body.member);
                if (sessions.size() < body.totalItems) {
                    if (body.member.isEmpty() || page >= 100) { fail(); return; }
                    sessions(page + 1);
                } else { sessionsReady = true; finishCalories(); }
            });
        }
        void weights(int page) {
            fetch(api.getWeightParametersPage(auth, range.datetimeFrom(), range.datetimeTo(), page, 100), body -> {
                if (body.member == null) { fail(); return; }
                weights.addAll(body.member);
                if (weights.size() < body.totalItems) {
                    if (body.member.isEmpty() || page >= 100) { fail(); return; }
                    weights(page + 1);
                } else {
                    ActivityChartData data = ActivityChartData.weights(weights, range);
                    stopped = true;
                    listener.loaded(data);
                }
            });
        }
        void meals(int page) {
            fetch(api.getFoodIntakeForDatesPage(auth, start.toString(), end.toString(), page, 100), body -> {
                if (body.getMember() == null) { fail(); return; }
                meals.addAll(body.getMember());
                if(meals.size()<body.totalItems){
                    if(body.getMember().isEmpty()||page>=100){fail();return;}
                    meals(page+1);return;
                }
                mealsReady=true;
                Set<Integer> ids = new HashSet<>();
                for (FoodIntakeItem meal : meals) ids.add(meal.getFoodId());
                if (ids.isEmpty()) { finishCalories(); return; }
                foodQueue.addAll(ids);
                pumpFoods();
            });
        }
        void pumpFoods() {
            if(!active())return;
            while(foodsInFlight<4&&!foodQueue.isEmpty()){
                int foodId=foodQueue.removeFirst();foodsInFlight++;
                fetch(api.getFoodById(foodId,auth),food->{
                    foodsInFlight--;foods.put(foodId,food);pumpFoods();
                });
            }
            if(foodQueue.isEmpty()&&foodsInFlight==0)finishCalories();
        }
        void finishCalories() {
            if (!active() || !sessionsReady || !mealsReady) return;
            for (FoodIntakeItem meal : meals) if (!foods.containsKey(meal.getFoodId())) return;
            ActivityChartData data = legacySessions
                    ? ActivityChartData.calories(start, end, sessions, meals, foods, ZoneId.systemDefault())
                    : ActivityChartData.caloriesWithSummary(start, end, energySummary, meals, foods, ZoneId.systemDefault());
            stopped = true;
            listener.loaded(data);
        }
    }
}
