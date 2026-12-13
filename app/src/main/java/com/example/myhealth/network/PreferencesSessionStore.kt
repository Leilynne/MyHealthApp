package com.example.myhealth.network

import android.content.SharedPreferences
import java.io.IOException

class PreferencesSessionStore(private val preferences: SharedPreferences) : SessionStore {
    init {
        // Migrate an existing opaque-token session without requiring another login.
        if (accessToken() != null && preferences.getString("health_session_id", null) == null) {
            save(accessToken()!!, refreshToken() ?: "")
        }
    }
    override fun accessToken(): String? = preferences.getString("auth_token", null)
    override fun refreshToken(): String? = preferences.getString("refresh_token", null)
    override fun sessionId(): String? = preferences.getString("health_session_id", null)
    override fun save(access: String, refresh: String) {
        persist(access, refresh, preferences.getString("health_session_id", null) ?: java.util.UUID.randomUUID().toString())
    }
    fun startSession(access: String, refresh: String) {
        persist(access, refresh, java.util.UUID.randomUUID().toString())
    }
    private fun persist(access: String, refresh: String, sessionId: String) {
        if (!preferences.edit().putString("auth_token", access).putString("refresh_token", refresh)
                .putString("health_session_id", sessionId).commit()) {
            throw IOException("Unable to persist rotated session")
        }
    }
    override fun clear() {
        preferences.edit().remove("auth_token").remove("refresh_token").remove("health_session_id").apply()
    }
}
