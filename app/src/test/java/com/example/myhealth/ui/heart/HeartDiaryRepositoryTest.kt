package com.example.myhealth.ui.heart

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

class HeartDiaryRepositoryTest {
    private val range = ChartDateRange(LocalDate.of(2024, 2, 29), LocalDate.of(2024, 3, 1), ZoneId.of("Asia/Yekaterinburg"))
    private val row = """{"id":1,"arm":"right","heartbeat":72,"systola":120,"diastola":80,"datetime":"2024-02-29T23:30:00Z"}"""
    private fun page(rows: String = row, total: Int = 1) = """{"member":[$rows],"totalItems":$total}"""
    private fun api(client: OkHttpClient) = Retrofit.Builder().baseUrl("https://fixture.invalid/").client(client)
        .addConverterFactory(GsonConverterFactory.create()).build().create(ApiService::class.java)
    private fun response(req: okhttp3.Request, body: String, code: Int = 200) = Response.Builder().request(req)
        .protocol(Protocol.HTTP_1_1).code(code).message("fixture").body(body.toResponseBody()).build()
    private fun close(client: OkHttpClient) { client.dispatcher.executorService.shutdown(); client.connectionPool.evictAll() }
    @Test fun preservesInstantFiltersPaginationSessionAndMeasurements() = runBlocking {
        val client = OkHttpClient.Builder().addInterceptor {
            val req = it.request()
            assertEquals("/api/heart-parameters", req.url.encodedPath)
            assertEquals("A", req.tag(SessionScope::class.java)?.id)
            assertEquals(range.datetimeFrom(), req.url.queryParameter("datetimeFrom"))
            assertEquals(range.datetimeTo(), req.url.queryParameter("datetimeTo"))
            assertEquals("1", req.url.queryParameter("page")); assertEquals("30", req.url.queryParameter("itemsPerPage"))
            assertNull(req.url.queryParameter("period"))
            response(req, page())
        }.build()
        try {
            val result = HeartDiaryRepository(api(client)) { "A" }.load(range, 1, "A")
            assertEquals(HeartDiarySource.Item(1, "right", 72, 120, 80, "2024-02-29T23:30:00Z"), result.items.single())
            try { (result.items as MutableList).clear(); fail("Mutable result") } catch (_: UnsupportedOperationException) {}
        } finally { close(client) }
    }
    @Test fun invalidRowsAndMetadataNeverYieldPartialOrEmptySuccess() = runBlocking {
        var body = "{}"
        val client = OkHttpClient.Builder().addInterceptor { response(it.request(), body) }.build()
        try {
            val repo = HeartDiaryRepository(api(client)) { "A" }
            for (invalid in listOf("not-json", "{}", page(row, -1), page("null"), page("$row,$row", 2),
                page(row.replace("120", "0")), page(row.replace("72", "0")), page(row.replace("80", "0")),
                page(row.replace("120", "120.5")), page(row.replace("120", "2147483648")),
                page(row.replace("\"right\"", "1")), page(row.replace("\"heartbeat\"", "\"missing\"")),
                page().dropLast(1) + ",\"page\":2}", page().dropLast(1) + ",\"itemsPerPage\":100}", page(row.replace("80", "-1")), page(row.replace("72", "\"72\"")),
                page(row.replace("\"id\":1", "\"id\":1.5")), page(row.replace("23:30:00Z", "broken")),
                page(row.replace("2024-02-29", "2023-02-28")), page("", 1), page().replace("\"member\"", "\"absent\""))) {
                body = invalid
                assertTrue(invalid, runCatching { repo.load(range, 1, "A") }.exceptionOrNull() is HeartDiaryRepository.Failure.InvalidResponse)
            }
            body = page("", 0); assertTrue(repo.load(range, 1, "A").items.isEmpty())
            body = page("", 1); assertTrue(repo.load(range, 2, "A").items.isEmpty())
            body = page().replace("member", "hydra:member"); assertEquals(1, repo.load(range, 1, "A").items.size)
        } finally { close(client) }
    }
    @Test fun preservesUnknownAndMissingArmForHistoricalMeasurements() = runBlocking {
        var body = page()
        val client = OkHttpClient.Builder().addInterceptor { response(it.request(), body) }.build()
        try {
            val repo = HeartDiaryRepository(api(client)) { "A" }
            for (arm in listOf("left", "right", "unknown")) {
                body = page(row.replace("right", arm))
                assertEquals(arm, repo.load(range, 1, "A").items.single().arm)
            }
            body = page(row.replace("\"arm\":\"right\",", ""))
            assertNull(repo.load(range, 1, "A").items.single().arm)
            body = page(row.replace("\"right\"", "null"))
            assertNull(repo.load(range, 1, "A").items.single().arm)
        } finally { close(client) }
    }
    @Test fun dateBoundsUseViewingZoneAndExclusiveEndIncludingDst() = runBlocking {
        val day = LocalDate.of(2024, 3, 31)
        val dst = ChartDateRange(day, day, ZoneId.of("Europe/Berlin"))
        var body = page(row.replace("2024-02-29T23:30:00Z", dst.datetimeFrom()))
        val client = OkHttpClient.Builder().addInterceptor { response(it.request(), body) }.build()
        try {
            val repo = HeartDiaryRepository(api(client)) { "A" }
            assertEquals(1, repo.load(dst, 1, "A").items.size)
            body = page(row.replace("2024-02-29T23:30:00Z", dst.datetimeTo()))
            assertTrue(runCatching { repo.load(dst, 1, "A") }.exceptionOrNull() is HeartDiaryRepository.Failure.InvalidResponse)
            assertEquals(23, java.time.Duration.between(java.time.Instant.parse(dst.datetimeFrom()), java.time.Instant.parse(dst.datetimeTo())).toHours())
        } finally { close(client) }
    }
    @Test fun deleteIsScopedAnd404IsAlreadyRemoved() = runBlocking {
        var code = 204
        val client = OkHttpClient.Builder().addInterceptor {
            val req = it.request()
            assertEquals("DELETE", req.method); assertEquals("/api/heart-parameters/1", req.url.encodedPath)
            assertEquals("A", req.tag(SessionScope::class.java)?.id)
            response(req, "", code)
        }.build()
        try {
            val repo = HeartDiaryRepository(api(client)) { "A" }
            repo.delete(1, "A"); code = 404; repo.delete(1, "A")
        } finally { close(client) }
    }
    @Test fun distinguishesHttpNetworkAndMissingBodies() = runBlocking {
        var code = 503; var offline = false
        val client = OkHttpClient.Builder().addInterceptor {
            if (offline) throw IOException("offline")
            response(it.request(), "", code)
        }.build()
        try {
            val repo = HeartDiaryRepository(api(client)) { "A" }
            assertEquals(503, (runCatching { repo.load(range, 1, "A") }.exceptionOrNull() as HeartDiaryRepository.Failure.Http).code)
            assertTrue(runCatching { repo.delete(1, "A") }.exceptionOrNull() is HeartDiaryRepository.Failure.Http)
            code = 204
            assertTrue(runCatching { repo.load(range, 1, "A") }.exceptionOrNull() is HeartDiaryRepository.Failure.InvalidResponse)
            offline = true
            assertTrue(runCatching { repo.load(range, 1, "A") }.exceptionOrNull() is HeartDiaryRepository.Failure.Network)
            assertTrue(runCatching { repo.delete(1, "A") }.exceptionOrNull() is HeartDiaryRepository.Failure.Network)
        } finally { close(client) }
    }
    @Test fun rejectsSessionChangeBeforeAndAfterReadAndDelete() = runBlocking {
        var owner = "B"; var calls = 0
        val client = OkHttpClient.Builder().addInterceptor { calls++; owner = "B"; response(it.request(), page()) }.build()
        try {
            val repo = HeartDiaryRepository(api(client)) { owner }
            for (write in listOf(false, true)) {
                owner = "B"; val before = calls
                assertTrue(runCatching { if (write) repo.delete(1, "A") else repo.load(range, 1, "A") }.exceptionOrNull() is HeartDiaryRepository.Failure.SessionChanged)
                assertEquals(before, calls)
                owner = "A"
                assertTrue(runCatching { if (write) repo.delete(1, "A") else repo.load(range, 1, "A") }.exceptionOrNull() is HeartDiaryRepository.Failure.SessionChanged)
                assertEquals(before + 1, calls)
            }
        } finally { close(client) }
    }
    @Test fun cancellationCancelsReadAndDeleteCalls() = runBlocking {
        for (write in listOf(false, true)) {
            val gate = CountDownLatch(1); val started = CompletableDeferred<Unit>()
            val client = OkHttpClient.Builder().addInterceptor {
                started.complete(Unit); check(gate.await(5, TimeUnit.SECONDS)); response(it.request(), page())
            }.build()
            try {
                val repo = HeartDiaryRepository(api(client)) { "A" }
                val job = async { if (write) repo.delete(1, "A") else repo.load(range, 1, "A") }
                withTimeout(3000) { started.await() }; job.cancelAndJoin()
                assertTrue(job.isCancelled); assertTrue(client.dispatcher.runningCalls().all { it.isCanceled() })
            } finally { gate.countDown(); close(client) }
        }
    }
}
