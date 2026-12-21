package com.example.myhealth

import android.app.Activity
import android.app.Application
import android.content.res.Configuration
import android.os.Bundle
import androidx.core.view.WindowCompat
import com.example.myhealth.network.ApiClient

class MyHealthApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        com.example.myhealth.ui.profile.AppTheme.apply(this)
        ApiClient.initialize(getSharedPreferences("MyHealthPrefs", MODE_PRIVATE))
        // Exact-alarm access revocation cancels alarms and stops the app; recover on its next start.
        com.example.myhealth.ui.notification.MedicationReminders.restore(this)
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityResumed(activity: Activity) {
                val light = activity.resources.configuration.uiMode and
                    Configuration.UI_MODE_NIGHT_MASK != Configuration.UI_MODE_NIGHT_YES
                // Apply after the decor attaches; edge-to-edge setup may replace early flags.
                activity.window.decorView.post {
                    WindowCompat.getInsetsController(activity.window, activity.window.decorView).apply {
                        isAppearanceLightStatusBars = light
                        isAppearanceLightNavigationBars = light
                    }
                }
            }
            override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
    }
}
