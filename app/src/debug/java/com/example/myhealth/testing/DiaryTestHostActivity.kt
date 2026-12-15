package com.example.myhealth.testing

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.example.myhealth.R

/** A fragment host with the same inset handling as MainActivity, available only in debug builds. */
class DiaryTestHostActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_diary_test_host)
    }
}
