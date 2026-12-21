package com.example.myhealth.ui.heart

import com.example.myhealth.health.HealthSync
import com.example.myhealth.health.WatchHeartSummary
import com.example.myhealth.models.HeartParameterRequest
import com.example.myhealth.network.ApiClient
import com.example.myhealth.network.ApiService
import com.example.myhealth.network.SessionScope
import com.example.myhealth.ui.charts.ChartDateRange
import com.google.gson.JsonParseException
import com.google.gson.stream.MalformedJsonException
import java.io.IOException
import java.time.Instant
import java.util.Collections
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import retrofit2.Call
import retrofit2.awaitResponse

interface HeartOverviewSource {
    data class Measurement(val arm: String, val heartbeat: Int, val systola: Int, val diastola: Int)
    sealed class Chart {
        data class Manual(val items: List<HeartDiarySource.Item>) : Chart()
        data class Watch(val summary: WatchHeartSummary) : Chart()
    }
    suspend fun chart(watch: Boolean, range: ChartDateRange, widthDp: Int, session: String): Chart
    suspend fun save(measurement: Measurement, session: String)
}

class HeartOverviewRepository(
    private val api: ApiService = ApiClient.getApiService(),
    private val currentSession: () -> String? = { ApiClient.currentSessionId() },
) : HeartOverviewSource {
    sealed class Failure(message: String, cause: Throwable? = null) : Exception(message, cause) {
        class Network(cause: IOException) : Failure("Heart overview network failure", cause)
        class Http(val code: Int) : Failure("Heart overview HTTP $code")
        class InvalidResponse(cause: Throwable? = null) : Failure("Invalid heart overview response", cause)
        class SessionChanged : Failure("Heart overview session changed")
    }
    override suspend fun chart(watch: Boolean, range: ChartDateRange, widthDp: Int, session: String): HeartOverviewSource.Chart {
        checkActive(session)
        if (watch) {
            val from = Instant.parse(range.datetimeFrom()).toEpochMilli()
            val to = Instant.parse(range.datetimeTo()).toEpochMilli()
            if (to - from > 366L * 86400000) throw Failure.Http(400)
            val result = await(api.getWatchHeartSummary(from, to, WatchHeartChartData.maxPoints(from, to, widthDp), HealthSync.FITBIT, SessionScope(session)), session)
            val valid = try { WatchHeartChartData.valid(result, from, to) } catch (_: RuntimeException) { false }
            if (!valid) throw Failure.InvalidResponse()
            return HeartOverviewSource.Chart.Watch(result.copy(points = Collections.unmodifiableList(result.points.toList())))
        }
        val rows = mutableListOf<HeartDiarySource.Item>()
        val ids = mutableSetOf<Int>()
        var total: Int? = null
        for (page in 1..100) {
            val body = await(api.getHeartDiaryPage(range.datetimeFrom(), range.datetimeTo(), page, 100, SessionScope(session)), session)
            val result = try { HeartDiaryRepository.decode(body, page, 100, range, checkRange = false) }
                catch (error: HeartDiaryRepository.Failure) { throw Failure.InvalidResponse(error) }
            if (total != null && total != result.total || result.items.isEmpty() && rows.size < result.total) throw Failure.InvalidResponse()
            total = result.total
            result.items.forEach { if (!ids.add(it.id)) throw Failure.InvalidResponse(); rows.add(it) }
            if (rows.size == total) {
                checkActive(session)
                return HeartOverviewSource.Chart.Manual(Collections.unmodifiableList(rows.filter { range.contains(it.datetime) }))
            }
        }
        throw Failure.InvalidResponse()
    }
    override suspend fun save(measurement: HeartOverviewSource.Measurement, session: String) {
        require(measurement.arm in listOf("left", "right") && measurement.heartbeat > 0 && measurement.systola > 0 && measurement.diastola > 0)
        checkActive(session)
        val row = await(api.saveOverviewHeart(HeartParameterRequest(measurement.arm, measurement.heartbeat, measurement.systola, measurement.diastola), SessionScope(session)), session)
        if (row.arm != measurement.arm || row.heartbeat != measurement.heartbeat || row.systola != measurement.systola || row.diastola != measurement.diastola) throw Failure.InvalidResponse()
    }
    private suspend fun <T : Any> await(call: Call<T>, session: String): T {
        val response = try { call.awaitResponse()
        } catch (error: CancellationException) { throw error
        } catch (error: JsonParseException) { checkActive(session); throw Failure.InvalidResponse(error)
        } catch (error: MalformedJsonException) { checkActive(session); throw Failure.InvalidResponse(error)
        } catch (error: IOException) { checkActive(session); throw Failure.Network(error) }
        try {
            checkActive(session)
            if (!response.isSuccessful) throw Failure.Http(response.code())
            return response.body() ?: throw Failure.InvalidResponse()
        } finally { response.errorBody()?.close() }
    }
    private suspend fun checkActive(session: String) {
        currentCoroutineContext().ensureActive()
        if (session.isBlank() || currentSession() != session) throw Failure.SessionChanged()
    }
}
