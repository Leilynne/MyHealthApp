package com.example.myhealth

import android.app.Application
import com.example.myhealth.network.ApiClient

class MyHealthApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        ApiClient.initialize(getSharedPreferences("MyHealthPrefs", MODE_PRIVATE))
    }
}
