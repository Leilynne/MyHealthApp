package com.example.myhealth.ui.login

import android.content.SharedPreferences
import com.example.myhealth.network.ApiClient
import com.example.myhealth.ui.diary.CatalogSession
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow

interface LoginSession : CatalogSession {
    val epoch: Long get() = 0
    fun clearIfCurrent(expected: String?): Boolean = false
    fun establish(expected: String?, credentials: LoginSource.Credentials): String?
}

class PreferencesLoginSession(private val preferences: SharedPreferences) : LoginSession {
    private val changesSeen = AtomicLong()
    override val epoch get() = changesSeen.get()
    override fun currentId() = ApiClient.loginSessionId()
    override val changes = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key in setOf("auth_token", "refresh_token", "health_session_id")) {
                changesSeen.incrementAndGet()
                trySend(Unit)
            }
        }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        trySend(Unit)
        awaitClose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    override fun clearIfCurrent(expected: String?) = ApiClient.clearSessionIfUnchanged(expected)
    override fun establish(expected: String?, credentials: LoginSource.Credentials): String? =
        ApiClient.saveSessionIfUnchanged(expected, credentials.access, credentials.refresh)
}
