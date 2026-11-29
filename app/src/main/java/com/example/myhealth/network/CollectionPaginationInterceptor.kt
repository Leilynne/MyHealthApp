package com.example.myhealth.network

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import okhttp3.Interceptor
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.io.IOException

/** Compatibility for existing screens which consume a complete JSON-LD collection.
 * Explicit page requests are left untouched so new screens can paginate independently.
 */
class CollectionPaginationInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val first = chain.proceed(request)
        if (request.method != "GET" || request.url.queryParameter("page") != null ||
            !first.isSuccessful || !request.url.encodedPath.startsWith("/api/")) return first
        val body = first.body ?: return first
        if (body.contentType()?.subtype?.contains("json") != true) return first
        val contentType = body.contentType()
        val raw = body.string()
        try {
            val json = JsonParser.parseString(raw)
            if (!json.isJsonObject || !json.asJsonObject.has("member")) {
                return first.newBuilder().body(raw.toResponseBody(contentType)).build()
            }
            val collection = json.asJsonObject
            val members = collection.getAsJsonArray("member")
            var page = collection
            var currentUrl = request.url
            val visited = mutableSetOf(currentUrl.toString())
            while (true) {
                val next = nextLink(page) ?: break
                val url = currentUrl.resolve(next) ?: throw IOException("Invalid pagination URL")
                // Never forward credentials to a different origin or collection.
                if (url.scheme != request.url.scheme || url.host != request.url.host ||
                    url.port != request.url.port || url.encodedPath != request.url.encodedPath ||
                    !visited.add(url.toString()) || visited.size > 100) {
                    throw IOException("Unsafe or cyclic pagination URL")
                }
                chain.proceed(request.newBuilder().url(url).build()).use { response ->
                    if (!response.isSuccessful) throw IOException("Pagination failed: HTTP ${response.code}")
                    val text = response.body?.string() ?: throw IOException("Missing collection body")
                    page = JsonParser.parseString(text).asJsonObject
                    val items = page.getAsJsonArray("member") ?: throw IOException("Missing collection members")
                    members.addAll(items)
                }
                currentUrl = url
            }
            collection.remove("view")
            return first.newBuilder().body(collection.toString().toResponseBody(contentType)).build()
        } catch (error: RuntimeException) {
            throw IOException("Invalid JSON-LD collection", error)
        }
    }

    private fun nextLink(page: JsonObject): String? =
        page.getAsJsonObject("view")?.get("next")?.takeUnless { it.isJsonNull }?.asString
}
