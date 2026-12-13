package com.example.myhealth.network

import okhttp3.Interceptor
import okhttp3.Response
import okhttp3.HttpUrl.Companion.toHttpUrl

/** Adds the current token to protected API requests, including legacy calls with no header parameter. */
class SessionHeaderInterceptor(private val store: SessionStore, baseUrl: String) : Interceptor {
    private val origin = baseUrl.toHttpUrl()
    override fun intercept(chain: Interceptor.Chain): Response {
        var request = chain.request()
        val url = request.url
        if (url.scheme == origin.scheme && url.host == origin.host && url.port == origin.port &&
            url.encodedPath.startsWith("/api/") && url.encodedPath !in publicPaths) {
            synchronized(store) {
                val scope = request.tag(SessionScope::class.java)
                if (scope != null && scope.id != store.sessionId()) throw java.io.IOException("Session changed before health request")
                store.accessToken()?.let { token ->
                    request = request.newBuilder().header("Authorization", "Bearer $token").build()
                }
            }
        }
        return chain.proceed(request)
    }
    private companion object {
        val publicPaths = setOf("/api/login", "/api/register", "/api/token/refresh", "/api/health")
    }
}
