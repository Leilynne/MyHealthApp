package com.example.myhealth.ui.notification;

import com.example.myhealth.network.ApiClient;
import com.example.myhealth.network.ApiService;

import retrofit2.Retrofit;

public class RetrofitClient {

    public static Retrofit getInstance() {
        return ApiClient.getClient();
    }

    public static ApiService getApiService() {
        return ApiClient.getApiService();
    }
}
