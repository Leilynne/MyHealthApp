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

class ExerciseCreationRepositoryTest {
    private val draft = ExerciseDraft("Run", "Details", 120)
    private fun api(client: OkHttpClient) = Retrofit.Builder().baseUrl("https://fixture.invalid/")
        .client(client).addConverterFactory(GsonConverterFactory.create()).build().create(ApiService::class.java)
    private fun close(client: OkHttpClient) { client.dispatcher.executorService.shutdown(); client.connectionPool.evictAll() }

    @Test fun preservesPostBodyContentTypeAndSessionTag() = runBlocking {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            assertEquals("POST", request.method)
            assertEquals("/api/exercise", request.url.encodedPath)
            assertEquals("A", request.tag(SessionScope::class.java)?.id)
            assertEquals("application/ld+json", request.body!!.contentType().toString())
            val buffer = okio.Buffer(); request.body!!.writeTo(buffer)
            val json = JsonParser.parseString(buffer.readUtf8()).asJsonObject
            assertEquals(setOf("name", "description", "kcalPerHour"), json.keySet())
            assertEquals("Run", json.get("name").asString)
            assertEquals("Details", json.get("description").asString)
            assertEquals(120, json.get("kcalPerHour").asInt)
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(201).message("Created")
                .body("{\"id\":42}".toResponseBody()).build()
        }.build()
        try { assertEquals(42, ExerciseCreationRepository(api(client)) { "A" }.create(draft, "A")) }
        finally { close(client) }
    }
    @Test fun classifiesHttpNetworkMalformedAndMissingResults() = runBlocking {
        var status = 422
        var body = "{}"
        var offline = false
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            if (offline) throw IOException("offline")
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(status).message("fixture")
                .body(body.toResponseBody()).build()
        }.build()
        try {
            val repo = ExerciseCreationRepository(api(client)) { "A" }
            assertEquals(422, (runCatching { repo.create(draft, "A") }.exceptionOrNull() as ExerciseCreationRepository.Failure.Http).code)
            offline = true
            assertTrue(runCatching { repo.create(draft, "A") }.exceptionOrNull() is ExerciseCreationRepository.Failure.Network)
            offline = false; status = 201
            for (invalid in listOf("not-json", "{}", "{\"id\":0}", "{\"id\":-1}")) {
                body = invalid
                assertTrue(runCatching { repo.create(draft, "A") }.exceptionOrNull() is ExerciseCreationRepository.Failure.InvalidResponse)
            }
            status = 204; body = ""
            assertTrue(runCatching { repo.create(draft, "A") }.exceptionOrNull() is ExerciseCreationRepository.Failure.InvalidResponse)
        } finally { close(client) }
    }
    @Test fun refusesForeignSessionBeforePostAndAfterResponse() = runBlocking {
        var owner = "B"
        var requests = 0
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            requests++; owner = "B"
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(201).message("Created")
                .body("{\"id\":42}".toResponseBody()).build()
        }.build()
        try {
            val repo = ExerciseCreationRepository(api(client)) { owner }
            assertTrue(runCatching { repo.create(draft, "A") }.exceptionOrNull() is ExerciseCreationRepository.Failure.SessionChanged)
            assertEquals(0, requests)
            owner = "A"
            assertTrue(runCatching { repo.create(draft, "A") }.exceptionOrNull() is ExerciseCreationRepository.Failure.SessionChanged)
            assertEquals(1, requests)
        } finally { close(client) }
    }
    @Test fun cancellationCancelsRetrofitPost() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val gate = CountDownLatch(1)
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            started.complete(Unit)
            check(gate.await(5, TimeUnit.SECONDS))
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(201).message("Created")
                .body("{\"id\":42}".toResponseBody()).build()
        }.build()
        try {
            val job = async { ExerciseCreationRepository(api(client)) { "A" }.create(draft, "A") }
            withTimeout(3000) { started.await() }
            job.cancelAndJoin()
            assertTrue(job.isCancelled)
            assertTrue(client.dispatcher.runningCalls().all { it.isCanceled() })
        } finally { gate.countDown(); close(client) }
    }
}
