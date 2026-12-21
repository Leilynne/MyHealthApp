package com.example.myhealth.ui.notification

import com.example.myhealth.network.ApiClient
import com.example.myhealth.network.ApiService
import com.example.myhealth.network.SessionScope
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParseException
import com.google.gson.stream.MalformedJsonException
import java.io.IOException
import java.util.Collections
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import retrofit2.awaitResponse

/** Reads one page within the caller's login session. Navigation and search timing belong to the UI model. */
class MedicineCatalogRepository(
    private val api: ApiService = ApiClient.getApiService(),
    private val currentSession: () -> String? = { ApiClient.currentSessionId() },
) {
    data class Item(val id: Int, val name: String, val description: String?)
    data class Page(val items: List<Item>, val page: Int, val total: Int) {
        val hasNext: Boolean get() = page.toLong() * PAGE_SIZE < total
    }
    sealed class Failure(message: String, cause: Throwable? = null) : Exception(message, cause) {
        class Network(cause: IOException) : Failure("Medicine catalog network failure", cause)
        class Http(val code: Int) : Failure("Medicine catalog HTTP $code")
        class InvalidResponse(cause: Throwable? = null) : Failure("Invalid medicine catalog response", cause)
        class SessionChanged : Failure("Medicine catalog session changed")
    }

    /** Never silently switches to whichever account is logged in when the request completes. */
    suspend fun search(query: String, page: Int, sessionId: String): Page {
        require(page >= 1) { "Page must be positive" }
        require(sessionId.isNotBlank()) { "Session identity is required" }
        currentCoroutineContext().ensureActive()
        checkSession(sessionId)
        val name = query.trim()
        val filters = if (name.isEmpty()) emptyMap() else mapOf("name" to name)
        val response = try {
            api.getMedicineCatalogPage(page, PAGE_SIZE, filters, SessionScope(sessionId)).awaitResponse()
        } catch (error: CancellationException) { throw error
        } catch (error: JsonParseException) {
            checkSession(sessionId); throw Failure.InvalidResponse(error)
        } catch (error: MalformedJsonException) {
            checkSession(sessionId); throw Failure.InvalidResponse(error)
        } catch (error: IOException) {
            checkSession(sessionId); throw Failure.Network(error)
        }
        try {
            currentCoroutineContext().ensureActive()
            checkSession(sessionId)
            if (!response.isSuccessful) throw Failure.Http(response.code())
            val result = decode(response.body() ?: throw Failure.InvalidResponse(), page)
            currentCoroutineContext().ensureActive()
            checkSession(sessionId)
            return result
        } finally { response.errorBody()?.close() }
    }

    private fun checkSession(expected: String) {
        if (currentSession() != expected) throw Failure.SessionChanged()
    }
    private fun integer(value: JsonElement?): Int {
        require(value != null && value.isJsonPrimitive && value.asJsonPrimitive.isNumber)
        return value.asBigDecimal.intValueExact()
    }
    private fun decode(body: JsonObject, page: Int): Page = try {
        val total = integer(body.get("totalItems"))
        require(total >= 0)
        body.get("page")?.let { require(integer(it) == page) }
        body.get("itemsPerPage")?.let { require(integer(it) == PAGE_SIZE) }
        val member = body.get("member") ?: body.get("hydra:member")
        require(member != null && member.isJsonArray && member.asJsonArray.size() <= PAGE_SIZE)
        val ids = mutableSetOf<Int>()
        val items = member.asJsonArray.map { row ->
            require(row.isJsonObject)
            val id = integer(row.asJsonObject.get("id"))
            require(id > 0 && ids.add(id))
            val name = row.asJsonObject.get("name")
            require(name != null && name.isJsonPrimitive && name.asJsonPrimitive.isString)
            val description = row.asJsonObject.get("description")
            require(description == null || description.isJsonNull ||
                description.isJsonPrimitive && description.asJsonPrimitive.isString)
            Item(id, name.asString, description?.takeUnless { it.isJsonNull }?.asString)
        }
        require(items.size <= total && (items.isEmpty() || (page.toLong() - 1) * PAGE_SIZE + items.size <= total))
        require(items.isNotEmpty() || page > 1 || total == 0)
        Page(Collections.unmodifiableList(items), page, total)
    } catch (error: RuntimeException) { throw Failure.InvalidResponse(error) }

    companion object { const val PAGE_SIZE = 30 }
}
