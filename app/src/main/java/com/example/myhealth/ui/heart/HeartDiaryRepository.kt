package com.example.myhealth.ui.heart

import com.example.myhealth.network.ApiClient
import com.example.myhealth.network.ApiService
import com.example.myhealth.network.SessionScope
import com.example.myhealth.time.ApiDateTime
import com.example.myhealth.ui.charts.ChartDateRange
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParseException
import com.google.gson.stream.MalformedJsonException
import java.io.IOException
import java.util.Collections
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import retrofit2.Call
import retrofit2.Response
import retrofit2.awaitResponse

interface HeartDiarySource {
    data class Item(val id: Int, val arm: String?, val heartbeat: Int, val systola: Int, val diastola: Int, val datetime: String)
    data class Page(val items: List<Item>, val page: Int, val total: Int)
    suspend fun load(range: ChartDateRange, page: Int, session: String): Page
    suspend fun delete(id: Int, session: String)
}

class HeartDiaryRepository(
    private val api: ApiService = ApiClient.getApiService(),
    private val currentSession: () -> String? = { ApiClient.currentSessionId() },
) : HeartDiarySource {
    sealed class Failure(message: String, cause: Throwable? = null) : Exception(message, cause) {
        class Network(cause: IOException) : Failure("Heart diary network failure", cause)
        class Http(val code: Int) : Failure("Heart diary HTTP $code")
        class InvalidResponse(cause: Throwable? = null) : Failure("Invalid heart diary response", cause)
        class SessionChanged : Failure("Heart diary session changed")
    }
    override suspend fun load(range: ChartDateRange, page: Int, session: String): HeartDiarySource.Page {
        require(page > 0 && session.isNotBlank())
        checkActive(session)
        val body = await(api.getHeartDiaryPage(range.datetimeFrom(), range.datetimeTo(), page, SIZE, SessionScope(session)), session).body()
            ?: throw Failure.InvalidResponse()
        val result = decode(body, page, SIZE, range)
        checkActive(session)
        return result
    }
    override suspend fun delete(id: Int, session: String) {
        require(id > 0 && session.isNotBlank())
        checkActive(session)
        await(api.deleteHeartDiaryEntry(id, SessionScope(session)), session, allowMissing = true)
    }
    private suspend fun <T> await(call: Call<T>, session: String, allowMissing: Boolean = false): Response<T> {
        val response = try { call.awaitResponse()
        } catch (error: CancellationException) { throw error
        } catch (error: JsonParseException) { checkActive(session); throw Failure.InvalidResponse(error)
        } catch (error: MalformedJsonException) { checkActive(session); throw Failure.InvalidResponse(error)
        } catch (error: IOException) { checkActive(session); throw Failure.Network(error) }
        try {
            checkActive(session)
            if (!response.isSuccessful && !(allowMissing && response.code() == 404)) throw Failure.Http(response.code())
            return response
        } finally { response.errorBody()?.close() }
    }
    private suspend fun checkActive(expected: String) {
        currentCoroutineContext().ensureActive()
        if (currentSession() != expected) throw Failure.SessionChanged()
    }
    companion object {
        const val SIZE = 30
        /** Shared with the streaming PDF reader; never copies rows through saved state. */
        internal fun decode(body: JsonObject, page: Int, size: Int, range: ChartDateRange, checkRange: Boolean = true): HeartDiarySource.Page = try {
            fun integer(value: JsonElement?): Int {
                require(value != null && value.isJsonPrimitive && value.asJsonPrimitive.isNumber)
                return value.asBigDecimal.intValueExact()
            }
            val total = integer(body.get("totalItems"))
            require(total >= 0)
            body.get("page")?.let { require(integer(it) == page) }
            body.get("itemsPerPage")?.let { require(integer(it) == size) }
            val member = body.get("member") ?: body.get("hydra:member")
            require(member != null && member.isJsonArray && member.asJsonArray.size() <= size)
            val ids = mutableSetOf<Int>()
            val items = member.asJsonArray.map { row ->
                require(row.isJsonObject)
                val id = integer(row.asJsonObject.get("id"))
                require(id > 0 && ids.add(id))
                val arm = row.asJsonObject.get("arm")
                require(arm == null || arm.isJsonNull || arm.isJsonPrimitive && arm.asJsonPrimitive.isString)
                val heartbeat = integer(row.asJsonObject.get("heartbeat"))
                val systola = integer(row.asJsonObject.get("systola"))
                val diastola = integer(row.asJsonObject.get("diastola"))
                require(heartbeat > 0 && systola > 0 && diastola > 0)
                val datetime = row.asJsonObject.get("datetime")
                require(datetime != null && datetime.isJsonPrimitive && datetime.asJsonPrimitive.isString)
                ApiDateTime.parse(datetime.asString)
                require(!checkRange || range.contains(datetime.asString))
                HeartDiarySource.Item(id, arm?.takeUnless { it.isJsonNull }?.asString, heartbeat, systola, diastola, datetime.asString)
            }
            require(items.size <= total && (items.isEmpty() || (page.toLong() - 1) * size + items.size <= total))
            require(items.isNotEmpty() || page > 1 || total == 0)
            HeartDiarySource.Page(Collections.unmodifiableList(items), page, total)
        } catch (error: RuntimeException) { throw Failure.InvalidResponse(error) }
    }
}
