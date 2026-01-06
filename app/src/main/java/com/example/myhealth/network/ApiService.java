package com.example.myhealth.network;

import com.example.myhealth.models.ExerciseDetailResponse;
import com.example.myhealth.models.ExerciseListResponse;
import com.example.myhealth.models.ExerciseSession;
import com.example.myhealth.models.HeartParameterRequest;
import com.example.myhealth.models.HeartParameterResponse;
import com.example.myhealth.models.LoginRequest;
import com.example.myhealth.models.LoginResponse;
import com.example.myhealth.models.RegisterRequest;
import com.example.myhealth.models.RegisterResponse;
import com.example.myhealth.models.UserResponse;
import com.example.myhealth.ui.activity.CurrentUserResponse;
import com.example.myhealth.ui.activity.ExerciseSessionResponse;
import com.example.myhealth.ui.activity.TodayTotalResponse;
import com.example.myhealth.ui.heart.HeartParameterListResponse;
import com.example.myhealth.ui.notification.MedicationScheduleRequest;
import com.example.myhealth.ui.notification.MedicationScheduleResponse;
import com.example.myhealth.ui.notification.MedicineResponse;

import java.util.List;
import java.util.Map;

import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.GET;
import retrofit2.http.Header;
import retrofit2.http.Headers;
import retrofit2.http.PATCH;
import retrofit2.http.POST;
import retrofit2.http.Path;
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

    @Headers("Content-Type: application/ld+json")
    @GET("/api/user/current")
    Call<CurrentUserResponse> getCurrentUser(
            @Header("Authorization") String bearerToken
    );

    @Headers("Content-Type: application/ld+json")
    @GET("/api/exercise")
    Call<ExerciseListResponse> getExercises(
            @Header("Authorization") String bearerToken
    );

    @Headers("Content-Type: application/ld+json")
    @GET("/api/exercise/{id}")
    Call<ExerciseDetailResponse> getExerciseById(
            @Header("Authorization") String bearerToken,
            @Path("id") int id
    );

    @Headers("Content-Type: application/ld+json")
    @POST("/api/exercise-session")
    Call<Void> addExerciseSession(
            @Header("Authorization") String bearerToken,
            @Body Map<String, Object> body
    );

    @Headers("Content-Type: application/ld+json")
    @POST("/api/exercise")
    Call<ExerciseDetailResponse> addCustomExercise(
            @Header("Authorization") String bearerToken,
            @Body Map<String, Object> body
    );

    @GET("/api/exercise-session")
    @Headers("Content-Type: application/ld+json")
    Call<ExerciseSessionResponse> getExerciseSessions(
            @Header("Authorization") String bearerToken,
            @Query("period") String period
    );


    @GET("/api/exercise-session/today-total")
    @Headers("Content-Type: application/ld+json")
    Call<TodayTotalResponse> getTodayTotal(
            @Header("Authorization") String bearerToken
    );


    @Headers("Content-Type: application/ld+json")
    @GET("/api/medicine")
    Call<MedicineResponse> getMedicines();


    @Headers("Content-Type: application/ld+json")
    @POST("/api/medication-schedule")
    Call<MedicationScheduleResponse> addMedicationSchedule(
            @Header("Authorization") String bearerToken,
            @Body MedicationScheduleRequest request
    );


    @Headers("Content-Type: application/ld+json")
    @POST("/api/medication-schedule")
    Call<MedicationScheduleResponse> addMedicationSchedule(@Body Map<String, Object> body);

    @Headers("Content-Type: application/merge-patch+json")
    @PATCH("/api/user/edit")
    Call<CurrentUserResponse> editUser(
            @Header("Authorization") String bearerToken,
            @Body Map<String, Object> fields
    );

    @Headers("Content-Type: application/merge-patch+json")
    @PATCH("/api/user/edit")
    Call<CurrentUserResponse> updateUser(
            @Header("Authorization") String bearerToken,
            @Body Map<String, Object> body
    );

}
