package com.example.myhealth.models

data class FoodRequest(
    val name: String,
    val description: String,
    val proteins: Double,
    val fats: Double,
    val carbohydrates: Double,
    val calories: Int,
    val brandId: Int,
    val categoryId: Int
)
