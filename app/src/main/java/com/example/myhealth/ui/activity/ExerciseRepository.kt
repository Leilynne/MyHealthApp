package com.example.myhealth.ui.activity

import android.content.Context
import com.example.myhealth.models.ExerciseDetailResponse
import com.example.myhealth.network.ApiService
import java.time.LocalDate
import java.time.ZoneId
import retrofit2.Call

class ExerciseRepository(context: Context, private val apiService: ApiService) {
    private val context = context.applicationContext
    private fun token() = context.getSharedPreferences("MyHealthPrefs", 0).getString("auth_token", null)
    fun getExerciseById(id: Int): Call<ExerciseDetailResponse>? {
        val token = token() ?: return null
        return apiService.getExerciseById("Bearer $token", id)
    }
    fun getTodayTotal(): Call<TodayTotalResponse>? {
        val token = token() ?: return null
        val zone = ZoneId.systemDefault()
        return apiService.getTodayTotal("Bearer $token", LocalDate.now(zone).toString(), zone.id)
    }
}
