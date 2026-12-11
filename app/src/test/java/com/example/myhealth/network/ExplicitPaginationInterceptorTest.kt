package com.example.myhealth.network

import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.lang.reflect.Proxy

class ExplicitPaginationInterceptorTest {
    private var calls = 0
    private fun request(path: String) {
        val request = Request.Builder().url("https://fixture.invalid$path").build()
        val chain = Proxy.newProxyInstance(Interceptor.Chain::class.java.classLoader, arrayOf(Interceptor.Chain::class.java)) { _, method, _ ->
            when (method.name) {
                "request" -> request
                "proceed" -> { calls++; Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK").body("{}".toResponseBody()).build() }
                else -> throw UnsupportedOperationException()
            }
        } as Interceptor.Chain
        ExplicitPaginationInterceptor().intercept(chain).close()
    }
    @Test fun unpagedCollectionsNeverReachTheServer() {
        listOf("food", "food-intake", "exercise", "exercise-session", "medicine", "medication-schedule", "heart-parameters", "weight-parameters", "brand", "category").forEach {
            assertThrows(IOException::class.java) { request("/api/$it") }
        }
        assertEquals(0,calls)
    }
    @Test fun explicitPageIsOneRequestAndIndividualResourcesRemainAvailable() {
        request("/api/food?page=1&name=rice"); assertEquals(1,calls)
        request("/api/food/42"); request("/api/food-intake/nutrients"); assertEquals(3,calls)
    }
}
