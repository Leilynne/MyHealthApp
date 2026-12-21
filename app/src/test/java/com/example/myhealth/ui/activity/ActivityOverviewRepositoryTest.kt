package com.example.myhealth.ui.activity

import com.example.myhealth.network.ApiService
import com.example.myhealth.network.SessionScope
import com.example.myhealth.ui.charts.ChartDateRange
import java.io.IOException
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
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

class ActivityOverviewRepositoryTest {
    private val day = LocalDate.of(2024, 2, 29)
    private val zone = ZoneId.of("UTC")
    private val range = ChartDateRange(day, day, zone)
    private fun summary(total: String = "400", watch: String = "300", hasWatch: Boolean = true, manual: Int = 100) =
        """{"timeZone":"UTC","days":[{"date":"$day","manualKcal":$manual,"watchTotalKcal":$watch,"totalKcal":$total,"hasWatchData":$hasWatch,"watchCoveredMs":1000,"dayMs":86400000}]}"""
    private fun api(client: OkHttpClient) = Retrofit.Builder().baseUrl("https://fixture.invalid/").client(client)
        .addConverterFactory(GsonConverterFactory.create()).build().create(ApiService::class.java)
    private fun response(req: okhttp3.Request, json: String, code: Int = 200) = Response.Builder().request(req)
        .protocol(Protocol.HTTP_1_1).code(code).message("fixture").body(json.toResponseBody()).build()
    private fun close(client: OkHttpClient) { client.dispatcher.executorService.shutdown(); client.connectionPool.evictAll() }
    @Test fun summaryAndFoodKeepWatchTotalsWithoutCountingSessionsTwice() = runBlocking {
        val foods = AtomicInteger()
        val client = OkHttpClient.Builder().addInterceptor {
            val req = it.request(); assertEquals("A", req.tag(SessionScope::class.java)?.id)
            val json = when (req.url.encodedPath) {
                "/api/activity-summary" -> { assertEquals("UTC", req.url.queryParameter("timeZone")); summary() }
                "/api/food-intake" -> { assertEquals(day.toString(), req.url.queryParameter("dateFrom")); """{"totalItems":2,"member":[{"id":1,"foodId":1,"amount":150,"date":"$day"},{"id":2,"foodId":1,"amount":50,"date":"$day"}]}""" }
                "/api/food/1" -> { foods.incrementAndGet(); """{"id":1,"calories":47}""" }
                "/api/user/current" -> """{"height":200,"targetWeight":75.5}"""
                else -> throw IOException("Unexpected request ${req.url}")
            }
            response(req, json)
        }.build()
        try {
            val repo = ActivityOverviewRepository(api(client)) { "A" }
            assertEquals(400.0, repo.energy(day, zone, "A").calories!!, 0.0)
            val point = repo.chart(false, range, "A").points.single()
            assertEquals(400.0, point.spent, 0.0); assertEquals(94.0, point.consumed, 0.0); assertFalse(point.manualOnly)
            assertEquals(1, foods.get())
            assertEquals(ActivityOverviewSource.Profile(200, 75.5), repo.profile("A"))
        } finally { close(client) }
    }
    @Test fun fallbackIsScopedAndReadsAllLegacyAndWeightPages() = runBlocking {
        val client = OkHttpClient.Builder().addInterceptor {
            val req = it.request(); assertEquals("A", req.tag(SessionScope::class.java)?.id)
            val second = req.url.queryParameter("page") == "2"
            var status = 200
            val json = when (req.url.encodedPath) {
                "/api/activity-summary" -> { status = 404; "{}" }
                "/api/exercise-session/today-total" -> { assertEquals(day.toString(), req.url.queryParameter("date")); assertEquals("UTC", req.url.queryParameter("timeZone")); """{"totalTodayKcal":300}""" }
                "/api/exercise-session" -> { assertEquals(range.datetimeFrom(), req.url.queryParameter("datetimeFrom")); """{"totalItems":2,"member":[{"performedAt":"${day}T00:00:00Z","totalKcal":${if (second) 200 else 100}}]}""" }
                "/api/food-intake" -> """{"totalItems":0,"member":[]}"""
                "/api/weight-parameters" -> { assertEquals("100", req.url.queryParameter("itemsPerPage")); """{"totalItems":2,"member":[{"id":${if (second) 2 else 1},"weight":72.5,"datetime":"${day}T0${if (second) 2 else 1}:00:00Z"}]}""" }
                else -> throw IOException("Unexpected fixture ${req.url}")
            }
            response(req, json, status)
        }.build()
        try {
            val repo = ActivityOverviewRepository(api(client)) { "A" }
            assertEquals(ActivityOverviewSource.Energy(300.0, true), repo.energy(day, zone, "A"))
            val calories = repo.chart(false, range, "A").points.single()
            assertEquals(300.0, calories.spent, 0.0); assertTrue(calories.manualOnly)
            val weights = repo.chart(true, range, "A")
            assertEquals(2, weights.points.size)
            assertTrue(weights.points[0].datetime < weights.points[1].datetime)
            assertTrue(repo.chart(true, ChartDateRange(day.minusYears(1), day.minusYears(1), zone), "A").points.isEmpty())
        } finally { close(client) }
    }
    @Test fun unknownEnergyStaysNullAndMalformedSummaryIsRejected() = runBlocking {
        var json = summary("null", "null", false, 0)
        val client = OkHttpClient.Builder().addInterceptor { response(it.request(), json) }.build()
        try {
            val repo = ActivityOverviewRepository(api(client)) { "A" }
            assertNull(repo.energy(day, zone, "A").calories)
            json = summary("0", "null", false, 0)
            assertEquals(0.0, repo.energy(day, zone, "A").calories!!, 0.0)
            for (invalid in listOf("{}", summary().replace("UTC", "Asia/Yekaterinburg"), summary().replace(day.toString(), "2024-03-01"), summary("399"), summary("-1"), "not-json")) {
                json = invalid
                assertTrue(runCatching { repo.energy(day, zone, "A") }.exceptionOrNull() is ActivityOverviewRepository.Failure.InvalidResponse)
            }
        } finally { close(client) }
    }
    @Test fun incompleteOrChangingCollectionsAndMissingFoodsNeverProducePartialChart() = runBlocking {
        var json = """{"totalItems":2,"member":[]}"""
        val client = OkHttpClient.Builder().addInterceptor { response(it.request(), json) }.build()
        try {
            val repo = ActivityOverviewRepository(api(client)) { "A" }
            assertTrue(runCatching { repo.chart(true, range, "A") }.exceptionOrNull() is ActivityOverviewRepository.Failure.InvalidResponse)
            json = """{"totalItems":2,"member":[{"id":1,"weight":72,"datetime":"${day}T00:00:00Z"},{"id":1,"weight":73,"datetime":"${day}T01:00:00Z"}]}"""
            assertTrue(runCatching { repo.chart(true, range, "A") }.exceptionOrNull() is ActivityOverviewRepository.Failure.InvalidResponse)
        } finally { close(client) }
    }
    @Test fun weightPostPreservesBodyAndRequiresValidSuccessAndHttp503DoesNotFallback() = runBlocking {
        var code = 201
        var body = """{"weight":72.5,"datetime":"${day}T00:00:00Z"}"""
        var calls = 0
        val client = OkHttpClient.Builder().addInterceptor {
            calls++
            val req = it.request(); assertEquals("A", req.tag(SessionScope::class.java)?.id)
            if (req.method == "POST") {
                val buffer = okio.Buffer(); req.body!!.writeTo(buffer)
                val json = com.google.gson.JsonParser.parseString(buffer.readUtf8()).asJsonObject
                assertEquals(setOf("weight"), json.keySet()); assertEquals(72.5, json.get("weight").asDouble, 0.0)
                assertEquals("application/ld+json", req.body!!.contentType().toString())
            }
            response(req, body, code)
        }.build()
        try {
            val repo = ActivityOverviewRepository(api(client)) { "A" }
            repo.saveWeight(72.5, "A")
            body = "{}"
            assertTrue(runCatching { repo.saveWeight(72.5, "A") }.exceptionOrNull() is ActivityOverviewRepository.Failure.InvalidResponse)
            code = 503; val before = calls
            assertEquals(503, (runCatching { repo.energy(day, zone, "A") }.exceptionOrNull() as ActivityOverviewRepository.Failure.Http).code)
            assertEquals(before + 1, calls)
        } finally { close(client) }
    }
    @Test fun sessionChangeAndNetworkErrorsAreClassifiedBeforeAndAfterRequests() = runBlocking {
        var owner = "B"
        var offline = false
        var switch = false
        var calls = 0
        val client = OkHttpClient.Builder().addInterceptor {
            calls++; if (switch) owner = "B"
            if (offline) throw IOException("offline")
            response(it.request(), """{"height":180,"targetWeight":70}""")
        }.build()
        try {
            val repo = ActivityOverviewRepository(api(client)) { owner }
            assertTrue(runCatching { repo.profile("A") }.exceptionOrNull() is ActivityOverviewRepository.Failure.SessionChanged)
            assertEquals(0, calls)
            owner = "A"; offline = true
            assertTrue(runCatching { repo.profile("A") }.exceptionOrNull() is ActivityOverviewRepository.Failure.Network)
            offline = false; switch = true
            assertTrue(runCatching { repo.profile("A") }.exceptionOrNull() is ActivityOverviewRepository.Failure.SessionChanged)
        } finally { close(client) }
    }
    @Test fun missingOrMalformedLegacyEnergyNeverBecomesZero() = runBlocking {
        var body = "{}"
        val client = OkHttpClient.Builder().addInterceptor {
            response(it.request(), body, if (it.request().url.encodedPath == "/api/activity-summary") 404 else 200)
        }.build()
        try {
            val repo = ActivityOverviewRepository(api(client)) { "A" }
            for (invalid in listOf("{}", "{\"totalTodayKcal\":null}", "{\"totalTodayKcal\":-1}", "{\"totalTodayKcal\":0.5}")) {
                body = invalid
                assertTrue(runCatching { repo.energy(day, zone, "A") }.exceptionOrNull() is ActivityOverviewRepository.Failure.InvalidResponse)
            }
        } finally { close(client) }
    }
    @Test fun cancellationCancelsRetrofitGetAndPost() = runBlocking {
        for (write in listOf(false, true)) {
            val started = CompletableDeferred<Unit>(); val gate = CountDownLatch(1)
            val client = OkHttpClient.Builder().addInterceptor {
                started.complete(Unit); check(gate.await(5, TimeUnit.SECONDS)); response(it.request(), "{}")
            }.build()
            try {
                val repo = ActivityOverviewRepository(api(client)) { "A" }
                val job = async { if (write) repo.saveWeight(72.5, "A") else repo.profile("A") }
                withTimeout(3000) { started.await() }; job.cancelAndJoin()
                assertTrue(job.isCancelled); assertTrue(client.dispatcher.runningCalls().all { it.isCanceled() })
            } finally { gate.countDown(); close(client) }
        }
    }
    @Test fun foodDetailsAreLoadedOnceWithAtMostFourConcurrentRequests() = runBlocking {
        val gate = CountDownLatch(1); val started = CompletableDeferred<Unit>()
        val active = AtomicInteger(); val maximum = AtomicInteger(); val count = AtomicInteger()
        val client = OkHttpClient.Builder().addInterceptor {
            val req = it.request()
            val body = when {
                req.url.encodedPath == "/api/activity-summary" -> summary()
                req.url.encodedPath == "/api/food-intake" -> """{"totalItems":8,"member":[${(1..8).joinToString(",") { id -> """{"id":$id,"foodId":$id,"amount":100,"date":"$day"}""" }}]}"""
                else -> {
                    val current = active.incrementAndGet(); maximum.accumulateAndGet(current, ::maxOf); count.incrementAndGet()
                    if (current == 4) started.complete(Unit)
                    check(gate.await(5, TimeUnit.SECONDS)); active.decrementAndGet()
                    """{"id":${req.url.pathSegments.last()},"calories":100}"""
                }
            }
            response(req, body)
        }.build()
        try {
            val job = async { ActivityOverviewRepository(api(client)) { "A" }.chart(false, range, "A") }
            withTimeout(3000) { started.await() }; gate.countDown()
            assertEquals(800.0, job.await().points.single().consumed, 0.0)
            assertEquals(8, count.get()); assertTrue(maximum.get() <= 4)
        } finally { gate.countDown(); close(client) }
    }
}
