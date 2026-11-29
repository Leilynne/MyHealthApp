package com.example.myhealth.network

import com.google.gson.JsonParser
import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.MediaType.Companion.toMediaType
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.lang.reflect.Proxy
import java.util.ArrayDeque

class CollectionPaginationInterceptorTest {
    private val seen = mutableListOf<Request>()
    private fun load(vararg pages: Pair<Int, String>, url: String = "https://example.test/api/food?name=rice"): Response {
        val request = Request.Builder().url(url).header("Authorization", "Bearer test").build()
        val queue = ArrayDeque(pages.toList())
        val chain = Proxy.newProxyInstance(Interceptor.Chain::class.java.classLoader,
            arrayOf(Interceptor.Chain::class.java)) { _, method, args ->
            when (method.name) {
                "request" -> request
                "proceed" -> {
                    val next = args!![0] as Request
                    seen.add(next)
                    val (code, text) = queue.removeFirst()
                    Response.Builder().request(next).protocol(Protocol.HTTP_1_1).code(code).message("Test")
                        .body(text.toResponseBody("application/ld+json".toMediaType())).build()
                }
                else -> throw UnsupportedOperationException(method.name)
            }
        } as Interceptor.Chain
        return CollectionPaginationInterceptor().intercept(chain)
    }
    @Test fun combinesAllPagesAndPreservesAuthorizationAndFilters() {
        val response = load(
            200 to """{"member":[{"id":1}],"totalItems":3,"view":{"next":"/api/food?name=rice&page=2"}}""",
            200 to """{"member":[{"id":2}],"view":{"next":"?name=rice&page=3"}}""",
            200 to """{"member":[{"id":3}]}""")
        val json = JsonParser.parseString(response.body!!.string()).asJsonObject
        assertEquals(3, json.getAsJsonArray("member").size())
        assertFalse(json.has("view"))
        assertEquals(3, seen.size)
        seen.forEach { assertEquals("Bearer test", it.header("Authorization")); assertEquals("rice", it.url.queryParameter("name")) }
    }
    @Test fun acceptsUnpaginatedAndEmptyCollections() {
        assertEquals(0, JsonParser.parseString(load(200 to """{"member":[]}""").body!!.string()).asJsonObject.getAsJsonArray("member").size())
        assertEquals(1, seen.size)
    }
    @Test fun explicitPagesAreNotAggregated() {
        load(200 to """{"member":[],"view":{"next":"?page=2"}}""", url = "https://example.test/api/food?page=1").close()
        assertEquals(1, seen.size)
    }
    @Test fun refusesCrossOriginAndDifferentCollectionLinks() {
        listOf("https://evil.test/api/food?page=2", "/api/user/current", "http://example.test/api/food?page=2").forEach { next ->
            seen.clear()
            assertThrows(IOException::class.java) { load(200 to """{"member":[],"view":{"next":"$next"}}""") }
            assertEquals(1, seen.size)
        }
    }
    @Test fun failsInsteadOfReturningPartialDataOnHttpErrors() {
        assertThrows(IOException::class.java) {
            load(200 to """{"member":[1],"view":{"next":"?page=2"}}""", 401 to "{}")
        }
    }
    @Test fun rejectsCyclesAndMalformedLaterPages() {
        assertThrows(IOException::class.java) {
            load(200 to """{"member":[1],"view":{"next":"?page=2"}}""",
                200 to """{"member":[2],"view":{"next":"?page=2"}}""")
        }
        assertThrows(IOException::class.java) {
            load(200 to """{"member":[1],"view":{"next":"?page=2"}}""", 200 to "not json")
        }
    }
}
