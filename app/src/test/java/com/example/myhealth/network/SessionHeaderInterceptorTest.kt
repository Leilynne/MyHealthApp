package com.example.myhealth.network

import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test

class SessionHeaderInterceptorTest {
    private val store = object : SessionStore {
        override fun accessToken() = "current"
        override fun refreshToken() = "refresh"
        override fun save(access: String, refresh: String) {}
        override fun clear() {}
    }
    private fun request(url: String): Request {
        var observed: Request? = null
        val client = OkHttpClient.Builder()
            .addInterceptor(SessionHeaderInterceptor(store, "https://example.test/"))
            .addInterceptor { chain ->
                observed = chain.request()
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200)
                    .message("Test").body("{}".toResponseBody()).build()
            }.build()
        client.newCall(Request.Builder().url(url).build()).execute().close()
        return observed!!
    }
    @Test fun authenticatesMedicineCatalogDespiteLegacyMissingHeaderParameter() {
        assertEquals("Bearer current", request("https://example.test/api/medicine").header("Authorization"))
    }
    @Test fun doesNotAttachTokensToPublicEndpointsOrOtherOrigins() {
        listOf("https://example.test/api/login", "https://example.test/api/register",
            "https://example.test/api/token/refresh", "https://other.test/api/medicine",
            "http://example.test/api/medicine").forEach { assertNull(request(it).header("Authorization")) }
    }
}
