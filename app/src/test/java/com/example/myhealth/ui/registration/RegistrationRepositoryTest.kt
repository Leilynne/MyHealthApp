package com.example.myhealth.ui.registration

import com.example.myhealth.models.RegisterRequest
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

class RegistrationRepositoryTest {
    private val request = RegisterRequest("fixture@example.com", "Fixture User", 180, 72.55, "2000-02-29", "  Fixture-password  ")
    private fun api(client: OkHttpClient) = Retrofit.Builder().baseUrl("https://fixture.invalid/").client(client)
        .addConverterFactory(GsonConverterFactory.create()).build().create(ApiService::class.java)
    private fun response(r: okhttp3.Request, json: String, code: Int = 201) = Response.Builder().request(r)
        .protocol(Protocol.HTTP_1_1).code(code).message("fixture").body(json.toResponseBody()).build()
    private fun close(client: OkHttpClient) { client.dispatcher.executorService.shutdown(); client.connectionPool.evictAll() }
    @Test fun publicRegistrationPreservesFieldsFractionalWeightIsoDateAndPassword() = runBlocking {
        val store = object : SessionStore {
            override fun accessToken() = "other-access"
            override fun refreshToken() = "other-refresh"
            override fun save(access: String, refresh: String) { fail() }
            override fun clear() { fail() }
        }
        val client = OkHttpClient.Builder().addInterceptor(SessionHeaderInterceptor(store, "https://fixture.invalid/"))
            .addInterceptor {
                val r = it.request(); assertEquals("POST", r.method); assertEquals("/api/register", r.url.encodedPath)
                assertNull(r.header("Authorization")); assertEquals("application/ld+json", r.body!!.contentType().toString())
                val buffer = okio.Buffer(); r.body!!.writeTo(buffer)
                val body = com.google.gson.JsonParser.parseString(buffer.readUtf8()).asJsonObject
                assertEquals(setOf("email", "name", "height", "targetWeight", "dateOfBirth", "password"), body.keySet())
                assertEquals(request.email, body.get("email").asString); assertEquals(request.name, body.get("name").asString)
                assertEquals(180, body.get("height").asInt); assertEquals(72.55, body.get("targetWeight").asDouble, 0.0)
                assertEquals("2000-02-29", body.get("dateOfBirth").asString); assertEquals(request.password, body.get("password").asString)
                response(r, """{"token":"opaque-access","refreshToken":"opaque-refresh"}""")
            }.build()
        try {
            val result = RegistrationRepository(api(client)).create(request)
            assertEquals("opaque-access", result.access); assertEquals("opaque-refresh", result.refresh)
            assertFalse(request.toString().contains(request.password)); assertFalse(result.toString().contains(result.access))
        } finally { close(client) }
    }
    @Test fun malformedSuccessfulResponseDoesNotYieldCredentials() = runBlocking {
        var json = "{}"
        val client = OkHttpClient.Builder().addInterceptor { response(it.request(), json) }.build()
        try {
            val repo = RegistrationRepository(api(client))
            for (body in listOf("{}", "bad-json", "[]", """{"token":null}""", """{"token":1}""", """{"token":" "}""", """{"token":"access","refreshToken":false}""")) {
                json = body; assertTrue(runCatching { repo.create(request) }.exceptionOrNull() is RegistrationRepository.Failure.InvalidResponse)
            }
        } finally { close(client) }
    }
    @Test fun accessOnlyResponseKeepsLegacyContract() = runBlocking {
        val client = OkHttpClient.Builder().addInterceptor { response(it.request(), """{"token":"access"}""") }.build()
        try { assertNull(RegistrationRepository(api(client)).create(request).refresh) } finally { close(client) }
    }
    @Test fun httpNetworkAndMissingBodyRemainDistinct() = runBlocking {
        var code = 409; var offline = false
        val client = OkHttpClient.Builder().addInterceptor { if (offline) throw IOException("offline"); response(it.request(), "", code) }.build()
        try {
            val repo = RegistrationRepository(api(client))
            for (status in listOf(400, 409, 422, 429, 503)) { code = status; assertEquals(status, (runCatching { repo.create(request) }.exceptionOrNull() as RegistrationRepository.Failure.Http).code) }
            code = 204; assertTrue(runCatching { repo.create(request) }.exceptionOrNull() is RegistrationRepository.Failure.InvalidResponse)
            offline = true; assertTrue(runCatching { repo.create(request) }.exceptionOrNull() is RegistrationRepository.Failure.Network)
        } finally { close(client) }
    }
    @Test fun cancellingRegistrationCancelsCall() = runBlocking {
        val gate = CountDownLatch(1); val started = CompletableDeferred<Unit>()
        val client = OkHttpClient.Builder().addInterceptor { started.complete(Unit); check(gate.await(5, TimeUnit.SECONDS)); response(it.request(), "{}") }.build()
        try {
            val job = async { RegistrationRepository(api(client)).create(request) }
            withTimeout(3000) { started.await() }; job.cancelAndJoin(); assertTrue(client.dispatcher.runningCalls().all { it.isCanceled() })
        } finally { gate.countDown(); close(client) }
    }
}
