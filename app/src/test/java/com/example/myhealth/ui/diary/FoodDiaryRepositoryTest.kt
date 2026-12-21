package com.example.myhealth.ui.diary

import com.example.myhealth.network.ApiService
import com.example.myhealth.network.SessionScope
import java.io.Closeable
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
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

class FoodDiaryRepositoryTest {
    private val day = LocalDate.of(2024, 2, 29)
    private class Fixture(val response: (Request) -> Pair<Int, String>) : Closeable {
        val requests = mutableListOf<Request>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            synchronized(requests) { requests += request }
            assertEquals("A", request.tag(SessionScope::class.java)?.id)
            val (code, json) = response(request)
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(code).message("fixture")
                .body(json.toResponseBody()).build()
        }.build()
        val api = Retrofit.Builder().baseUrl("https://fixture.invalid/").client(client)
            .addConverterFactory(GsonConverterFactory.create()).build().create(ApiService::class.java)
        val repo = FoodDiaryRepository(api)
        override fun close() { client.dispatcher.executorService.shutdown(); client.connectionPool.evictAll() }
    }
    private fun row(id: Int) = """{"id":$id,"foodId":42,"foodName":"Rice","type":"breakfast","amount":150,"date":"$day"}"""
    @Test fun readsEveryPageWithDateAndSessionAndDoesNotRequireBoundedFirstPage() = runBlocking {
        Fixture { request ->
            assertEquals("/api/food-intake", request.url.encodedPath)
            assertEquals(day.toString(), request.url.queryParameter("date"))
            assertEquals("30", request.url.queryParameter("itemsPerPage"))
            val page = request.url.queryParameter("page")!!.toInt()
            val ids = if (page == 1) 1..30 else 31..31
            200 to """{"totalItems":31,"member":[${ids.joinToString(",") { row(it) }}]}"""
        }.use { f ->
            val entries = f.repo.entries(day, "A")
            assertEquals(31, entries.size)
            assertEquals(listOf("1", "2"), f.requests.map { it.url.queryParameter("page") })
            assertEquals(31, entries.last().id)
            assertEquals(day, entries.last().date)
        }
    }
    @Test fun incompleteOrMalformedPagesAndLaterFailureAreNotPartialSuccess() = runBlocking {
        var body = "{}"; var status = 200; var failLater = false; var offline = false
        Fixture { request ->
            if (offline) throw IOException("offline")
            if (failLater && request.url.queryParameter("page") == "2") 503 to "{}" else status to body
        }.use { f ->
            for (invalid in listOf("not-json", "{}", """{"totalItems":-1,"member":[]}""",
                """{"totalItems":31,"member":[]}""", """{"totalItems":1,"member":[null]}""",
                """{"totalItems":1,"member":[${row(1).replace("2024-02-29", "2024-02-28")}]}""")) {
                body = invalid
                assertTrue(invalid, runCatching { f.repo.entries(day, "A") }.exceptionOrNull() is FoodDiaryRepository.Failure.InvalidResponse)
            }
            body = """{"totalItems":31,"member":[${(1..30).joinToString(",") { row(it) }}]}"""
            failLater = true
            assertEquals(503, (runCatching { f.repo.entries(day, "A") }.exceptionOrNull() as FoodDiaryRepository.Failure.Http).code)
            failLater = false; offline = true
            assertTrue(runCatching { f.repo.entries(day, "A") }.exceptionOrNull() is FoodDiaryRepository.Failure.Network)
            offline = false; status = 204; body = ""
            assertTrue(runCatching { f.repo.entries(day, "A") }.exceptionOrNull() is FoodDiaryRepository.Failure.InvalidResponse)
        }
    }
    @Test fun nutrientsPreserveExplicitRangeAndAbsentCaloriesAndDeletion404IsSuccess() = runBlocking {
        var body = """{"totalProteins":2.5,"totalFats":0,"totalCarbohydrates":1}"""; var status = 200
        Fixture { request ->
            if (request.method == "DELETE") {
                assertEquals("/api/food-intake/501", request.url.encodedPath)
                assertNull(request.url.query)
            } else {
                assertEquals("2024-02-23", request.url.queryParameter("dateFrom"))
                assertEquals("2024-02-29", request.url.queryParameter("dateTo"))
                assertNull(request.url.queryParameter("period"))
            }
            status to body
        }.use { f ->
            assertNull(f.repo.nutrients(day.minusDays(6), day, "A").calories)
            body = """{"totalCalories":0}"""
            assertEquals(0, f.repo.nutrients(day.minusDays(6), day, "A").calories)
            status = 404; f.repo.delete(501, "A")
            status = 204; body = ""; f.repo.delete(501, "A")
            status = 503
            assertTrue(runCatching { f.repo.delete(501, "A") }.exceptionOrNull() is FoodDiaryRepository.Failure.Http)
        }
    }
    @Test fun mealTotalsUseAllRowsDeduplicateFoodAndNeverShowPartialTotals() = runBlocking {
        Fixture { 200 to "{}" }.use { f ->
            val loaded = mutableListOf<Int>()
            val foods = object : PortionSource {
                override suspend fun food(id: Int, session: String): PortionSource.Food {
                    loaded += id
                    if (id == 43) throw PortionRepository.Failure.Http(503)
                    return PortionSource.Food(id, "Rice", 123, 2.5, 0.0, 10.0)
                }
                override suspend fun save(request: AddFoodIntakeRequest, session: String) = error("unexpected save")
            }
            val repo = FoodDiaryRepository(f.api, foods)
            val rows = listOf(FoodDiarySource.Entry(1, "breakfast", 42, "Rice", 100, day),
                FoodDiarySource.Entry(2, "breakfast", 42, "Rice", 50, day),
                FoodDiarySource.Entry(3, "lunch", 43, "Missing", 100, day))
            val totals = repo.meals(rows, "A")
            assertEquals(listOf(42, 43), loaded)
            assertEquals(184.5, totals.getValue("breakfast").nutrition!!.calories, 0.0)
            assertEquals(3.75, totals.getValue("breakfast").nutrition!!.proteins, 0.0)
            assertTrue(totals.getValue("lunch").failed)
            assertNull(totals.getValue("lunch").nutrition)
        }
    }
    @Test fun cancellationCancelsAllThreeDiaryOperations() = runBlocking {
        for (operation in 0..2) {
            val started = CompletableDeferred<Unit>(); val gate = CountDownLatch(1)
            Fixture {
                started.complete(Unit); check(gate.await(5, TimeUnit.SECONDS))
                200 to "{}"
            }.use { f ->
                try {
                    val job = async {
                        when (operation) { 0 -> f.repo.entries(day, "A"); 1 -> f.repo.nutrients(day, day, "A"); else -> f.repo.delete(501, "A") }
                    }
                    withTimeout(3000) { started.await() }; job.cancelAndJoin()
                    assertTrue(job.isCancelled)
                    assertTrue(f.client.dispatcher.runningCalls().all { it.isCanceled() })
                } finally { gate.countDown() }
            }
        }
    }
}
