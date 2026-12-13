package com.example.myhealth.network

import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class HealthSessionScopeTest {
    private class Store : SessionStore {
        var session = "new-account"
        override fun sessionId() = session
        override fun accessToken() = "new-account-token"
        override fun refreshToken() = "new-account-refresh"
        override fun save(access: String, refresh: String) = Unit
        override fun clear() = Unit
    }
    @Test fun oldHealthQueueCannotPickUpNewAccountAuthorization() {
        val store = Store()
        var reachedNetwork = false
        val http = OkHttpClient.Builder().addInterceptor(SessionHeaderInterceptor(store, "https://example.test/"))
            .addInterceptor { chain ->
                reachedNetwork = true
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("test").body("{}".toResponseBody()).build()
            }.build()
        val request = Request.Builder().url("https://example.test/api/watch-heart/import").tag(SessionScope::class.java, SessionScope("old-account")).build()
        assertThrows(IOException::class.java) { http.newCall(request).execute().close() }
        assertFalse(reachedNetwork)
    }
    @Test fun authenticationRetryCannotSwitchAccountAfterAnOldRequest() {
        val store = Store()
        val request = Request.Builder().url("https://example.test/api/watch-heart/import")
            .header("Authorization", "Bearer old-account-token").tag(SessionScope::class.java, SessionScope("old-account")).build()
        val response = Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(401).message("expired").build()
        assertNull(SessionAuthenticator(store) { fail("Must not refresh another account"); null }.authenticate(null, response))
    }
}
