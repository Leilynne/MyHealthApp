package com.example.myhealth.models

data class RegisterRequest(
    val email: String,
    val name: String,
    val height: Int,
    val targetWeight: Double,
    val dateOfBirth: String,
    val password: String
)
