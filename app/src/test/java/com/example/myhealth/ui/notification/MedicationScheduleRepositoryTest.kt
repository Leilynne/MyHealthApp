package com.example.myhealth.ui.notification

import com.example.myhealth.network.*
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

class MedicationScheduleRepositoryTest {
    private fun row(id: Int, slot: String = "morning") = """{"medicationScheduleId":$id,"medicineId":12,"timeOfDay":"$slot","medicineName":"Medicine $id","medicineDescription":null}"""
    private fun page(total: Int, rows: List<String>) = """{"totalItems":$total,"member":[${rows.joinToString(",")}]}"""
    private class Fixture(val respond: (Request) -> Pair<Int, String>) : AutoCloseable {
        var owner: String? = "A"
        val requests = mutableListOf<Request>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request(); synchronized(requests) { requests += request }
            assertEquals("A", request.tag(SessionScope::class.java)?.id)
            val (status, body) = respond(request)
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(status).message("fixture").body(body.toResponseBody()).build()
        }.build()
        val api = Retrofit.Builder().baseUrl("https://fixture.invalid/").client(client)
            .addConverterFactory(GsonConverterFactory.create()).build().create(ApiService::class.java)
        val repo = MedicationScheduleRepository(api) { owner }
        override fun close() { client.dispatcher.executorService.shutdown(); client.connectionPool.evictAll() }
    }
    @Test fun collectsAllExplicitPagesAndPreservesSlotsAndNullableDescriptions() = runBlocking {
        Fixture { request ->
            assertEquals("GET", request.method); assertEquals("/api/medication-schedule", request.url.encodedPath)
            assertEquals("30", request.url.queryParameter("itemsPerPage"))
            val number = request.url.queryParameter("page")!!.toInt()
            200 to page(31, if (number == 1) (1..30).map { row(it) } else listOf(row(31, "evening")))
        }.use { f ->
            val rows = f.repo.load("A")
            assertEquals(31, rows.size); assertEquals(listOf("1", "2"), f.requests.map { it.url.queryParameter("page") })
            assertEquals(MedicationTimeSlot.EVENING, rows.last().slot); assertNull(rows.last().description)
            try { (rows as MutableList).clear(); fail("Mutable result") } catch (_: UnsupportedOperationException) {}
        }
    }
    @Test fun emptyAndHydraCollectionsAreSupported() = runBlocking {
        Fixture { 200 to """{"hydra:totalItems":0,"hydra:member":[]}""" }.use { f ->
            assertTrue(f.repo.load("A").isEmpty()); assertEquals(1, f.requests.size)
        }
    }
    @Test fun malformedPartialAndInconsistentCollectionsFailAsAWhole() = runBlocking {
        val invalid = listOf("not-json", "{}", page(-1, emptyList()), page(1, emptyList()), page(0, listOf(row(1))),
            page(1, listOf(row(0))), page(1, listOf(row(1, "lunch"))), page(2, listOf(row(1), row(1))),
            page(31, listOf(row(1))), page(1, listOf(row(1).replace("\"medicineId\":12", "\"medicineId\":0"))),
            page(1, listOf(row(1).replace("\"medicineDescription\":null", "\"medicineDescription\":{}"))),
            page(1, listOf(row(1))).replace("\"totalItems\":1", "\"totalItems\":1.5"),
            page(1, listOf(row(1))).replace("\"totalItems\":1", "\"totalItems\":1,\"page\":2"))
        for (body in invalid) Fixture { 200 to body }.use { f ->
            assertTrue(body, runCatching { f.repo.load("A") }.exceptionOrNull() is MedicationScheduleRepository.Failure.InvalidResponse)
        }
        for (last in listOf(page(31, emptyList()), page(31, listOf(row(1))), page(30, emptyList()))) {
            Fixture { if (it.url.queryParameter("page") == "1") 200 to page(31, (1..30).map { row(it) }) else 200 to last }.use { f ->
                assertTrue(runCatching { f.repo.load("A") }.exceptionOrNull() is MedicationScheduleRepository.Failure.InvalidResponse)
                assertEquals(2, f.requests.size)
            }
        }
    }
    @Test fun laterPageHttpFailureDoesNotReturnPartialRows() = runBlocking {
        Fixture { if (it.url.queryParameter("page") == "1") 200 to page(31, (1..30).map { row(it) }) else 503 to "{}" }.use { f ->
            assertEquals(503, (runCatching { f.repo.load("A") }.exceptionOrNull() as MedicationScheduleRepository.Failure.Http).code)
        }
    }
    @Test fun deleteUsesScheduleIdAndTreats404AsAlreadyRemoved() = runBlocking {
        for (status in listOf(204, 404)) Fixture {
            assertEquals("DELETE", it.method); assertEquals("/api/medication-schedule/501", it.url.encodedPath)
            status to ""
        }.use { it.repo.delete(501, "A") }
        Fixture { 422 to "{}" }.use { f ->
            assertEquals(422, (runCatching { f.repo.delete(501, "A") }.exceptionOrNull() as MedicationScheduleRepository.Failure.Http).code)
        }
    }
    @Test fun networkFailuresAreTypedForReadsAndDeletes() = runBlocking {
        Fixture { throw IOException("offline") }.use { f ->
            assertTrue(runCatching { f.repo.load("A") }.exceptionOrNull() is MedicationScheduleRepository.Failure.Network)
            assertTrue(runCatching { f.repo.delete(1, "A") }.exceptionOrNull() is MedicationScheduleRepository.Failure.Network)
        }
    }
    @Test fun rejectsForeignOwnerBeforeAndAfterRequestsIncludingNextPage() = runBlocking {
        lateinit var f: Fixture
        f = Fixture { f.owner = "B"; 200 to page(31, (1..30).map { row(it) }) }
        f.use {
            f.owner = "B"
            assertTrue(runCatching { f.repo.load("A") }.exceptionOrNull() is MedicationScheduleRepository.Failure.SessionChanged)
            assertTrue(runCatching { f.repo.delete(1, "A") }.exceptionOrNull() is MedicationScheduleRepository.Failure.SessionChanged)
            assertTrue(f.requests.isEmpty()); f.owner = "A"
            assertTrue(runCatching { f.repo.load("A") }.exceptionOrNull() is MedicationScheduleRepository.Failure.SessionChanged)
            assertEquals(1, f.requests.size)
        }
    }
    @Test fun cancellationCancelsReadsAndDeletesAndDoesNotLoadFollowingPage() = runBlocking {
        for (delete in listOf(false, true)) {
            val started = CompletableDeferred<Unit>(); val gate = CountDownLatch(1)
            Fixture { started.complete(Unit); check(gate.await(5, TimeUnit.SECONDS)); 200 to page(31, (1..30).map { row(it) }) }.use { f ->
                try {
                    val job = async { if (delete) f.repo.delete(1, "A") else f.repo.load("A") }
                    withTimeout(3000) { started.await() }; job.cancelAndJoin()
                    assertTrue(f.client.dispatcher.runningCalls().all { it.isCanceled() }); assertEquals(1, f.requests.size)
                } finally { gate.countDown() }
            }
        }
    }
    @Test fun invalidArgumentsDoNotReachTransport() = runBlocking {
        Fixture { error("No transport expected") }.use { f ->
            assertTrue(runCatching { f.repo.load("") }.exceptionOrNull() is IllegalArgumentException)
            assertTrue(runCatching { f.repo.delete(0, "A") }.exceptionOrNull() is IllegalArgumentException)
            assertTrue(f.requests.isEmpty())
        }
    }
    private class Store : SessionStore {
        var owner = "A"; var token = "first"
        override fun sessionId() = owner
        override fun accessToken() = token
        override fun refreshToken() = "refresh"
        override fun save(access: String, refresh: String) { token = access }
        override fun clear() { owner = "" }
    }
    @Test fun queuedReadAndDeleteCannotUseNewAccountAndSameOwnerUsesRotatedToken() = runBlocking {
        for (switch in listOf(false, true)) {
            val store = Store(); var transported = 0
            val client = OkHttpClient.Builder().addInterceptor { chain ->
                store.token = "rotated"; if (switch) store.owner = "B"
                chain.proceed(chain.request())
            }.addInterceptor(SessionHeaderInterceptor(store, "https://fixture.invalid/"))
                .addInterceptor { chain ->
                    transported++; assertEquals("Bearer rotated", chain.request().header("Authorization"))
                    Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("fixture")
                        .body(page(0, emptyList()).toResponseBody()).build()
                }.build()
            try {
                val api = Retrofit.Builder().baseUrl("https://fixture.invalid/").client(client).addConverterFactory(GsonConverterFactory.create()).build().create(ApiService::class.java)
                val repo = MedicationScheduleRepository(api) { store.owner }
                val read = runCatching { repo.load("A") }; store.owner = "A"
                val delete = runCatching { repo.delete(1, "A") }
                if (switch) {
                    assertTrue(read.exceptionOrNull() is MedicationScheduleRepository.Failure.SessionChanged)
                    assertTrue(delete.exceptionOrNull() is MedicationScheduleRepository.Failure.SessionChanged); assertEquals(0, transported)
                } else { assertTrue(read.isSuccess); assertTrue(delete.isSuccess); assertEquals(2, transported) }
            } finally { client.dispatcher.executorService.shutdown(); client.connectionPool.evictAll() }
        }
    }
}
