package com.example.myhealth.network;

import com.example.myhealth.models.BrandResponse;
import com.example.myhealth.models.CategoryResponse;
import com.example.myhealth.models.ExerciseDetailResponse;
import com.example.myhealth.models.ExerciseListResponse;
import com.example.myhealth.models.FoodItem;
import com.example.myhealth.models.FoodListResponse;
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
import com.example.myhealth.ui.notification.MedicineResponse;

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
    @GET("api/heart-parameters")
    Call<HeartParameterListResponse> getHeartParametersPage(
            @Header("Authorization") String bearerToken, @Query("period") String period,
            @Query("page") int page, @Query("itemsPerPage") int itemsPerPage);

    @GET("api/food-intake")
    Call<FoodIntakeResponse> getFoodIntakeForDates(
            @Header("Authorization") String bearerToken,
            @Query("dateFrom") String dateFrom, @Query("dateTo") String dateTo);

    @GET("api/exercise-session")
    Call<ExerciseSessionResponse> getExerciseSessionsPage(
            @Header("Authorization") String bearerToken, @Query("period") String period,
            @Query("page") int page, @Query("itemsPerPage") int itemsPerPage);

    @GET("api/weight-parameters")
    Call<com.example.myhealth.models.WeightParameterListResponse> getWeightParametersPage(
            @Header("Authorization") String bearerToken, @Query("period") String period,
            @Query("page") int page, @Query("itemsPerPage") int itemsPerPage);

    @GET("api/weight-parameters")
    Call<com.example.myhealth.models.WeightParameterListResponse> getWeightParameters(
            @Header("Authorization") String bearerToken,
            @Query("period") String period
    );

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

    @GET("/api/medication-schedule")
    Call<com.example.myhealth.ui.notification.MedicationScheduleCollection> getMedicationSchedules();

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

    @GET("api/food-intake")
    @Headers("Content-Type: application/ld+json")
    Call<FoodIntakeResponse> getFoodIntake(
            @Header("Authorization") String bearerToken
    );

    @GET("api/food-intake")
    Call<FoodIntakeResponse> getFoodIntake(
            @Header("Authorization") String bearerToken,
            @Query("date") String date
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

    @GET("api/food")
    @Headers("Content-Type: application/ld+json")
    Call<FoodListResponse> getAllFood(@Header("Authorization")
                                  String bearerToken);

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

    @GET("/api/brand")
    @Headers("Content-Type: application/ld+json")
    Call<BrandResponse> getBrands(@Header("Authorization") String bearerToken);

    @GET("/api/category")
    @Headers("Content-Type: application/ld+json")
    Call<CategoryResponse> getCategories(@Header("Authorization") String bearerToken);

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
