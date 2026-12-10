package com.example.myhealth.network

import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException

/** Fail closed if a future screen accidentally requests an unbounded collection. */
class ExplicitPaginationInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (request.method == "GET" && request.url.encodedPath in collections && request.url.queryParameter("page") == null) {
            throw IOException("Collection requests require an explicit page")
        }
        return chain.proceed(request)
    }
    private companion object {
        val collections = setOf("food", "food-intake", "exercise", "exercise-session", "heart-parameters", "weight-parameters", "medicine", "medication-schedule", "brand", "category").map { "/api/$it" }.toSet()
    }
}
