package com.example.myhealth.network

import com.google.gson.Gson
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaType
import java.io.IOException

/** A separate client prevents refresh recursion and avoids the async dispatcher during authentication. */
class TokenRefreshClient @JvmOverloads constructor(
    private val baseUrl: String,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false).build()
) {
    private val gson = Gson()
    fun refresh(token: String): SessionTokens? {
        val request = Request.Builder().url(baseUrl + "api/token/refresh")
            .post(gson.toJson(mapOf("refreshToken" to token)).toRequestBody("application/ld+json".toMediaType()))
            .build()
        client.newCall(request).execute().use { response ->
            if (response.code == 401) return null
            if (!response.isSuccessful) throw IOException("Token refresh failed: HTTP ${response.code}")
            try {
                val json = com.google.gson.JsonParser.parseString(response.body?.string() ?: "").asJsonObject
                return SessionTokens(json["token"].asString, json["refreshToken"].asString)
            } catch (error: RuntimeException) {
                throw IOException("Invalid token response", error)
            }
        }
    }
}
