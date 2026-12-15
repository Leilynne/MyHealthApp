package com.example.myhealth.network;

import com.example.myhealth.models.ExerciseDetailResponse;
import com.example.myhealth.models.FoodItem;
import com.example.myhealth.models.FoodRequest;
import com.example.myhealth.models.HeartParameterRequest;
import com.example.myhealth.models.HeartParameterResponse;
import com.example.myhealth.models.LoginRequest;
import com.example.myhealth.models.LoginResponse;
import com.example.myhealth.models.NutrientsResponse;
import com.example.myhealth.models.RegisterRequest;
import com.example.myhealth.models.RegisterResponse;
import com.example.myhealth.models.WeightParameterResponse;
import com.example.myhealth.ui.activity.CurrentUserResponse;
import com.example.myhealth.ui.activity.ExerciseSessionResponse;
import com.example.myhealth.ui.activity.TodayTotalResponse;
import com.example.myhealth.ui.diary.AddFoodIntakeRequest;
import com.example.myhealth.ui.diary.FoodIntakeRequest;
import com.example.myhealth.ui.diary.FoodIntakeResponse;
import com.example.myhealth.ui.heart.HeartParameterListResponse;
import com.example.myhealth.ui.notification.MedicationScheduleRequest;
import com.example.myhealth.ui.notification.MedicationScheduleResponse;

import java.util.Map;

import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.DELETE;
import retrofit2.http.GET;
import retrofit2.http.Header;
import retrofit2.http.Headers;
import retrofit2.http.PATCH;
import retrofit2.http.POST;
import retrofit2.http.Path;
import retrofit2.http.Query;

public interface ApiService {
    @Headers("Content-Type: application/json")
    @POST("api/watch-activity/import")
    Call<com.example.myhealth.health.WatchActivityReceipt> importWatchActivity(
            @Body com.example.myhealth.health.WatchActivityBatch batch, @retrofit2.http.Tag SessionScope scope);

    @GET("api/activity-summary")
    Call<com.example.myhealth.health.ActivitySummary> getActivitySummary(
            @Query("dateFrom") String from, @Query("dateTo") String to, @Query("timeZone") String zone,
            @retrofit2.http.Tag SessionScope scope);

    @GET("api/activity-diary")
    Call<com.example.myhealth.ui.activity.ActivityDiaryPage> getActivityDiary(
            @Query("dateFrom") String from, @Query("dateTo") String to, @Query("timeZone") String zone,
            @Query("page") int page, @Query("itemsPerPage") int size, @retrofit2.http.Tag SessionScope scope);

    @DELETE("api/activity-diary/{source}/{id}")
    Call<Void> deleteActivity(@Path("source") String source, @Path("id") int id, @retrofit2.http.Tag SessionScope scope);

    @Headers("Content-Type: application/json")
    @POST("api/watch-heart/import")
    Call<com.example.myhealth.health.WatchHeartReceipt> importWatchHeart(
            @Body com.example.myhealth.health.WatchHeartBatch batch,
            @retrofit2.http.Tag SessionScope scope);

    @GET("api/watch-heart/summary")
    Call<com.example.myhealth.health.WatchHeartSummary> getWatchHeartSummary(
            @Query("fromMs") long fromMs, @Query("toMs") long toMs,
            @Query("maxPoints") int maxPoints, @Query("sourcePackage") String source,
            @retrofit2.http.Tag SessionScope scope);
    @GET("api/{collection}")
    Call<com.google.gson.JsonObject> getCollectionPage(@Path("collection") String collection,
            @Query("page") int page, @Query("itemsPerPage") int size,
            @retrofit2.http.QueryMap Map<String,String> filters);

    @DELETE("api/heart-parameters/{id}")
    Call<Void> deleteHeartParameter(@Path("id") int id);

    @DELETE("api/weight-parameters/{id}")
    Call<Void> deleteWeightParameter(@Path("id") int id);

    @GET("api/heart-parameters")
    Call<HeartParameterListResponse> getHeartParametersPage(
            @Header("Authorization") String bearerToken, @Query("datetimeFrom") String datetimeFrom,
            @Query("datetimeTo") String datetimeTo, @Query("page") int page, @Query("itemsPerPage") int itemsPerPage);

    @GET("api/food-intake")
    Call<FoodIntakeResponse> getFoodIntakeForDatesPage(@Header("Authorization") String bearerToken,
            @Query("dateFrom") String from,@Query("dateTo") String to,
            @Query("page") int page,@Query("itemsPerPage") int size);


    @GET("api/exercise-session")
    Call<ExerciseSessionResponse> getExerciseSessionsPage(
            @Header("Authorization") String bearerToken, @Query("datetimeFrom") String datetimeFrom,
            @Query("datetimeTo") String datetimeTo, @Query("page") int page, @Query("itemsPerPage") int itemsPerPage);

    @GET("api/weight-parameters")
    Call<com.example.myhealth.models.WeightParameterListResponse> getWeightParametersPage(
            @Header("Authorization") String bearerToken, @Query("datetimeFrom") String datetimeFrom,
            @Query("datetimeTo") String datetimeTo, @Query("page") int page, @Query("itemsPerPage") int itemsPerPage);


    @Headers("Content-Type: application/ld+json")
    @POST("api/weight-parameters")
    Call<WeightParameterResponse> addWeightParameter(
            @Header("Authorization") String bearerToken,
            @Body Map<String, Double> body
    );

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
    @GET("/api/user/current")
    Call<CurrentUserResponse> getCurrentUser(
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



    @GET("/api/exercise-session/today-total")
    @Headers("Content-Type: application/ld+json")
    Call<TodayTotalResponse> getTodayTotal(
            @Header("Authorization") String bearerToken
    );




    @Headers("Content-Type: application/ld+json")
    @POST("/api/medication-schedule")
    Call<MedicationScheduleResponse> addMedicationSchedule(
            @Header("Authorization") String bearerToken,
            @Body MedicationScheduleRequest request
    );


    @Headers("Content-Type: application/ld+json")
    @POST("/api/medication-schedule")
    Call<MedicationScheduleResponse> addMedicationSchedule(@Body Map<String, Object> body);


    @DELETE("/api/medication-schedule/{id}")
    Call<Void> deleteMedicationSchedule(@Path("id") int id);

    @Headers("Content-Type: application/ld+json")
    @POST("/api/medication-schedule")
    Call<MedicationScheduleResponse> addMedicationSchedule(@Body MedicationScheduleRequest request);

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



    @DELETE("api/food-intake/{id}")
    Call<Void> deleteFoodIntakeById(
            @Header("Authorization") String bearerToken,
            @Path("id") int id
    );


    @GET("api/food/{id}")
    @Headers("Content-Type: application/ld+json")
    Call<FoodItem> getFoodById(
            @Path("id") int id,
            @Header("Authorization") String bearerToken
    );


    @POST("api/food-intake")
    @Headers("Content-Type: application/ld+json")
    Call<FoodIntakeResponse> addFoodIntake(
            @Header("Authorization") String bearerToken,
            @Body FoodIntakeRequest body
    );

    @POST("api/food-intake")
    @Headers("Content-Type: application/ld+json")
    Call<FoodIntakeResponse> addFoodIntake(
            @Header("Authorization") String bearerToken,
            @Body AddFoodIntakeRequest body
    );

    @GET("/api/food-intake/nutrients")
    @Headers("Content-Type: application/ld+json")
    Call<NutrientsResponse> getNutrients(
            @Header("Authorization") String bearerToken,
            @Query("period") String period
    );

    @GET("api/food-intake/nutrients")
    Call<NutrientsResponse> getNutrientsForDates(
            @Header("Authorization") String bearerToken,
            @Query("dateFrom") String dateFrom,
            @Query("dateTo") String dateTo
    );



    @POST("/api/food")
    @Headers("Content-Type: application/ld+json")
    Call<FoodItem> createFood(
            @Header("Authorization") String bearerToken,
            @Body FoodRequest request
    );

    @DELETE("/api/food-intake")
    @Headers("Content-Type: application/ld+json")
    Call<Void> deleteFoodIntake(
            @Header("Authorization") String token,
            @Query("type") String mealType);

}
