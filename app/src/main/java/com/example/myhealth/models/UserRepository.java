package com.example.myhealth.models;
import android.content.Context;

import com.example.myhealth.ui.activity.CurrentUserResponse;
import com.example.myhealth.network.ApiService;

import java.util.Map;
import java.util.Collections;

import retrofit2.Call;

public class UserRepository {

    private final ApiService apiService;
    private final Context context;

    public UserRepository(Context context, ApiService apiService) {
        this.context = context.getApplicationContext();
        this.apiService = apiService;
    }

    public Call<CurrentUserResponse> getCurrentUser() {
        String token = context
                .getSharedPreferences("MyHealthPrefs", 0)
                .getString("auth_token", null);

        if (token == null) {
            return null;
        }

        return apiService.getCurrentUser("Bearer " + token);
    }

    public Call<WeightParameterListResponse> getWeightParameters(String period) {
        String token = context.getSharedPreferences("MyHealthPrefs", 0).getString("auth_token", null);
        return token == null ? null : apiService.getWeightParameters("Bearer " + token, period);
    }

    public Call<WeightParameterResponse> saveWeight(double weight) {
        String token = context.getSharedPreferences("MyHealthPrefs", 0).getString("auth_token", null);
        if (token == null) return null;
        return apiService.addWeightParameter("Bearer " + token, Collections.singletonMap("weight", weight));
    }


    public Call<CurrentUserResponse> updateUser(Map<String, Object> updates) {
        String token = context
                .getSharedPreferences("MyHealthPrefs", 0)
                .getString("auth_token", null);

        if (token == null) {
            return null;
        }

        return apiService.updateUser("Bearer " + token, updates);
    }
}
