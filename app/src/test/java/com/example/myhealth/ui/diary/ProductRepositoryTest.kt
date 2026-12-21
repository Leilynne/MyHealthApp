package com.example.myhealth.ui.diary

import com.example.myhealth.models.FoodRequest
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

class ProductRepositoryTest {
    private val request = FoodRequest("Rice", "", 2.5, 0.0, 10.25, 123, 31, 3)
    private fun api(client: OkHttpClient) = Retrofit.Builder().baseUrl("https://fixture.invalid/")
        .client(client).addConverterFactory(GsonConverterFactory.create()).build().create(ApiService::class.java)
    @Test fun optionsAndCreationPreserveWireContractAndSessionTag() = runBlocking {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val req = chain.request()
            assertEquals("A", req.tag(SessionScope::class.java)?.id)
            val body = if (req.method == "GET") {
                assertEquals("/api/brand", req.url.encodedPath)
                assertEquals("1", req.url.queryParameter("page"))
                assertEquals("30", req.url.queryParameter("itemsPerPage"))
                """{"totalItems":1,"member":[{"id":31,"name":"Brand"}]}"""
            } else {
                assertEquals("/api/food", req.url.encodedPath)
                assertEquals("application/ld+json", req.body!!.contentType().toString())
                val buffer = okio.Buffer(); req.body!!.writeTo(buffer)
                val json = com.google.gson.JsonParser.parseString(buffer.readUtf8()).asJsonObject
                assertEquals(31, json.get("brandId").asInt)
                assertEquals(2.5, json.get("proteins").asDouble, 0.0)
                """{"id":42}"""
            }
            Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(200).message("OK").body(body.toResponseBody()).build()
        }.build()
        try {
            val repo = ProductRepository(api(client))
            assertEquals(ProductSource.Option(31, "Brand"), repo.initialOption(ProductSource.Kind.BRAND, "A"))
            assertEquals(42, repo.create(request, "A"))
        } finally { client.dispatcher.executorService.shutdown(); client.connectionPool.evictAll() }
    }

    @Test fun classifiesHttpNetworkMalformedAndMissingResults() = runBlocking {
        var status = 503
        var body = "{}"
        var offline = false
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            if (offline) throw IOException("offline")
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(status).message("fixture")
                .body(body.toResponseBody()).build()
        }.build()
        try {
            val repo = ProductRepository(api(client))
            assertEquals(503, (runCatching { repo.create(request, "A") }.exceptionOrNull() as ProductRepository.Failure.Http).code)
            offline = true
            assertTrue(runCatching { repo.create(request, "A") }.exceptionOrNull() is ProductRepository.Failure.Network)
            offline = false; status = 200
            for (invalid in listOf("not-json", "{}", "{\"id\":0}")) {
                body = invalid
                assertTrue(runCatching { repo.create(request, "A") }.exceptionOrNull() is ProductRepository.Failure.InvalidResponse)
            }
            for (invalid in listOf("{}", "{\"totalItems\":0,\"member\":[]}", "{\"totalItems\":1,\"member\":[null]}")) {
                body = invalid
                assertTrue(runCatching { repo.initialOption(ProductSource.Kind.CATEGORY, "A") }.exceptionOrNull() is ProductRepository.Failure.InvalidResponse)
            }
            status = 204; body = ""
            assertTrue(runCatching { repo.create(request, "A") }.exceptionOrNull() is ProductRepository.Failure.InvalidResponse)
        } finally { client.dispatcher.executorService.shutdown(); client.connectionPool.evictAll() }
    }

    @Test fun cancellationCancelsRetrofitPost() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val gate = CountDownLatch(1)
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            started.complete(Unit)
            check(gate.await(5, TimeUnit.SECONDS))
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body("{\"id\":42}".toResponseBody()).build()
        }.build()
        try {
            val saving = async { ProductRepository(api(client)).create(request, "A") }
            withTimeout(3000) { started.await() }
            saving.cancelAndJoin()
            assertTrue(saving.isCancelled)
            assertTrue(client.dispatcher.runningCalls().all { it.isCanceled() })
        } finally { gate.countDown(); client.dispatcher.executorService.shutdown(); client.connectionPool.evictAll() }
    }
}
