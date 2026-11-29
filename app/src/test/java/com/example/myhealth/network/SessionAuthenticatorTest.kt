package com.example.myhealth.network

import okhttp3.*
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class SessionAuthenticatorTest {
    private class Store : SessionStore {
        var access: String? = "old"
        var refresh: String? = "refresh-old"
        override fun accessToken() = access
        override fun refreshToken() = refresh
        override fun save(access: String, refresh: String) { this.access = access; this.refresh = refresh }
        override fun clear() { access = null; refresh = null }
    }
    private fun unauthorized(token: String = "old") = Response.Builder()
        .request(Request.Builder().url("https://example.test/api/food").header("Authorization", "Bearer $token").build())
        .protocol(Protocol.HTTP_1_1).code(401).message("Unauthorized").build()

    @Test fun rotatesBothTokensBeforeRetrying() {
        val store = Store()
        val auth = SessionAuthenticator(store) { token ->
            assertEquals("refresh-old", token)
            SessionTokens("new", "refresh-new")
        }
        assertEquals("Bearer new", auth.authenticate(null, unauthorized())!!.header("Authorization"))
        assertEquals("new", store.access)
        assertEquals("refresh-new", store.refresh)
    }
    @Test fun concurrentUnauthorizedRequestsRefreshOnlyOnce() {
        val store = Store()
        val count = AtomicInteger()
        val auth = SessionAuthenticator(store) { count.incrementAndGet(); SessionTokens("new", "refresh-new") }
        val executor = Executors.newFixedThreadPool(8)
        try {
            val tasks = (1..8).map { executor.submit<String> { auth.authenticate(null, unauthorized())!!.header("Authorization") } }
            tasks.forEach { assertEquals("Bearer new", it.get(5, TimeUnit.SECONDS)) }
            assertEquals(1, count.get())
        } finally { executor.shutdownNow() }
    }
    @Test fun rejectedRefreshClearsSessionButNetworkFailurePreservesIt() {
        val store = Store()
        val offline = SessionAuthenticator(store) { throw IOException("Offline") }
        assertThrows(IOException::class.java) { offline.authenticate(null, unauthorized()) }
        assertEquals("old", store.access)
        assertEquals("refresh-old", store.refresh)
        assertNull(SessionAuthenticator(store) { null }.authenticate(null, unauthorized()))
        assertNull(store.access)
        assertNull(store.refresh)
    }
    @Test fun stopsAfterOneRetryAndSupportsLegacySessions() {
        val store = Store()
        val auth = SessionAuthenticator(store) { fail("Refresh must not run"); null }
        assertNull(auth.authenticate(null, unauthorized().newBuilder().priorResponse(unauthorized()).build()))
        store.refresh = null
        assertNull(auth.authenticate(null, unauthorized()))
    }
    @Test fun malformedRefreshDoesNotOverwriteSession() {
        val store = Store()
        assertThrows(IOException::class.java) {
            SessionAuthenticator(store) { SessionTokens("", "") }.authenticate(null, unauthorized())
        }
        assertEquals("old", store.access)
    }
}
