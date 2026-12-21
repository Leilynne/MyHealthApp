package com.example.myhealth.ui.notification

import com.example.myhealth.network.ApiService
import com.example.myhealth.network.SessionHeaderInterceptor
import com.example.myhealth.network.SessionAuthenticator
import com.example.myhealth.network.SessionStore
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

class MedicationEntryRepositoryTest {
    private val medicineId = 12
    private fun api(client: OkHttpClient) = Retrofit.Builder().baseUrl("https://fixture.invalid/")
        .client(client).addConverterFactory(GsonConverterFactory.create()).build().create(ApiService::class.java)
    private fun close(client: OkHttpClient) { client.dispatcher.executorService.shutdown(); client.connectionPool.evictAll() }

    @Test fun preservesPostBodyContentTypeAndSessionTag() = runBlocking {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            assertEquals("POST", request.method)
            assertEquals("/api/medication-schedule", request.url.encodedPath)
            assertEquals("A", request.tag(SessionScope::class.java)?.id)
            assertEquals("application/ld+json", request.body!!.contentType().toString())
            val buffer = okio.Buffer(); request.body!!.writeTo(buffer)
            val json = JsonParser.parseString(buffer.readUtf8()).asJsonObject
            assertEquals(setOf("timeOfDay", "medicineId"), json.keySet())
            assertEquals("evening", json.get("timeOfDay").asString)
            assertEquals(12, json.get("medicineId").asInt)
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(201).message("Created")
                .body("{\"medicationScheduleId\":42,\"medicineId\":12,\"timeOfDay\":\"evening\"}".toResponseBody()).build()
        }.build()
        try { assertEquals(42, MedicationEntryRepository(api(client)) { "A" }.save(medicineId, "evening", "A")) }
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
            val repo = MedicationEntryRepository(api(client)) { "A" }
            assertEquals(422, (runCatching { repo.save(medicineId, "evening", "A") }.exceptionOrNull() as MedicationEntryRepository.Failure.Http).code)
            offline = true
            assertTrue(runCatching { repo.save(medicineId, "evening", "A") }.exceptionOrNull() is MedicationEntryRepository.Failure.Network)
            offline = false; status = 201
            for (invalid in listOf("not-json", "{}", "{\"id\":0}", "{\"id\":-1}", "{\"medicationScheduleId\":1.2,\"medicineId\":12,\"timeOfDay\":\"evening\"}", "{\"medicationScheduleId\":2,\"medicineId\":13,\"timeOfDay\":\"evening\"}", "{\"medicationScheduleId\":2,\"medicineId\":12,\"timeOfDay\":\"morning\"}")) {
                body = invalid
                assertTrue(runCatching { repo.save(medicineId, "evening", "A") }.exceptionOrNull() is MedicationEntryRepository.Failure.InvalidResponse)
            }
            status = 204; body = ""
            assertTrue(runCatching { repo.save(medicineId, "evening", "A") }.exceptionOrNull() is MedicationEntryRepository.Failure.InvalidResponse)
        } finally { close(client) }
    }
    @Test fun refusesForeignSessionBeforePostAndAfterResponse() = runBlocking {
        var owner = "B"
        var requests = 0
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            requests++; owner = "B"
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(201).message("Created")
                .body("{\"medicationScheduleId\":42,\"medicineId\":12,\"timeOfDay\":\"evening\"}".toResponseBody()).build()
        }.build()
        try {
            val repo = MedicationEntryRepository(api(client)) { owner }
            assertTrue(runCatching { repo.save(medicineId, "evening", "A") }.exceptionOrNull() is MedicationEntryRepository.Failure.SessionChanged)
            assertEquals(0, requests)
            owner = "A"
            assertTrue(runCatching { repo.save(medicineId, "evening", "A") }.exceptionOrNull() is MedicationEntryRepository.Failure.SessionChanged)
            assertEquals(1, requests)
        } finally { close(client) }
    }
    @Test fun rejectsInvalidArgumentsWithoutHttp() = runBlocking {
        val client = OkHttpClient.Builder().addInterceptor { error("No request expected") }.build()
        try {
            val repository = MedicationEntryRepository(api(client)) { "A" }
            for ((id, slot, owner) in listOf(Triple(0, "morning", "A"), Triple(1, "lunch", "A"), Triple(1, "evening", ""))) {
                assertTrue(runCatching { repository.save(id, slot, owner) }.exceptionOrNull() is IllegalArgumentException)
            }
        } finally { close(client) }
    }
    @Test fun cancellationCancelsRetrofitPost() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val gate = CountDownLatch(1)
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            started.complete(Unit)
            check(gate.await(5, TimeUnit.SECONDS))
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(201).message("Created")
                .body("{\"medicationScheduleId\":42,\"medicineId\":12,\"timeOfDay\":\"evening\"}".toResponseBody()).build()
        }.build()
        try {
            val job = async { MedicationEntryRepository(api(client)) { "A" }.save(medicineId, "evening", "A") }
            withTimeout(3000) { started.await() }
            job.cancelAndJoin()
            assertTrue(job.isCancelled)
            assertTrue(client.dispatcher.runningCalls().all { it.isCanceled() })
        } finally { gate.countDown(); close(client) }
    }

    private class Store : SessionStore {
        var owner = "A"
        var token = "first-token"
        override fun sessionId() = owner
        override fun accessToken() = token
        override fun refreshToken() = "refresh"
        override fun save(access: String, refresh: String) { token = access }
        override fun clear() { owner = "" }
    }
    @Test fun postUsesRotatedTokenForSameOwner(): Unit = runBlocking {
        val store = Store()
        val client = OkHttpClient.Builder().addInterceptor(SessionHeaderInterceptor(store, "https://fixture.invalid/"))
            .addInterceptor { chain ->
                val request = chain.request()
                assertEquals("Bearer ${store.token}", request.header("Authorization"))
                assertEquals("A", request.tag(SessionScope::class.java)?.id)
                Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(201).message("Created")
                    .body("""{"medicationScheduleId":42,"medicineId":12,"timeOfDay":"evening"}""".toResponseBody()).build()
            }.build()
        try {
            val repo = MedicationEntryRepository(api(client)) { store.sessionId() }
            assertEquals(42, repo.save(12, "evening", "A"))
            store.token = "rotated-token"
            assertEquals(42, repo.save(12, "evening", "A"))
        } finally { close(client) }
    }
    @Test fun queuedPostAndAuthenticationRetryCannotUseNewAccount(): Unit = runBlocking {
        val store = Store()
        var reachedNetwork = false
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            store.owner = "B"; store.token = "B-token"; chain.proceed(chain.request())
        }.addInterceptor(SessionHeaderInterceptor(store, "https://fixture.invalid/"))
            .addInterceptor { chain ->
                reachedNetwork = true
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(201).message("Created")
                    .body("{}".toResponseBody()).build()
            }.build()
        try {
            val repo = MedicationEntryRepository(api(client)) { store.sessionId() }
            assertTrue(runCatching { repo.save(12, "evening", "A") }.exceptionOrNull() is MedicationEntryRepository.Failure.SessionChanged)
            assertFalse(reachedNetwork)
            val request = okhttp3.Request.Builder().url("https://fixture.invalid/api/medication-schedule")
                .header("Authorization", "Bearer first-token").tag(SessionScope::class.java, SessionScope("A")).build()
            val response = Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(401).message("expired").build()
            assertNull(SessionAuthenticator(store) { error("Must not refresh another account") }.authenticate(null, response))
        } finally { close(client) }
    }
}
