package com.example.myhealth.ui.activity

import com.example.myhealth.network.ApiClient
import com.example.myhealth.network.ApiService
import com.example.myhealth.network.SessionScope
import com.example.myhealth.ui.charts.ChartDateRange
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

interface ActivityDiarySource {
    data class Key(val source: String, val id: Int)
    data class Item(val key: Key, val name: String?, val exerciseType: Int?, val sourcePackage: String?,
        val startMs: Long, val endMs: Long, val durationSeconds: Long, val calories: Double?)
    data class Page(val items: List<Item>, val page: Int, val total: Int)
    suspend fun load(range: ChartDateRange, page: Int, session: String): Page
    suspend fun delete(key: Key, session: String)
}

class ActivityDiaryRepository(
    private val api: ApiService = ApiClient.getApiService(),
    private val currentSession: () -> String? = { ApiClient.currentSessionId() },
) : ActivityDiarySource {
    sealed class Failure(message: String, cause: Throwable? = null) : Exception(message, cause) {
        class Network(cause: IOException) : Failure("Activity diary network failure", cause)
        class Http(val code: Int) : Failure("Activity diary HTTP $code")
        class InvalidResponse(cause: Throwable? = null) : Failure("Invalid activity diary response", cause)
        class SessionChanged : Failure("Activity diary session changed")
    }
    override suspend fun load(range: ChartDateRange, page: Int, session: String): ActivityDiarySource.Page {
        require(page > 0 && session.isNotBlank())
        checkActive(session)
        val body = await(api.getActivityDiary(range.from.toString(), range.to.toString(), range.zone.id,
            page, SIZE, SessionScope(session)), session).body() ?: throw Failure.InvalidResponse()
        val result = try {
            val rows = body.member
            require(rows != null && rows.size <= SIZE && body.page == page && body.itemsPerPage == SIZE && body.totalItems >= 0)
            require(rows.size <= body.totalItems && (rows.isEmpty() || (page.toLong() - 1) * SIZE + rows.size <= body.totalItems))
            require(rows.isNotEmpty() || page > 1 || body.totalItems == 0)
            val keys = mutableSetOf<ActivityDiarySource.Key>()
            val items = rows.map { row ->
                require(row != null && row.id > 0 && row.source in setOf("manual", "watch"))
                require(row.endMs > row.startMs && row.durationSeconds > 0)
                val calories = row.calories
                require(calories == null || calories.isFinite() && calories >= 0)
                require(row.source != "watch" || calories == null)
                val key = ActivityDiarySource.Key(row.source, row.id)
                require(keys.add(key))
                ActivityDiarySource.Item(key, row.name, row.exerciseType, row.sourcePackage,
                    row.startMs, row.endMs, row.durationSeconds, row.calories)
            }
            ActivityDiarySource.Page(Collections.unmodifiableList(items), page, body.totalItems)
        } catch (error: RuntimeException) { throw Failure.InvalidResponse(error) }
        checkActive(session)
        return result
    }
    override suspend fun delete(key: ActivityDiarySource.Key, session: String) {
        require(key.id > 0 && key.source in setOf("manual", "watch") && session.isNotBlank())
        checkActive(session)
        await(api.deleteActivity(key.source, key.id, SessionScope(session)), session, allowMissing = true)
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
    companion object { const val SIZE = 30 }
}
