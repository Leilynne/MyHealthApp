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

class HeartOverviewRepositoryTest {
    private val day = LocalDate.of(2024, 3, 31)
    private val range = ChartDateRange(day, day, ZoneId.of("Europe/Berlin"))
    private val measurement = HeartOverviewSource.Measurement("right", 91, 131, 49)
    private fun row(id: Int, date: String = range.datetimeFrom()) = """{"id":$id,"arm":"left","heartbeat":72,"systola":120,"diastola":80,"datetime":"$date"}"""
    private val saved = """{"arm":"right","heartbeat":91,"systola":131,"diastola":49}"""
    private fun api(client: OkHttpClient) = Retrofit.Builder().baseUrl("https://fixture.invalid/").client(client)
        .addConverterFactory(GsonConverterFactory.create()).build().create(ApiService::class.java)
    private fun response(request: okhttp3.Request, json: String, code: Int = 200) = Response.Builder().request(request)
        .protocol(Protocol.HTTP_1_1).code(code).message("fixture").body(json.toResponseBody()).build()
    private fun close(client: OkHttpClient) { client.dispatcher.executorService.shutdown(); client.connectionPool.evictAll() }
    @Test fun manualReadsEveryPageWithInstantFiltersAndExcludesOutsideDates() = runBlocking {
        val pages = mutableListOf<Int>()
        val client = OkHttpClient.Builder().addInterceptor {
            val r = it.request(); assertEquals("A", r.tag(SessionScope::class.java)?.id)
            assertEquals("/api/heart-parameters", r.url.encodedPath)
            assertNull(r.url.queryParameter("period")); assertEquals(range.datetimeFrom(), r.url.queryParameter("datetimeFrom"))
            assertEquals(range.datetimeTo(), r.url.queryParameter("datetimeTo")); assertEquals("100", r.url.queryParameter("itemsPerPage"))
            val page = r.url.queryParameter("page")!!.toInt(); pages += page
            val rows = if (page == 1) (1..100).joinToString(",") { row(it) } else row(101, range.datetimeTo())
            response(r, """{"totalItems":101,"member":[$rows]}""")
        }.build()
        try {
            val chart = HeartOverviewRepository(api(client)) { "A" }.chart(false, range, 300, "A") as HeartOverviewSource.Chart.Manual
            assertEquals(listOf(1, 2), pages); assertEquals(100, chart.items.size)
            try { (chart.items as MutableList).clear(); fail() } catch (_: UnsupportedOperationException) {}
        } finally { close(client) }
    }
    @Test fun invalidOrChangingPagesCannotYieldPartialSuccess() = runBlocking {
        var invalid = 0
        val client = OkHttpClient.Builder().addInterceptor {
            val r = it.request(); val second = r.url.queryParameter("page") == "2"
            val rows = if (!second) (1..100).joinToString(",") { row(it) } else when (invalid) { 0 -> ""; 1 -> row(1); else -> row(101) }
            val total = if (second && invalid == 2) 102 else 101
            response(r, """{"totalItems":$total,"member":[$rows]}""")
        }.build()
        try {
            val repo = HeartOverviewRepository(api(client)) { "A" }
            for (value in 0..2) { invalid = value
                assertTrue(runCatching { repo.chart(false, range, 300, "A") }.exceptionOrNull() is HeartOverviewRepository.Failure.InvalidResponse)
            }
        } finally { close(client) }
    }
    @Test fun postKeepsApiFieldsAndAdvisoryThresholdsDoNotBlock() = runBlocking {
        val client = OkHttpClient.Builder().addInterceptor {
            val r = it.request(); assertEquals("POST", r.method); assertEquals("/api/heart-parameters", r.url.encodedPath)
            assertEquals("A", r.tag(SessionScope::class.java)?.id)
            val buffer = okio.Buffer(); r.body!!.writeTo(buffer)
            val json = com.google.gson.JsonParser.parseString(buffer.readUtf8()).asJsonObject
            assertEquals(setOf("arm", "heartbeat", "systola", "diastola"), json.keySet())
            assertEquals("right", json.get("arm").asString); assertEquals(91, json.get("heartbeat").asInt)
            assertEquals(131, json.get("systola").asInt); assertEquals(49, json.get("diastola").asInt)
            response(r, saved, 201)
        }.build()
        try { HeartOverviewRepository(api(client)) { "A" }.save(measurement, "A") } finally { close(client) }
    }
    private fun summary(from: Long, to: Long) = """{"fromMs":$from,"toMs":$to,"bucketMs":60000,"sourcePackage":"com.fitbit.FitbitMobile","totalSamples":2,"lastSampleMs":${from + 1000},"points":[{"startMs":$from,"endMs":${from + 60000},"minimum":60,"maximum":100,"average":80,"count":2,"firstSampleMs":${from + 1000},"lastSampleMs":${from + 1000}}]}"""
    @Test fun watchPreservesFitbitWidthBudgetAndDstRangeAndRejectsInvalidSummary() = runBlocking {
        var invalid = false
        val client = OkHttpClient.Builder().addInterceptor {
            val r = it.request(); assertEquals("/api/watch-heart/summary", r.url.encodedPath)
            assertEquals("com.fitbit.FitbitMobile", r.url.queryParameter("sourcePackage")); assertEquals("A", r.tag(SessionScope::class.java)?.id)
            assertEquals("30", r.url.queryParameter("maxPoints"))
            val from = r.url.queryParameter("fromMs")!!.toLong(); val to = r.url.queryParameter("toMs")!!.toLong()
            assertEquals(23L * 3600000, to - from)
            response(r, summary(from, to).let { if (invalid) it.replace("\"average\":80", "\"average\":800") else it })
        }.build()
        try {
            val repo = HeartOverviewRepository(api(client)) { "A" }
            val chart = repo.chart(true, range, 240, "A") as HeartOverviewSource.Chart.Watch
            assertEquals(2, chart.summary.totalSamples)
            invalid = true
            assertTrue(runCatching { repo.chart(true, range, 240, "A") }.exceptionOrNull() is HeartOverviewRepository.Failure.InvalidResponse)
            val long = ChartDateRange(day.minusDays(367), day, range.zone)
            assertEquals(400, (runCatching { repo.chart(true, long, 240, "A") }.exceptionOrNull() as HeartOverviewRepository.Failure.Http).code)
        } finally { close(client) }
    }
    @Test fun httpErrorsNetworkMissingAndMismatchedPostBodiesStayDistinct() = runBlocking {
        var code = 404; var offline = false; var json = "{}"
        val client = OkHttpClient.Builder().addInterceptor { if (offline) throw IOException("offline"); response(it.request(), json, code) }.build()
        try {
            val repo = HeartOverviewRepository(api(client)) { "A" }
            for (status in listOf(400, 404, 405, 501)) { code = status
                assertEquals(status, (runCatching { repo.chart(true, range, 240, "A") }.exceptionOrNull() as HeartOverviewRepository.Failure.Http).code)
            }
            code = 204; assertTrue(runCatching { repo.save(measurement, "A") }.exceptionOrNull() is HeartOverviewRepository.Failure.InvalidResponse)
            code = 201; json = saved.replace("131", "130")
            assertTrue(runCatching { repo.save(measurement, "A") }.exceptionOrNull() is HeartOverviewRepository.Failure.InvalidResponse)
            offline = true; assertTrue(runCatching { repo.save(measurement, "A") }.exceptionOrNull() is HeartOverviewRepository.Failure.Network)
        } finally { close(client) }
    }
    @Test fun sessionChangesBeforeAndAfterEveryOperationRejectResults() = runBlocking {
        var owner = "B"; var calls = 0
        val client = OkHttpClient.Builder().addInterceptor {
            calls++; owner = "B"; response(it.request(), saved)
        }.build()
        try {
            val repo = HeartOverviewRepository(api(client)) { owner }
            for (kind in 0..2) {
                suspend fun operation() { if (kind == 0) repo.save(measurement, "A") else repo.chart(kind == 2, range, 240, "A") }
                owner = "B"; val before = calls
                assertTrue(runCatching { operation() }.exceptionOrNull() is HeartOverviewRepository.Failure.SessionChanged); assertEquals(before, calls)
                owner = "A"; assertTrue(runCatching { operation() }.exceptionOrNull() is HeartOverviewRepository.Failure.SessionChanged); assertEquals(before + 1, calls)
            }
        } finally { close(client) }
    }
    @Test fun cancellingManualWatchAndPostCancelsTheHttpCall() = runBlocking {
        for (kind in 0..2) {
            val gate = CountDownLatch(1); val started = CompletableDeferred<Unit>()
            val client = OkHttpClient.Builder().addInterceptor { started.complete(Unit); check(gate.await(5, TimeUnit.SECONDS)); response(it.request(), saved) }.build()
            try {
                val repo = HeartOverviewRepository(api(client)) { "A" }
                val job = async { if (kind == 0) repo.save(measurement, "A") else repo.chart(kind == 2, range, 240, "A") }
                withTimeout(3000) { started.await() }; job.cancelAndJoin()
                assertTrue(client.dispatcher.runningCalls().all { it.isCanceled() })
            } finally { gate.countDown(); close(client) }
        }
    }
}
