package com.example.myhealth.ui.notification

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import com.example.myhealth.ui.compose.MyHealthComposeTheme

class LsDetailActivity:AppCompatActivity() {
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window,false)
        setContent {MyHealthComposeTheme {
            LsDetailScreen(intent.getStringExtra("medicine_name").orEmpty(),intent.getStringExtra("medicine_description").orEmpty())
        }}
    }
}
