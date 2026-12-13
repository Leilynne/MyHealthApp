package com.example.myhealth.health

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myhealth.network.PreferencesSessionStore
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HealthSessionTest {
    @Test fun opaqueSessionsMigrateAndKeepIdentityThroughRefresh() {
        val prefs = InstrumentationRegistry.getInstrumentation().targetContext.getSharedPreferences("test_health_session", Context.MODE_PRIVATE)
        prefs.edit().clear().putString("auth_token", "opaque-access").putString("refresh_token", "opaque-refresh").commit()
        try {
            val store = PreferencesSessionStore(prefs)
            val original = prefs.getString("health_session_id", null)
            assertNotNull(original)
            store.save("rotated-access", "rotated-refresh")
            assertEquals(original, prefs.getString("health_session_id", null))
            store.startSession("another-user-access", "another-user-refresh")
            assertNotEquals(original, prefs.getString("health_session_id", null))
            store.clear()
            assertNull(prefs.getString("health_session_id", null))
        } finally { prefs.edit().clear().commit() }
    }
}
