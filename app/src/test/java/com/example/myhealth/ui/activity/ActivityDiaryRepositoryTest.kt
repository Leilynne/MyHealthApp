package com.example.myhealth.ui.activity

import com.example.myhealth.network.ApiService
import com.example.myhealth.network.SessionScope
import com.example.myhealth.ui.charts.ChartDateRange
import java.io.IOException
import java.time.LocalDate
import java.time.ZoneId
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

class ActivityDiaryRepositoryTest {
    private val range = ChartDateRange(LocalDate.of(2024, 2, 29), LocalDate.of(2024, 3, 1), ZoneId.of("Asia/Yekaterinburg"))
    private val key = ActivityDiarySource.Key("watch", 1)
    private val manual = """{"id":1,"source":"manual","name":"Run","startMs":0,"endMs":3600000,"durationSeconds":3600,"calories":120.5}"""
    private val watch = manual.replace("manual", "watch").replace("120.5", "null")
    private fun page(rows: String, total: Int = 2, page: Int = 1, size: Int = 30) =
        """{"member":[$rows],"totalItems":$total,"page":$page,"itemsPerPage":$size}"""
    private fun api(client: OkHttpClient) = Retrofit.Builder().baseUrl("https://fixture.invalid/")
        .client(client).addConverterFactory(GsonConverterFactory.create()).build().create(ApiService::class.java)
    private fun response(request: okhttp3.Request, body: String, code: Int = 200) = Response.Builder()
        .request(request).protocol(Protocol.HTTP_1_1).code(code).message("fixture").body(body.toResponseBody()).build()
    private fun close(client: OkHttpClient) { client.dispatcher.executorService.shutdown(); client.connectionPool.evictAll() }
    @Test fun calendarPageContractPreservesSourceIdentityAndNullableCalories() = runBlocking {
        val client = OkHttpClient.Builder().addInterceptor {
            val req = it.request()
            assertEquals("A", req.tag(SessionScope::class.java)?.id)
            assertEquals("/api/activity-diary", req.url.encodedPath)
            assertEquals("2024-02-29", req.url.queryParameter("dateFrom"))
            assertEquals("2024-03-01", req.url.queryParameter("dateTo"))
            assertEquals("Asia/Yekaterinburg", req.url.queryParameter("timeZone"))
            assertEquals("1", req.url.queryParameter("page")); assertEquals("30", req.url.queryParameter("itemsPerPage"))
            response(req, page("$manual,$watch"))
        }.build()
        try {
            val result = ActivityDiaryRepository(api(client)) { "A" }.load(range, 1, "A")
            assertEquals(listOf("manual", "watch"), result.items.map { it.key.source })
            assertEquals(listOf(1, 1), result.items.map { it.key.id })
            assertEquals(120.5, result.items.first().calories!!, 0.0)
            assertNull(result.items.last().calories)
            try { (result.items as MutableList).clear(); fail("Mutable result") } catch (_: UnsupportedOperationException) {}
        } finally { close(client) }
    }
    @Test fun validatesMetadataKeysIntervalsAndEnergyWithoutPartialSuccess() = runBlocking {
        var body = "{}"
        val client = OkHttpClient.Builder().addInterceptor { response(it.request(), body) }.build()
        try {
            val repo = ActivityDiaryRepository(api(client)) { "A" }
            for (invalid in listOf("not-json", "{}", page(manual, page = 2), page(manual, size = 100), page(manual, -1),
                page("$manual,$manual"), page(manual.replace("manual", "other")), page(manual.replace("120.5", "-1")),
                page(manual.replace("manual", "watch")), page(manual.replace("3600000", "0")),
                page(manual.replace("\"durationSeconds\":3600", "\"durationSeconds\":0")), page("null"), page("", 1))) {
                body = invalid
                assertTrue("Expected invalid response: $invalid", runCatching { repo.load(range, 1, "A") }.exceptionOrNull() is ActivityDiaryRepository.Failure.InvalidResponse)
            }
            body = page("", 0)
            assertTrue(repo.load(range, 1, "A").items.isEmpty())
            body = page("", 1, 2)
            assertTrue(repo.load(range, 2, "A").items.isEmpty())
        } finally { close(client) }
    }
    @Test fun deleteUsesSourceAndAccepts404AsAlreadyRemoved() = runBlocking {
        var code = 204
        val client = OkHttpClient.Builder().addInterceptor {
            val req = it.request()
            assertEquals("DELETE", req.method); assertEquals("/api/activity-diary/watch/1", req.url.encodedPath)
            assertEquals("A", req.tag(SessionScope::class.java)?.id)
            response(req, "", code)
        }.build()
        try {
            val repo = ActivityDiaryRepository(api(client)) { "A" }
            repo.delete(key, "A"); code = 404; repo.delete(key, "A")
        } finally { close(client) }
    }
    @Test fun classifiesHttpAndNetworkForReadAndDelete() = runBlocking {
        var code = 404
        var offline = false
        val client = OkHttpClient.Builder().addInterceptor {
            if (offline) throw IOException("offline")
            response(it.request(), "{}", code)
        }.build()
        try {
            val repo = ActivityDiaryRepository(api(client)) { "A" }
            for (status in listOf(400, 404, 503)) {
                code = status
                assertEquals(status, (runCatching { repo.load(range, 1, "A") }.exceptionOrNull() as ActivityDiaryRepository.Failure.Http).code)
            }
            assertEquals(503, (runCatching { repo.delete(key, "A") }.exceptionOrNull() as ActivityDiaryRepository.Failure.Http).code)
            offline = true
            assertTrue(runCatching { repo.load(range, 1, "A") }.exceptionOrNull() is ActivityDiaryRepository.Failure.Network)
            assertTrue(runCatching { repo.delete(key, "A") }.exceptionOrNull() is ActivityDiaryRepository.Failure.Network)
        } finally { close(client) }
    }
    @Test fun rejectsSessionChangesBeforeAndAfterEachOperation() = runBlocking {
        var owner = "B"
        var requests = 0
        val client = OkHttpClient.Builder().addInterceptor { requests++; owner = "B"; response(it.request(), page(manual)) }.build()
        try {
            val repo = ActivityDiaryRepository(api(client)) { owner }
            for (write in listOf(false, true)) {
                owner = "B"; val before = requests
                assertTrue(runCatching { if (write) repo.delete(key, "A") else repo.load(range, 1, "A") }.exceptionOrNull() is ActivityDiaryRepository.Failure.SessionChanged)
                assertEquals(before, requests)
                owner = "A"
                assertTrue(runCatching { if (write) repo.delete(key, "A") else repo.load(range, 1, "A") }.exceptionOrNull() is ActivityDiaryRepository.Failure.SessionChanged)
                assertEquals(before + 1, requests)
            }
        } finally { close(client) }
    }
    @Test fun cancellationCancelsGetAndDeleteCalls() = runBlocking {
        for (write in listOf(false, true)) {
            val gate = CountDownLatch(1)
            val started = CompletableDeferred<Unit>()
            val client = OkHttpClient.Builder().addInterceptor {
                started.complete(Unit); check(gate.await(5, TimeUnit.SECONDS)); response(it.request(), page(manual))
            }.build()
            try {
                val repo = ActivityDiaryRepository(api(client)) { "A" }
                val job = async { if (write) repo.delete(key, "A") else repo.load(range, 1, "A") }
                withTimeout(3000) { started.await() }
                job.cancelAndJoin()
                assertTrue(job.isCancelled)
                assertTrue(client.dispatcher.runningCalls().all { it.isCanceled() })
            } finally { gate.countDown(); close(client) }
        }
    }
}
