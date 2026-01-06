package com.example.myhealth.models;
import android.content.Context;

import com.example.myhealth.ui.activity.CurrentUserResponse;
import com.example.myhealth.network.ApiService;

import java.util.Map;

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
