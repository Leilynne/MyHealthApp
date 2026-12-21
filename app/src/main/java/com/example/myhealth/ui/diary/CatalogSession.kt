package com.example.myhealth.ui.diary

import android.content.SharedPreferences
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/** Identity survives token refresh, but changes on login and disappears on logout. */
interface CatalogSession {
    fun currentId(): String?
    val changes: Flow<Unit>
}

class PreferencesCatalogSession(private val preferences: SharedPreferences) : CatalogSession {
    override fun currentId(): String? =
        if (preferences.getString("auth_token", null).isNullOrBlank()) null
        else preferences.getString("health_session_id", null)

    override val changes: Flow<Unit> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key == "health_session_id" || key == "auth_token") trySend(Unit)
        }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        trySend(Unit)
        awaitClose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }
}
