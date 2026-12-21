package com.example.myhealth.network;

import com.example.myhealth.models.ExerciseDetailResponse;
import com.example.myhealth.models.FoodItem;
import com.example.myhealth.models.FoodRequest;
import com.example.myhealth.models.HeartParameterRequest;
import com.example.myhealth.models.HeartParameterResponse;
import com.example.myhealth.models.LoginRequest;
import com.example.myhealth.models.NutrientsResponse;
import com.example.myhealth.models.RegisterRequest;
import com.example.myhealth.models.WeightParameterResponse;
import com.example.myhealth.ui.activity.CurrentUserResponse;
import com.example.myhealth.ui.activity.ExerciseSessionResponse;
import com.example.myhealth.ui.diary.AddFoodIntakeRequest;
import com.example.myhealth.ui.diary.FoodIntakeResponse;
import com.example.myhealth.ui.notification.MedicationScheduleRequest;

import java.util.Map;

import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.DELETE;
import retrofit2.http.GET;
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

    @GET("api/food")
    Call<com.google.gson.JsonObject> getFoodCatalogPage(
            @Query("page") int page, @Query("itemsPerPage") int size,
            @retrofit2.http.QueryMap Map<String,String> filters,
            @retrofit2.http.Tag SessionScope scope);

    @GET("api/medication-schedule")
    Call<com.google.gson.JsonObject> getMedicationSchedulePage(
            @Query("page") int page, @Query("itemsPerPage") int size,
            @retrofit2.http.Tag SessionScope scope);

    @DELETE("/api/medication-schedule/{id}")
    Call<Void> deleteMedicationScheduleEntry(@Path("id") int id,
            @retrofit2.http.Tag SessionScope scope);

    @GET("api/medicine")
    Call<com.google.gson.JsonObject> getMedicineCatalogPage(
            @Query("page") int page, @Query("itemsPerPage") int size,
            @retrofit2.http.QueryMap Map<String,String> filters,
            @retrofit2.http.Tag SessionScope scope);

    @GET("api/exercise")
    Call<com.google.gson.JsonObject> getExerciseCatalogPage(
            @Query("page") int page, @Query("itemsPerPage") int size,
            @retrofit2.http.QueryMap Map<String,String> filters,
            @retrofit2.http.Tag SessionScope scope);

    @GET("api/heart-parameters")
    Call<com.google.gson.JsonObject> getHeartDiaryPage(
            @Query("datetimeFrom") String from, @Query("datetimeTo") String to,
            @Query("page") int page, @Query("itemsPerPage") int size, @retrofit2.http.Tag SessionScope scope);

    @Headers("Content-Type: application/ld+json")
    @POST("api/heart-parameters")
    Call<HeartParameterResponse> saveOverviewHeart(@Body HeartParameterRequest request, @retrofit2.http.Tag SessionScope scope);

    @DELETE("api/heart-parameters/{id}")
    Call<Void> deleteHeartDiaryEntry(@Path("id") int id, @retrofit2.http.Tag SessionScope scope);

    @GET("api/user/current")
    Call<com.google.gson.JsonObject> getProfile(@retrofit2.http.Tag SessionScope scope);

    @GET("api/user/current")
    Call<CurrentUserResponse> getOverviewUser(@retrofit2.http.Tag SessionScope scope);

    @Headers("Content-Type: application/ld+json")
    @POST("api/weight-parameters")
    Call<WeightParameterResponse> saveOverviewWeight(@Body Map<String, Double> body, @retrofit2.http.Tag SessionScope scope);

    @GET("api/weight-parameters")
    Call<com.example.myhealth.models.WeightParameterListResponse> getOverviewWeights(
            @Query("datetimeFrom") String from, @Query("datetimeTo") String to,
            @Query("page") int page, @Query("itemsPerPage") int size, @retrofit2.http.Tag SessionScope scope);

    @GET("api/exercise-session")
    Call<ExerciseSessionResponse> getOverviewSessions(
            @Query("datetimeFrom") String from, @Query("datetimeTo") String to,
            @Query("page") int page, @Query("itemsPerPage") int size, @retrofit2.http.Tag SessionScope scope);

    @GET("api/food-intake")
    Call<FoodIntakeResponse> getOverviewMeals(
            @Query("dateFrom") String from, @Query("dateTo") String to,
            @Query("page") int page, @Query("itemsPerPage") int size, @retrofit2.http.Tag SessionScope scope);

    @GET("api/exercise-session/today-total")
    Call<com.google.gson.JsonObject> getOverviewToday(@Query("date") String date, @Query("timeZone") String zone,
            @retrofit2.http.Tag SessionScope scope);

    @GET("api/weight-parameters")
    Call<com.google.gson.JsonObject> getWeightDiaryPage(
            @Query("datetimeFrom") String from, @Query("datetimeTo") String to,
            @Query("page") int page, @Query("itemsPerPage") int size, @retrofit2.http.Tag SessionScope scope);

    @DELETE("api/weight-parameters/{id}")
    Call<Void> deleteWeightDiaryEntry(@Path("id") int id, @retrofit2.http.Tag SessionScope scope);

    @Headers("Content-Type: application/ld+json")
    @POST("api/register")
    Call<com.google.gson.JsonObject> createAccount(@Body RegisterRequest request);

    @Headers("Content-Type: application/ld+json")
    @POST("api/login")
    Call<com.google.gson.JsonObject> authenticate(@Body LoginRequest request);

    @GET("/api/exercise/{id}")
    Call<com.google.gson.JsonObject> getExerciseCard(
            @Path("id") int id, @retrofit2.http.Tag SessionScope scope
    );

    @Headers("Content-Type: application/ld+json")
    @POST("/api/exercise-session")
    Call<Void> saveExerciseSession(
            @Body Map<String, Object> body, @retrofit2.http.Tag SessionScope scope
    );

    @Headers("Content-Type: application/ld+json")
    @POST("/api/exercise")
    Call<ExerciseDetailResponse> createExercise(
            @Body Map<String, Object> body, @retrofit2.http.Tag SessionScope scope
    );

    @Headers("Content-Type: application/ld+json")
    @POST("/api/medication-schedule")
    Call<com.google.gson.JsonObject> createMedicationEntry(
            @Body MedicationScheduleRequest request,
            @retrofit2.http.Tag SessionScope scope);

    @Headers("Content-Type: application/merge-patch+json")
    @PATCH("api/user/edit")
    Call<com.google.gson.JsonObject> updateProfile(@Body Map<String, Object> body, @retrofit2.http.Tag SessionScope scope);

    @GET("api/food/{id}")
    Call<FoodItem> getPortionFood(@Path("id") int id, @retrofit2.http.Tag SessionScope scope);

    @POST("api/food-intake")
    @Headers("Content-Type: application/ld+json")
    Call<Void> savePortion(@Body AddFoodIntakeRequest body, @retrofit2.http.Tag SessionScope scope);

    @GET("api/food-intake")
    Call<com.google.gson.JsonObject> getFoodDiaryPage(@Query("date") String date,
            @Query("page") int page, @Query("itemsPerPage") int size, @retrofit2.http.Tag SessionScope scope);

    @GET("api/food-intake/nutrients")
    Call<NutrientsResponse> getDiaryNutrients(@Query("dateFrom") String from,
            @Query("dateTo") String to, @retrofit2.http.Tag SessionScope scope);

    @DELETE("api/food-intake/{id}")
    Call<Void> deleteDiaryEntry(@Path("id") int id, @retrofit2.http.Tag SessionScope scope);

    @GET("api/{collection}")
    Call<com.google.gson.JsonObject> getProductOptions(
            @Path("collection") String collection, @Query("page") int page,
            @Query("itemsPerPage") int size, @retrofit2.http.Tag SessionScope scope);

    @POST("/api/food")
    @Headers("Content-Type: application/ld+json")
    Call<FoodItem> createProduct(@Body FoodRequest request, @retrofit2.http.Tag SessionScope scope);

}
