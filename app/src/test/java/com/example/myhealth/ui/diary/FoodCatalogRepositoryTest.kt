package com.example.myhealth.ui.diary

import com.example.myhealth.network.ApiService
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.IOException
import java.lang.reflect.Proxy
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Timeout
import org.junit.Assert.*
import org.junit.Test
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response

class FoodCatalogRepositoryTest {
    private class PendingCall : Call<JsonObject> {
        lateinit var callback: Callback<JsonObject>
        var cancelled = false
        fun respond(json: String) = callback.onResponse(this,
            Response.success(JsonParser.parseString(json).asJsonObject))
        override fun enqueue(callback: Callback<JsonObject>) { this.callback = callback }
        override fun cancel() { cancelled = true }
        override fun isCanceled() = cancelled
        override fun isExecuted() = ::callback.isInitialized
        override fun execute(): Response<JsonObject> = error("Unexpected synchronous request")
        override fun clone(): Call<JsonObject> = error("Unexpected clone")
        override fun request() = Request.Builder().url("https://fixture.invalid/api/food").build()
        override fun timeout() = Timeout()
    }

    private data class RequestPage(val page: Int, val filters: Map<String, String>, val call: PendingCall)
    private val requests = mutableListOf<RequestPage>()
    private val api = Proxy.newProxyInstance(ApiService::class.java.classLoader,
        arrayOf(ApiService::class.java)) { _, method, args ->
        assertEquals("getFoodCatalogPage", method.name)
        assertEquals(30, args!![1])
        val call = PendingCall()
        @Suppress("UNCHECKED_CAST")
        requests += RequestPage(args[0] as Int, (args[2] as Map<String, String>).toMap(), call)
        call
    } as ApiService
    private val repository = FoodCatalogRepository(api)

    // Capture failures inside the child so expected exceptions do not cancel the test scope.
    private suspend fun outcome(query: String = "", page: Int = 1) =
        runCatching { repository.search(query, page) }

    @Test fun readsOneRequestedPageAndPreservesFoodDto() = runBlocking {
        val result = async(start = CoroutineStart.UNDISPATCHED) { repository.search(" rice ", 2) }
        assertEquals(1, requests.size)
        assertEquals(2, requests.single().page)
        assertEquals(mapOf("name" to "rice"), requests.single().filters)
        requests.single().call.respond("""{"totalItems":61,"member":[{"id":42,"name":"Rice","proteins":2.5,"calories":130}]}""")
        val page = result.await()
        assertEquals(2, page.page)
        assertEquals(61, page.total)
        assertTrue(page.hasNext)
        assertEquals(42, page.items.single().id)
        assertEquals("Rice", page.items.single().name)
        assertEquals(2.5, page.items.single().proteins, 0.0)
        assertEquals(130, page.items.single().calories)
        assertEquals(1, requests.size)
    }

    @Test fun blankSearchOmitsFilterAndAcceptsEmptyPage() = runBlocking {
        val result = async(start = CoroutineStart.UNDISPATCHED) { repository.search("  ") }
        assertEquals(emptyMap<String, String>(), requests.single().filters)
        requests.single().call.respond("""{"totalItems":0,"member":[]}""")
        val page = result.await()
        assertTrue(page.items.isEmpty())
        assertFalse(page.hasNext)
        assertEquals(1, page.page)
    }

    @Test fun emptyLaterPageIsReturnedForCallerToNavigateBack() = runBlocking {
        val result = async(start = CoroutineStart.UNDISPATCHED) { repository.search("", 3) }
        requests.single().call.respond("""{"totalItems":30,"member":[]}""")
        assertEquals(3, result.await().page)
        assertEquals(1, requests.size)
    }

    @Test fun distinguishesHttpNetworkAndConverterFailures() = runBlocking {
        val http = async(start = CoroutineStart.UNDISPATCHED) { outcome() }
        requests.last().call.let { it.callback.onResponse(it,
            Response.error(503, "unavailable".toResponseBody("text/plain".toMediaType()))) }
        assertEquals(503, (http.await().exceptionOrNull() as FoodCatalogRepository.Failure.Http).code)
        val network = async(start = CoroutineStart.UNDISPATCHED) { outcome() }
        val cause = IOException("offline")
        requests.last().call.let { it.callback.onFailure(it, cause) }
        assertEquals("offline", (network.await().exceptionOrNull() as FoodCatalogRepository.Failure.Network).cause?.message)
        val malformed = async(start = CoroutineStart.UNDISPATCHED) { outcome() }
        requests.last().call.let { it.callback.onFailure(it, com.google.gson.JsonSyntaxException("bad JSON")) }
        assertTrue(malformed.await().exceptionOrNull() is FoodCatalogRepository.Failure.InvalidResponse)
    }

    @Test fun rejectsMissingBodyAndMalformedPages() = runBlocking {
        val missing = async(start = CoroutineStart.UNDISPATCHED) { outcome() }
        requests.last().call.let { it.callback.onResponse(it, Response.success(null)) }
        assertTrue(missing.await().exceptionOrNull() is FoodCatalogRepository.Failure.InvalidResponse)
        val badPages = listOf("{}", """{"totalItems":1,"member":[{"id":42,"name":null}]}""",
            """{"totalItems":1,"member":[{"id":0,"name":"bad"}]}""", """{"totalItems":-1,"member":[]}""",
            """{"totalItems":1.5,"member":[]}""", """{"totalItems":2147483648,"member":[]}""",
            """{"totalItems":"1","member":[]}""", """{"totalItems":1,"member":{}}""",
            """{"totalItems":1,"member":[null]}""", """{"totalItems":1,"member":[7]}""",
            """{"totalItems":1,"member":[{"calories":"bad"}]}""",
            """{"totalItems":31,"member":[${List(31) { "{}" }.joinToString(",")}]}""")
        for (json in badPages) {
            val result = async(start = CoroutineStart.UNDISPATCHED) { outcome() }
            requests.last().call.respond(json)
            assertTrue(json, result.await().exceptionOrNull() is FoodCatalogRepository.Failure.InvalidResponse)
        }
    }

    @Test fun cancellationCancelsCallAndIgnoresLateResponse() = runBlocking {
        val cancelled = async(start = CoroutineStart.UNDISPATCHED) { repository.search("old") }
        val old = requests.single().call
        cancelled.cancel()
        assertTrue(old.cancelled)
        old.respond("""{"totalItems":0,"member":[]}""")
        cancelled.join()
        assertTrue(cancelled.isCancelled)
        val fresh = async(start = CoroutineStart.UNDISPATCHED) { repository.search("new") }
        requests.last().call.respond("""{"totalItems":0,"member":[]}""")
        assertTrue(fresh.await().items.isEmpty())
    }

    @Test fun cancellationBeforeDispatchDoesNotCreateCall() = runBlocking {
        val job = async { repository.search("") }
        job.cancel()
        job.join()
        assertTrue(requests.isEmpty())
    }

    @Test fun realRetrofitPreservesQueryAndClassifiesInvalidJson() = runBlocking {
        var body = """{"totalItems":0,"member":[]}"""
        val client = okhttp3.OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            assertEquals("/api/food", request.url.encodedPath)
            assertEquals("2", request.url.queryParameter("page"))
            assertEquals("30", request.url.queryParameter("itemsPerPage"))
            assertEquals("rice & beans", request.url.queryParameter("name"))
            okhttp3.Response.Builder().request(request).protocol(okhttp3.Protocol.HTTP_1_1)
                .code(200).message("OK").body(body.toResponseBody("application/json".toMediaType())).build()
        }.build()
        try {
            val retrofitApi = retrofit2.Retrofit.Builder().baseUrl("https://fixture.invalid/")
                .client(client).addConverterFactory(retrofit2.converter.gson.GsonConverterFactory.create())
                .build().create(ApiService::class.java)
            val catalog = FoodCatalogRepository(retrofitApi)
            assertTrue(catalog.search(" rice & beans ", 2).items.isEmpty())
            body = "not-json"
            assertTrue(runCatching { catalog.search("rice & beans", 2) }.exceptionOrNull()
                is FoodCatalogRepository.Failure.InvalidResponse)
        } finally {
            client.dispatcher.executorService.shutdown()
            client.connectionPool.evictAll()
        }
    }

    @Test fun rejectsNonPositivePageBeforeRequest() = runBlocking {
        assertTrue(outcome(page = 0).exceptionOrNull() is IllegalArgumentException)
        assertTrue(requests.isEmpty())
    }

    @Test fun duplicateProductIdsAreRejectedBeforeTheyReachLazyColumn() = runBlocking {
        val result = async(start = CoroutineStart.UNDISPATCHED) { outcome() }
        requests.single().call.respond("""{"totalItems":2,"member":[{"id":42,"name":"First"},{"id":42,"name":"Duplicate"}]}""")
        assertTrue(result.await().exceptionOrNull() is FoodCatalogRepository.Failure.InvalidResponse)
    }
}
