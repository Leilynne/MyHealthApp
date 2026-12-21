package com.example.myhealth.ui.login

import com.example.myhealth.network.ApiService
import com.example.myhealth.network.SessionHeaderInterceptor
import com.example.myhealth.network.SessionStore
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

class LoginRepositoryTest {
    private fun api(client: OkHttpClient) = Retrofit.Builder().baseUrl("https://fixture.invalid/").client(client)
        .addConverterFactory(GsonConverterFactory.create()).build().create(ApiService::class.java)
    private fun response(r: okhttp3.Request, json: String, code: Int = 200) = Response.Builder().request(r)
        .protocol(Protocol.HTTP_1_1).code(code).message("fixture").body(json.toResponseBody()).build()
    private fun close(client: OkHttpClient) { client.dispatcher.executorService.shutdown(); client.connectionPool.evictAll() }
    @Test fun loginIsPublicAndKeepsFieldsAndPasswordUnchanged() = runBlocking {
        val store = object : SessionStore {
            override fun accessToken() = "other-access"
            override fun refreshToken() = "other-refresh"
            override fun save(access: String, refresh: String) { fail("No session writes from repository") }
            override fun clear() { fail("No session writes from repository") }
        }
        val client = OkHttpClient.Builder().addInterceptor(SessionHeaderInterceptor(store, "https://fixture.invalid/"))
            .addInterceptor {
                val r = it.request(); assertEquals("POST", r.method); assertEquals("/api/login", r.url.encodedPath)
                assertNull(r.header("Authorization")); assertEquals("application/ld+json", r.body!!.contentType().toString())
                val buffer = okio.Buffer(); r.body!!.writeTo(buffer)
                val json = com.google.gson.JsonParser.parseString(buffer.readUtf8()).asJsonObject
                assertEquals(setOf("email", "password"), json.keySet()); assertEquals("fixture@example.com", json.get("email").asString)
                assertEquals("  Fixture-password  ", json.get("password").asString)
                response(r, """{"token":"opaque-access","refreshToken":"opaque-refresh"}""")
            }.build()
        try {
            val result = LoginRepository(api(client)).authenticate("fixture@example.com", "  Fixture-password  ")
            assertEquals("opaque-access", result.access); assertEquals("opaque-refresh", result.refresh)
            assertFalse(result.toString().contains("opaque-access"))
        } finally { close(client) }
    }
    @Test fun absentRefreshTokenRetainsLegacyAccessOnlyLogin() = runBlocking {
        var json = """{"token":"opaque-access"}"""
        val client = OkHttpClient.Builder().addInterceptor { response(it.request(), json) }.build()
        try {
            val repo = LoginRepository(api(client))
            assertNull(repo.authenticate("fixture@example.com", "pw").refresh)
            json = """{"token":"opaque-access","refreshToken":null}"""; assertNull(repo.authenticate("fixture@example.com", "pw").refresh)
            json = """{"token":"opaque-access","refreshToken":""}"""; assertEquals("", repo.authenticate("fixture@example.com", "pw").refresh)
        } finally { close(client) }
    }
    @Test fun malformedOrIncompleteTokenResponseNeverAuthenticates() = runBlocking {
        var json = "{}"
        val client = OkHttpClient.Builder().addInterceptor { response(it.request(), json) }.build()
        try {
            val repo = LoginRepository(api(client))
            for (body in listOf("{}", "not-json", "[]", """{"token":null}""", """{"token":123}""", """{"token":" "}""",
                """{"token":"two parts"}""", """{"token":"opaque","refreshToken":4}""")) {
                json = body
                assertTrue(runCatching { repo.authenticate("fixture@example.com", "pw") }.exceptionOrNull() is LoginRepository.Failure.InvalidResponse)
            }
        } finally { close(client) }
    }
    @Test fun httpNetworkAndMissingBodyRemainDistinct() = runBlocking {
        var code = 401; var offline = false
        val client = OkHttpClient.Builder().addInterceptor { if (offline) throw IOException("offline"); response(it.request(), "", code) }.build()
        try {
            val repo = LoginRepository(api(client))
            for (status in listOf(400, 401, 403, 429, 503)) {
                code = status; assertEquals(status, (runCatching { repo.authenticate("fixture@example.com", "pw") }.exceptionOrNull() as LoginRepository.Failure.Http).code)
            }
            code = 204; assertTrue(runCatching { repo.authenticate("fixture@example.com", "pw") }.exceptionOrNull() is LoginRepository.Failure.InvalidResponse)
            offline = true; assertTrue(runCatching { repo.authenticate("fixture@example.com", "pw") }.exceptionOrNull() is LoginRepository.Failure.Network)
        } finally { close(client) }
    }
    @Test fun cancellationCancelsLoginCall() = runBlocking {
        val gate = CountDownLatch(1); val started = CompletableDeferred<Unit>()
        val client = OkHttpClient.Builder().addInterceptor { started.complete(Unit); check(gate.await(5, TimeUnit.SECONDS)); response(it.request(), "{}") }.build()
        try {
            val job = async { LoginRepository(api(client)).authenticate("fixture@example.com", "pw") }
            withTimeout(3000) { started.await() }; job.cancelAndJoin()
            assertTrue(client.dispatcher.runningCalls().all { it.isCanceled() })
        } finally { gate.countDown(); close(client) }
    }
}
