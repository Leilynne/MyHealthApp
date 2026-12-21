package com.example.myhealth.ui.activity

import com.example.myhealth.network.ApiService
import com.example.myhealth.network.SessionScope
import com.google.gson.JsonParser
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

class ExerciseDetailRepositoryTest {
    private val valid = """{"id":42,"name":"Run","description":"Details","kcalPerHour":121}"""
    private fun api(client: OkHttpClient) = Retrofit.Builder().baseUrl("https://fixture.invalid/")
        .client(client).addConverterFactory(GsonConverterFactory.create()).build().create(ApiService::class.java)
    private fun close(client: OkHttpClient) { client.dispatcher.executorService.shutdown(); client.connectionPool.evictAll() }
    private fun response(request: okhttp3.Request, body: String, code: Int = 200) = Response.Builder()
        .request(request).protocol(Protocol.HTTP_1_1).code(code).message("fixture").body(body.toResponseBody()).build()

    @Test fun preservesScopedGetAndMinutePostContractIncludingEmptySuccess() = runBlocking {
        var status = 201
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            assertEquals("A", request.tag(SessionScope::class.java)?.id)
            if (request.method == "GET") {
                assertEquals("/api/exercise/42", request.url.encodedPath)
                response(request, valid)
            } else {
                assertEquals("/api/exercise-session", request.url.encodedPath)
                assertEquals("application/ld+json", request.body!!.contentType().toString())
                val buffer = okio.Buffer(); request.body!!.writeTo(buffer)
                val json = JsonParser.parseString(buffer.readUtf8()).asJsonObject
                assertEquals(setOf("exerciseId", "duration"), json.keySet())
                assertEquals(42, json.get("exerciseId").asInt)
                assertEquals(65, json.get("duration").asInt)
                response(request, if (status == 204) "" else "{}", status)
            }
        }.build()
        try {
            val repo = ExerciseDetailRepository(api(client)) { "A" }
            assertEquals(ExerciseDetailSource.Exercise(42, "Run", "Details", 121), repo.load(42, "A"))
            repo.save(42, 65, "A"); status = 204; repo.save(42, 65, "A")
        } finally { close(client) }
    }
    @Test fun rejectsInvalidOrMismatchedCardsAndPreservesZeroCalories() = runBlocking {
        var body = valid
        val client = OkHttpClient.Builder().addInterceptor { response(it.request(), body) }.build()
        try {
            val repo = ExerciseDetailRepository(api(client)) { "A" }
            for (invalid in listOf("not-json", "{}", valid.replace("42", "43"), valid.replace("42", "42.5"),
                valid.replace("\"Run\"", "\" \""), valid.replace("121", "-1"), valid.replace("121", "1.5"),
                valid.replace("121", "2147483648"), valid.replace("\"Details\"", "true"),
                """{"id":42,"name":"Run"}""")) {
                body = invalid
                assertTrue("Expected invalid card: $invalid", runCatching { repo.load(42, "A") }.exceptionOrNull() is ExerciseDetailRepository.Failure.InvalidResponse)
            }
            body = valid.replace("121", "0").replace("\"Details\"", "null")
            assertEquals(ExerciseDetailSource.Exercise(42, "Run", "", 0), repo.load(42, "A"))
        } finally { close(client) }
    }
    @Test fun classifiesHttpAndNetworkForBothOperations() = runBlocking {
        var offline = false
        val client = OkHttpClient.Builder().addInterceptor {
            if (offline) throw IOException("offline")
            response(it.request(), "{}", 503)
        }.build()
        try {
            val repo = ExerciseDetailRepository(api(client)) { "A" }
            for (write in listOf(false, true)) {
                offline = false
                val http = runCatching { if (write) repo.save(42, 1, "A") else repo.load(42, "A") }.exceptionOrNull()
                assertEquals(503, (http as ExerciseDetailRepository.Failure.Http).code)
                offline = true
                assertTrue(runCatching { if (write) repo.save(42, 1, "A") else repo.load(42, "A") }.exceptionOrNull() is ExerciseDetailRepository.Failure.Network)
            }
        } finally { close(client) }
    }
    @Test fun rejectsForeignSessionBeforeRequestAndAfterResponseForBothOperations() = runBlocking {
        var owner = "B"
        var requests = 0
        val client = OkHttpClient.Builder().addInterceptor {
            requests++; owner = "B"; response(it.request(), valid)
        }.build()
        try {
            val repo = ExerciseDetailRepository(api(client)) { owner }
            for (write in listOf(false, true)) {
                owner = "B"
                val before = requests
                assertTrue(runCatching { if (write) repo.save(42, 1, "A") else repo.load(42, "A") }.exceptionOrNull() is ExerciseDetailRepository.Failure.SessionChanged)
                assertEquals(before, requests)
                owner = "A"
                assertTrue(runCatching { if (write) repo.save(42, 1, "A") else repo.load(42, "A") }.exceptionOrNull() is ExerciseDetailRepository.Failure.SessionChanged)
                assertEquals(before + 1, requests)
            }
        } finally { close(client) }
    }
    @Test fun cancellationCancelsReadAndWriteRetrofitCalls() = runBlocking {
        for (write in listOf(false, true)) {
            val started = CompletableDeferred<Unit>()
            val gate = CountDownLatch(1)
            val client = OkHttpClient.Builder().addInterceptor {
                started.complete(Unit); check(gate.await(5, TimeUnit.SECONDS)); response(it.request(), valid)
            }.build()
            try {
                val repo = ExerciseDetailRepository(api(client)) { "A" }
                val job = async { if (write) repo.save(42, 1, "A") else repo.load(42, "A") }
                withTimeout(3000) { started.await() }
                job.cancelAndJoin()
                assertTrue(job.isCancelled)
                assertTrue(client.dispatcher.runningCalls().all { it.isCanceled() })
            } finally { gate.countDown(); close(client) }
        }
    }
}
