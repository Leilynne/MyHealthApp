package com.example.myhealth.ui.activity;

import android.content.Context;

import com.example.myhealth.models.CalorySession;
import com.example.myhealth.models.ExerciseDetailResponse;
import com.example.myhealth.models.ExerciseListResponse;
import com.example.myhealth.models.ExerciseSession;
import com.example.myhealth.network.ApiService;

import java.util.List;

import retrofit2.Call;

public class ExerciseRepository {

    private final Context context;
    private final ApiService apiService;

    public ExerciseRepository(Context context, ApiService apiService) {
        this.context = context.getApplicationContext();
        this.apiService = apiService;
    }

    private String getToken() {
        return context.getSharedPreferences("MyHealthPrefs", 0)
                .getString("auth_token", null);
    }

    public Call<ExerciseListResponse> getExercises() {
        String token = getToken();
        if (token == null) return null;
        return apiService.getExercises("Bearer " + token);
    }

    public Call<ExerciseDetailResponse> getExerciseById(int id) {
        String token = getToken();
        if (token == null) return null;
        return apiService.getExerciseById("Bearer " + token, id);
    }

    public Call<ExerciseSessionResponse> getExerciseSessions(String period) {
        String token = getToken();
        if (token == null) return null;
        return apiService.getExerciseSessions("Bearer " + token, period);
    }


    public Call<TodayTotalResponse> getTodayTotal() {
        String token = getToken();
        if (token == null) return null;
        return apiService.getTodayTotal("Bearer " + token);
    }




}
