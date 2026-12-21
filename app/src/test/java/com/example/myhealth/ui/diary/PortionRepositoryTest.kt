package com.example.myhealth.ui.diary

import com.example.myhealth.network.ApiService
import com.example.myhealth.network.SessionScope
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

class PortionRepositoryTest {
    private val body = AddFoodIntakeRequest("dinner", 42, 150, "2026-12-18")
    private fun api(client: OkHttpClient) = Retrofit.Builder().baseUrl("https://fixture.invalid/")
        .client(client).addConverterFactory(GsonConverterFactory.create()).build().create(ApiService::class.java)
    @Test fun preservesFoodAndWriteContractIncludingEmptySuccess() = runBlocking {
        var writeStatus = 201
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            assertEquals("A", request.tag(SessionScope::class.java)?.id)
            val json = if (request.method == "GET") {
                assertEquals("/api/food/42", request.url.encodedPath)
                """{"id":42,"name":"Rice","calories":123,"proteins":2.5,"fats":1,"carbohydrates":10.25}"""
            } else {
                assertEquals("/api/food-intake", request.url.encodedPath)
                assertEquals("application/ld+json", request.body!!.contentType().toString())
                val buffer = okio.Buffer(); request.body!!.writeTo(buffer)
                val data = com.google.gson.JsonParser.parseString(buffer.readUtf8()).asJsonObject
                assertEquals("dinner", data.get("type").asString)
                assertEquals("2026-12-18", data.get("date").asString)
                assertEquals(150, data.get("amount").asInt)
                assertEquals(42, data.get("foodId").asInt)
                ""
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(if (request.method == "GET") 200 else writeStatus).message("OK").body(json.toResponseBody()).build()
        }.build()
        try {
            val repo = PortionRepository(api(client))
            assertEquals(2.5, repo.food(42, "A").proteins, 0.0)
            repo.save(body, "A")
            writeStatus = 204; repo.save(body, "A")
        } finally { client.dispatcher.executorService.shutdown(); client.connectionPool.evictAll() }
    }
    @Test fun classifiesHttpNetworkAndInvalidFoodResponses() = runBlocking {
        var status = 503
        var json = "{}"
        var offline = false
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            if (offline) throw IOException("offline")
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(status).message("fixture")
                .body(json.toResponseBody()).build()
        }.build()
        try {
            val repo = PortionRepository(api(client))
            assertEquals(503, (runCatching { repo.save(body, "A") }.exceptionOrNull() as PortionRepository.Failure.Http).code)
            assertTrue(runCatching { repo.food(42, "A") }.exceptionOrNull() is PortionRepository.Failure.Http)
            offline = true
            assertTrue(runCatching { repo.save(body, "A") }.exceptionOrNull() is PortionRepository.Failure.Network)
            offline = false; status = 200
            for (invalid in listOf("not-json", "{}", """{"id":43,"name":"Rice"}""",
                """{"id":42,"name":null}""", """{"id":42,"name":"Rice","proteins":-1}""")) {
                json = invalid
                assertTrue(invalid, runCatching { repo.food(42, "A") }.exceptionOrNull() is PortionRepository.Failure.InvalidResponse)
            }
            status = 204; json = ""
            assertTrue(runCatching { repo.food(42, "A") }.exceptionOrNull() is PortionRepository.Failure.InvalidResponse)
        } finally { client.dispatcher.executorService.shutdown(); client.connectionPool.evictAll() }
    }
    @Test fun cancellationCancelsBothReadAndWrite() = runBlocking {
        for (write in listOf(false, true)) {
            val started = CompletableDeferred<Unit>()
            val gate = CountDownLatch(1)
            val client = OkHttpClient.Builder().addInterceptor { chain ->
                started.complete(Unit); check(gate.await(5, TimeUnit.SECONDS))
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                    .body("{}".toResponseBody()).build()
            }.build()
            try {
                val repo = PortionRepository(api(client))
                val job = async { if (write) repo.save(body, "A") else repo.food(42, "A") }
                withTimeout(3000) { started.await() }
                job.cancelAndJoin()
                assertTrue(job.isCancelled)
                assertTrue(client.dispatcher.runningCalls().all { it.isCanceled() })
            } finally { gate.countDown(); client.dispatcher.executorService.shutdown(); client.connectionPool.evictAll() }
        }
    }
}
