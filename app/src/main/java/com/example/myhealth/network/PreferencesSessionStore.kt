package com.example.myhealth.network

import android.content.SharedPreferences
import java.io.IOException

class PreferencesSessionStore(private val preferences: SharedPreferences) : SessionStore {
    override fun accessToken(): String? = preferences.getString("auth_token", null)
    override fun refreshToken(): String? = preferences.getString("refresh_token", null)
    override fun save(access: String, refresh: String) {
        if (!preferences.edit().putString("auth_token", access).putString("refresh_token", refresh).commit()) {
            throw IOException("Unable to persist rotated session")
        }
    }
    override fun clear() {
        preferences.edit().remove("auth_token").remove("refresh_token").apply()
    }
}
