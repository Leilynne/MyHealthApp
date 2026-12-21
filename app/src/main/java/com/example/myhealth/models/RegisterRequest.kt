package com.example.myhealth.models

// Keep the password out of generated diagnostic strings.
class RegisterRequest(
    val email: String,
    val name: String,
    val height: Int,
    val targetWeight: Double,
    val dateOfBirth: String,
    val password: String
)
