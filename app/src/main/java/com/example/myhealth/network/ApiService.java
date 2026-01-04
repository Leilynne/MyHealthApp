package com.example.myhealth.network;

import com.example.myhealth.models.HeartParameterRequest;
import com.example.myhealth.models.HeartParameterResponse;
import com.example.myhealth.models.LoginRequest;
import com.example.myhealth.models.LoginResponse;
import com.example.myhealth.models.RegisterRequest;
import com.example.myhealth.models.RegisterResponse;
import com.example.myhealth.ui.heart.HeartParameterListResponse;

import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.GET;
import retrofit2.http.Header;
import retrofit2.http.Headers;
import retrofit2.http.POST;
import retrofit2.http.Query;

public interface ApiService {
    @Headers("Content-Type: application/ld+json")
    @POST("/api/register")
    Call<RegisterResponse> register(@Body RegisterRequest request);

    @Headers("Content-Type: application/ld+json")
    @POST("/api/login")
    Call<LoginResponse> login(@Body LoginRequest request);

    @Headers("Content-Type: application/ld+json")
    @POST("/api/heart-parameters")
    Call<HeartParameterResponse> addHeartParameter(
            @Header("Authorization") String bearerToken,
            @Body HeartParameterRequest request
    );

    @Headers("Content-Type: application/ld+json")
    @GET("/api/heart-parameters")
    Call<HeartParameterListResponse> getHeartParameters(
            @Header("Authorization") String bearerToken,
            @Query("period") String period
    );




}
