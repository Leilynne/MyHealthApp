package com.example.myhealth.network

import okhttp3.Authenticator
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route
import java.io.IOException

interface SessionStore {
    fun accessToken(): String?
    fun refreshToken(): String?
    fun save(access: String, refresh: String)
    fun clear()
    fun sessionId(): String? = null
}

/** Pins queued health data to the login session that authorized its upload. */
data class SessionScope(val id: String)

data class SessionTokens(val token: String, val refreshToken: String)

/** Serializes refresh rotation: concurrent 401s must reuse the new pair, never replay the old one. */
class SessionAuthenticator(
    private val store: SessionStore,
    private val refresh: (String) -> SessionTokens?
) : Authenticator {
    override fun authenticate(route: Route?, response: Response): Request? {
        if (response.request.header("Authorization") == null || response.priorResponse != null) return null
        synchronized(store) {
            val scope = response.request.tag(SessionScope::class.java)
            if (scope != null && scope.id != store.sessionId()) return null
            val access = store.accessToken() ?: return null
            if (response.request.header("Authorization") != "Bearer $access") {
                return response.request.newBuilder().header("Authorization", "Bearer $access").build()
            }
            val refreshToken = store.refreshToken()?.takeIf { it.isNotBlank() } ?: return null
            // IOException leaves the stored session intact; it is not evidence of an invalid token.
            val tokens = refresh(refreshToken)
            if (tokens == null) { store.clear(); return null }
            if (tokens.token.isBlank() || tokens.refreshToken.isBlank()) throw IOException("Incomplete token response")
            store.save(tokens.token, tokens.refreshToken)
            return response.request.newBuilder().header("Authorization", "Bearer ${tokens.token}").build()
        }
    }
}
