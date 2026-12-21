package com.example.myhealth.ui.profile

import com.example.myhealth.network.ApiService
import com.example.myhealth.network.SessionScope
import java.io.IOException
import java.time.LocalDate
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

class ProfileRepositoryTest {
    private val profile = """{"name":"Fixture","email":"fixture@example.com","dateOfBirth":"2000-02-29","height":180,"targetWeight":72.5}"""
    private fun api(client: OkHttpClient) = Retrofit.Builder().baseUrl("https://fixture.invalid/").client(client)
        .addConverterFactory(GsonConverterFactory.create()).build().create(ApiService::class.java)
    private fun response(request: okhttp3.Request, json: String, code: Int = 200) = Response.Builder().request(request)
        .protocol(Protocol.HTTP_1_1).code(code).message("fixture").body(json.toResponseBody()).build()
    private fun close(client: OkHttpClient) { client.dispatcher.executorService.shutdown(); client.connectionPool.evictAll() }
    @Test fun currentProfileUsesSessionScopeAndPreservesFractionalTargetAndCalendarDate() = runBlocking {
        val client = OkHttpClient.Builder().addInterceptor {
            val r = it.request(); assertEquals("GET", r.method); assertEquals("/api/user/current", r.url.encodedPath)
            assertEquals("A", r.tag(SessionScope::class.java)?.id); assertTrue(r.url.queryParameterNames.isEmpty())
            response(r, profile)
        }.build()
        try {
            assertEquals(ProfileSource.Profile("Fixture", "fixture@example.com", LocalDate.of(2000, 2, 29), 180, 72.5), ProfileRepository(api(client)) { "A" }.load("A"))
        } finally { close(client) }
    }
    @Test fun missingHistoricalBirthDateAndBlankTextKeepDisplayFallbacksAndZeros() = runBlocking {
        var body = profile
        val client = OkHttpClient.Builder().addInterceptor { response(it.request(), body) }.build()
        try {
            val repo = ProfileRepository(api(client)) { "A" }
            for (date in listOf("null", "\"\"", "\"bad-date\"")) {
                body = profile.replace("\"2000-02-29\"", date).replace("\"Fixture\"", "null").replace("180", "0").replace("72.5", "0")
                val result = repo.load("A"); assertNull(result.birthDate); assertNull(result.name)
                assertEquals(0, result.height); assertEquals(0.0, result.targetWeight, 0.0)
            }
            body = profile.replace("\"dateOfBirth\":\"2000-02-29\",", "")
            assertNull(repo.load("A").birthDate)
        } finally { close(client) }
    }
    @Test fun malformedPartialAndNonNumericProfilesCannotBecomeSuccess() = runBlocking {
        var body = "{}"
        val client = OkHttpClient.Builder().addInterceptor { response(it.request(), body) }.build()
        try {
            val repo = ProfileRepository(api(client)) { "A" }
            for (json in listOf("{}", "not-json", "[]", profile.replace("180", "180.5"), profile.replace("180", "-1"),
                profile.replace("72.5", "-1"), profile.replace("72.5", "1e999"), profile.replace("72.5", "\"72.5\""),
                profile.replace("\"Fixture\"", "10"), profile.replace("\"2000-02-29\"", "25"), profile.replace("\"email\"", "\"missing\""))) {
                body = json
                assertTrue(json, runCatching { repo.load("A") }.exceptionOrNull() is ProfileRepository.Failure.InvalidResponse)
            }
        } finally { close(client) }
    }
    @Test fun httpNetworkAndMissingBodyRemainDistinct() = runBlocking {
        var code = 401; var offline = false
        val client = OkHttpClient.Builder().addInterceptor { if (offline) throw IOException("offline"); response(it.request(), "", code) }.build()
        try {
            val repo = ProfileRepository(api(client)) { "A" }
            assertEquals(401, (runCatching { repo.load("A") }.exceptionOrNull() as ProfileRepository.Failure.Http).code)
            code = 204; assertTrue(runCatching { repo.load("A") }.exceptionOrNull() is ProfileRepository.Failure.InvalidResponse)
            offline = true; assertTrue(runCatching { repo.load("A") }.exceptionOrNull() is ProfileRepository.Failure.Network)
        } finally { close(client) }
    }
    @Test fun ownerIsCheckedBeforeAndAfterTheHttpCall() = runBlocking {
        var owner = "B"; var calls = 0
        val client = OkHttpClient.Builder().addInterceptor { calls++; owner = "B"; response(it.request(), profile) }.build()
        try {
            val repo = ProfileRepository(api(client)) { owner }
            assertTrue(runCatching { repo.load("A") }.exceptionOrNull() is ProfileRepository.Failure.SessionChanged); assertEquals(0, calls)
            owner = "A"; assertTrue(runCatching { repo.load("A") }.exceptionOrNull() is ProfileRepository.Failure.SessionChanged); assertEquals(1, calls)
        } finally { close(client) }
    }
    @Test fun cancellingTheReaderCancelsRetrofit() = runBlocking {
        val gate = CountDownLatch(1); val started = CompletableDeferred<Unit>()
        val client = OkHttpClient.Builder().addInterceptor { started.complete(Unit); check(gate.await(5, TimeUnit.SECONDS)); response(it.request(), profile) }.build()
        try {
            val repo = ProfileRepository(api(client)) { "A" }; val job = async { repo.load("A") }
            withTimeout(3000) { started.await() }; job.cancelAndJoin()
            assertTrue(client.dispatcher.runningCalls().all { it.isCanceled() })
        } finally { gate.countDown(); close(client) }
    }
}
