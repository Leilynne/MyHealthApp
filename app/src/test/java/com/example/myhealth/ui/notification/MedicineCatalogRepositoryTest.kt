package com.example.myhealth.ui.notification

import com.example.myhealth.network.ApiService
import com.example.myhealth.network.SessionAuthenticator
import com.example.myhealth.network.SessionHeaderInterceptor
import com.example.myhealth.network.SessionScope
import com.example.myhealth.network.SessionStore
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

class MedicineCatalogRepositoryTest {
    private class Pending : Call<JsonObject> {
        lateinit var callback: Callback<JsonObject>
        var cancelled = false
        fun respond(json: String) = callback.onResponse(this, Response.success(JsonParser.parseString(json).asJsonObject))
        override fun enqueue(callback: Callback<JsonObject>) { this.callback = callback }
        override fun cancel() { cancelled = true }
        override fun isCanceled() = cancelled
        override fun isExecuted() = ::callback.isInitialized
        override fun execute(): Response<JsonObject> = error("Unexpected synchronous call")
        override fun clone(): Call<JsonObject> = error("Unexpected clone")
        override fun request() = Request.Builder().url("https://fixture.invalid/api/medicine").build()
        override fun timeout() = Timeout()
    }
    private data class PageRequest(val page: Int, val filters: Map<String, String>, val scope: SessionScope, val call: Pending)
    private var owner: String? = "A"
    private val requests = mutableListOf<PageRequest>()
    private val api = Proxy.newProxyInstance(ApiService::class.java.classLoader, arrayOf(ApiService::class.java)) { _, method, args ->
        assertEquals("getMedicineCatalogPage", method.name)
        assertEquals(30, args!![1])
        val call = Pending()
        @Suppress("UNCHECKED_CAST")
        requests += PageRequest(args[0] as Int, (args[2] as Map<String, String>).toMap(), args[3] as SessionScope, call)
        call
    } as ApiService
    private val repository = MedicineCatalogRepository(api) { owner }
    private suspend fun outcome(query: String = "", page: Int = 1, account: String = "A") =
        runCatching { repository.search(query, page, account) }

    @Test fun loadsOnePageWithTrimmedFilterSessionAndDescription(): Unit = runBlocking {
        val result = async(start = CoroutineStart.UNDISPATCHED) { repository.search(" run ", 2, "A") }
        val request = requests.single()
        assertEquals(2, request.page); assertEquals(mapOf("name" to "run"), request.filters)
        assertEquals("A", request.scope.id)
        request.call.respond("""{"totalItems":61,"member":[{"id":42,"name":"Run","description":"Outdoors"}]}""")
        val page = result.await()
        assertEquals(2, page.page); assertEquals(61, page.total); assertTrue(page.hasNext)
        assertEquals(MedicineCatalogRepository.Item(42, "Run", "Outdoors"), page.items.single())
        assertEquals(1, requests.size)
    }
    @Test fun blankSearchOmitsFilterAndAllowsMissingOrNullDescription(): Unit = runBlocking {
        val result = async(start = CoroutineStart.UNDISPATCHED) { repository.search("  ", 1, "A") }
        assertTrue(requests.single().filters.isEmpty())
        requests.single().call.respond("""{"totalItems":2,"member":[{"id":1,"name":"Run"},{"id":2,"name":"Walk","description":null}]}""")
        assertTrue(result.await().items.all { it.description == null })
        assertFalse(result.await().hasNext)
    }
    @Test fun emptyFirstAndLaterPagesAreReturnedWithoutAutomaticNavigation(): Unit = runBlocking {
        for ((number, total) in listOf(1 to 0, 3 to 30)) {
            val result = async(start = CoroutineStart.UNDISPATCHED) { repository.search("", number, "A") }
            requests.last().call.respond("""{"totalItems":$total,"member":[]}""")
            assertTrue(result.await().items.isEmpty()); assertEquals(number, result.await().page)
            assertFalse(result.await().hasNext)
        }
        assertEquals(2, requests.size)
    }
    @Test fun separatesHttpNetworkAndConverterErrors(): Unit = runBlocking {
        val http = async(start = CoroutineStart.UNDISPATCHED) { outcome() }
        requests.last().call.let { it.callback.onResponse(it, Response.error(401, "expired".toResponseBody())) }
        assertEquals(401, (http.await().exceptionOrNull() as MedicineCatalogRepository.Failure.Http).code)
        val network = async(start = CoroutineStart.UNDISPATCHED) { outcome() }
        requests.last().call.let { it.callback.onFailure(it, IOException("offline")) }
        assertEquals("offline", (network.await().exceptionOrNull() as MedicineCatalogRepository.Failure.Network).cause?.message)
        val malformed = async(start = CoroutineStart.UNDISPATCHED) { outcome() }
        requests.last().call.let { it.callback.onFailure(it, com.google.gson.JsonSyntaxException("bad JSON")) }
        assertTrue(malformed.await().exceptionOrNull() is MedicineCatalogRepository.Failure.InvalidResponse)
    }
    @Test fun validatesEnvelopeAndRowsAndRejectsMissingBody(): Unit = runBlocking {
        val missing = async(start = CoroutineStart.UNDISPATCHED) { outcome() }
        requests.last().call.let { it.callback.onResponse(it, Response.success(null)) }
        assertTrue(missing.await().exceptionOrNull() is MedicineCatalogRepository.Failure.InvalidResponse)
        val invalid = listOf("{}", """{"totalItems":-1,"member":[]}""", """{"totalItems":1.5,"member":[]}""",
            """{"totalItems":2147483648,"member":[]}""", """{"totalItems":"1","member":[]}""",
            """{"totalItems":1,"member":{}}""", """{"totalItems":1,"member":[null]}""",
            """{"totalItems":1,"member":[{"id":0,"name":"Run"}]}""",
            """{"totalItems":1,"member":[{"id":1.5,"name":"Run"}]}""",
            """{"totalItems":1,"member":[{"id":1,"name":null}]}""",
            """{"totalItems":1,"member":[{"id":1,"name":"Run","description":{}}]}""",
            """{"totalItems":31,"member":[${List(31) { "{}" }.joinToString(",")}]}""")
        for (json in invalid) {
            val result = async(start = CoroutineStart.UNDISPATCHED) { outcome() }
            requests.last().call.respond(json)
            assertTrue(json, result.await().exceptionOrNull() is MedicineCatalogRepository.Failure.InvalidResponse)
        }
    }
    @Test fun rejectsWrongOrMissingSessionBeforeCreatingCall(): Unit = runBlocking {
        assertTrue(outcome(account = "old").exceptionOrNull() is MedicineCatalogRepository.Failure.SessionChanged)
        owner = null
        assertTrue(outcome().exceptionOrNull() is MedicineCatalogRepository.Failure.SessionChanged)
        assertTrue(requests.isEmpty())
    }
    @Test fun rejectsSuccessAndFailureFromPreviousSession(): Unit = runBlocking {
        val old = async(start = CoroutineStart.UNDISPATCHED) { outcome() }
        owner = "B"
        requests.last().call.respond("""{"totalItems":1,"member":[{"id":1,"name":"Private"}]}""")
        assertTrue(old.await().exceptionOrNull() is MedicineCatalogRepository.Failure.SessionChanged)
        val pending = async(start = CoroutineStart.UNDISPATCHED) { outcome(account = "B") }
        owner = null
        requests.last().call.let { it.callback.onFailure(it, IOException("offline")) }
        assertTrue(pending.await().exceptionOrNull() is MedicineCatalogRepository.Failure.SessionChanged)
    }
    @Test fun cancellationCancelsCallAndDiscardsLateCompletion(): Unit = runBlocking {
        val job = async(start = CoroutineStart.UNDISPATCHED) { repository.search("old", 1, "A") }
        val old = requests.single().call
        job.cancel(); assertTrue(old.cancelled)
        old.respond("""{"totalItems":0,"member":[]}""")
        job.join(); assertTrue(job.isCancelled)
        val fresh = async(start = CoroutineStart.UNDISPATCHED) { repository.search("new", 1, "A") }
        requests.last().call.respond("""{"totalItems":0,"member":[]}""")
        assertTrue(fresh.await().items.isEmpty())
    }
    @Test fun invalidArgumentsAndCancellationBeforeDispatchDoNotCreateCall(): Unit = runBlocking {
        assertTrue(outcome(page = 0).exceptionOrNull() is IllegalArgumentException)
        assertTrue(outcome(account = " ").exceptionOrNull() is IllegalArgumentException)
        val job = async { repository.search("", 1, "A") }
        job.cancel(); job.join(); assertTrue(requests.isEmpty())
    }

    @Test fun metadataTotalsAndDuplicateIdsAreValidatedAndHydraMembersAreSupported(): Unit = runBlocking {
        val row = """{"id":1,"name":"Fixture","description":null}"""
        for (json in listOf(
            """{"totalItems":1,"page":2,"member":[$row]}""",
            """{"totalItems":1,"itemsPerPage":100,"member":[$row]}""",
            """{"totalItems":2,"member":[$row,$row]}""",
            """{"totalItems":0,"member":[$row]}""",
            """{"totalItems":1,"member":[]}""")) {
            val result = async(start = CoroutineStart.UNDISPATCHED) { outcome() }
            requests.last().call.respond(json)
            assertTrue(result.await().exceptionOrNull() is MedicineCatalogRepository.Failure.InvalidResponse)
        }
        val result = async(start = CoroutineStart.UNDISPATCHED) { repository.search("", 1, "A") }
        requests.last().call.respond("""{"totalItems":1,"page":1,"itemsPerPage":30,"hydra:member":[$row]}""")
        assertEquals("Fixture", result.await().items.single().name)
        try { (result.await().items as MutableList).clear(); fail("Mutable repository result") } catch (_: UnsupportedOperationException) {}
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
    private fun retrofit(client: okhttp3.OkHttpClient) = retrofit2.Retrofit.Builder().baseUrl("https://fixture.invalid/")
        .client(client).addConverterFactory(retrofit2.converter.gson.GsonConverterFactory.create()).build().create(ApiService::class.java)

    @Test fun realRetrofitPreservesQueryAuthorizationAndTokenRotation(): Unit = runBlocking {
        val store = Store()
        var json = """{"totalItems":0,"member":[]}"""
        val client = okhttp3.OkHttpClient.Builder().addInterceptor(SessionHeaderInterceptor(store, "https://fixture.invalid/"))
            .addInterceptor { chain ->
                val request = chain.request()
                assertEquals("/api/medicine", request.url.encodedPath)
                assertEquals("2", request.url.queryParameter("page"))
                assertEquals("30", request.url.queryParameter("itemsPerPage"))
                assertEquals("run & walk", request.url.queryParameter("name"))
                assertEquals("Bearer ${store.token}", request.header("Authorization"))
                assertEquals("A", request.tag(SessionScope::class.java)?.id)
                okhttp3.Response.Builder().request(request).protocol(okhttp3.Protocol.HTTP_1_1)
                    .code(200).message("OK").body(json.toResponseBody("application/json".toMediaType())).build()
            }.build()
        try {
            val catalog = MedicineCatalogRepository(retrofit(client)) { store.sessionId() }
            assertTrue(catalog.search(" run & walk ", 2, "A").items.isEmpty())
            store.token = "rotated-token"
            assertTrue(catalog.search("run & walk", 2, "A").items.isEmpty())
            json = "not-json"
            assertTrue(runCatching { catalog.search("run & walk", 2, "A") }.exceptionOrNull() is MedicineCatalogRepository.Failure.InvalidResponse)
        } finally { client.dispatcher.executorService.shutdown(); client.connectionPool.evictAll() }
    }
    @Test fun queuedRequestAndAuthenticationRetryCannotUseNewAccount(): Unit = runBlocking {
        val store = Store()
        var reachedNetwork = false
        val client = okhttp3.OkHttpClient.Builder().addInterceptor { chain ->
            store.owner = "B"; store.token = "B-token"
            chain.proceed(chain.request())
        }.addInterceptor(SessionHeaderInterceptor(store, "https://fixture.invalid/"))
            .addInterceptor { chain ->
                reachedNetwork = true
                okhttp3.Response.Builder().request(chain.request()).protocol(okhttp3.Protocol.HTTP_1_1)
                    .code(200).message("OK").body("{}".toResponseBody()).build()
            }.build()
        try {
            val catalog = MedicineCatalogRepository(retrofit(client)) { store.sessionId() }
            assertTrue(runCatching { catalog.search("", 1, "A") }.exceptionOrNull() is MedicineCatalogRepository.Failure.SessionChanged)
            assertFalse(reachedNetwork)
            val request = Request.Builder().url("https://fixture.invalid/api/medicine")
                .header("Authorization", "Bearer first-token").tag(SessionScope::class.java, SessionScope("A")).build()
            val response = okhttp3.Response.Builder().request(request).protocol(okhttp3.Protocol.HTTP_1_1).code(401).message("expired").build()
            assertNull(SessionAuthenticator(store) { error("Must not refresh another account") }.authenticate(null, response))
        } finally { client.dispatcher.executorService.shutdown(); client.connectionPool.evictAll() }
    }
}
