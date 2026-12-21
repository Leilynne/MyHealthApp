package com.example.myhealth.ui.activity

import com.example.myhealth.models.FoodItem
import com.example.myhealth.models.WeightParameterResponse
import com.example.myhealth.network.ApiClient
import com.example.myhealth.network.ApiService
import com.example.myhealth.network.SessionScope
import com.example.myhealth.time.ApiDateTime
import com.example.myhealth.ui.charts.ChartDateRange
import com.example.myhealth.ui.diary.FoodIntakeItem
import com.google.gson.JsonParseException
import com.google.gson.stream.MalformedJsonException
import java.io.IOException
import java.time.LocalDate
import java.time.ZoneId
import java.util.Collections
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import retrofit2.Call
import retrofit2.awaitResponse

interface ActivityOverviewSource {
    data class Profile(val height: Int, val targetWeight: Double?)
    data class Energy(val calories: Double?, val manualOnly: Boolean)
    data class Point(@JvmField val label: String, @JvmField val datetime: String,
        @JvmField val spent: Double, @JvmField val consumed: Double, @JvmField val weight: Double,
        @JvmField val spentKnown: Boolean, @JvmField val manualOnly: Boolean)
    data class Chart(@JvmField val weightMode: Boolean, @JvmField val points: List<Point>)
    suspend fun profile(session: String): Profile
    suspend fun energy(day: LocalDate, zone: ZoneId, session: String): Energy
    suspend fun chart(weight: Boolean, range: ChartDateRange, session: String): Chart
    suspend fun saveWeight(weight: Double, session: String)
}

class ActivityOverviewRepository(
    private val api: ApiService = ApiClient.getApiService(),
    private val currentSession: () -> String? = { ApiClient.currentSessionId() },
) : ActivityOverviewSource {
    sealed class Failure(message: String, cause: Throwable? = null) : Exception(message, cause) {
        class Network(cause: IOException) : Failure("Overview network failure", cause)
        class Http(val code: Int) : Failure("Overview HTTP $code")
        class InvalidResponse(cause: Throwable? = null) : Failure("Invalid overview response", cause)
        class SessionChanged : Failure("Overview session changed")
    }
    override suspend fun profile(session: String): ActivityOverviewSource.Profile {
        checkActive(session)
        val user = await(api.getOverviewUser(SessionScope(session)), session)
        return decode {
            require(user.height >= 0 && user.targetWeight.isFinite() && user.targetWeight >= 0)
            ActivityOverviewSource.Profile(user.height, user.targetWeight.takeIf { it > 0 })
        }
    }
    override suspend fun saveWeight(weight: Double, session: String) {
        require(weight.isFinite() && weight > 0 && weight <= Int.MAX_VALUE)
        checkActive(session)
        val row = await(api.saveOverviewWeight(mapOf("weight" to weight), SessionScope(session)), session)
        decode { require(row.weight.isFinite() && row.weight > 0); ApiDateTime.parse(row.datetime) }
    }
    override suspend fun energy(day: LocalDate, zone: ZoneId, session: String): ActivityOverviewSource.Energy {
        checkActive(session)
        val summary = try { await(api.getActivitySummary(day.toString(), day.toString(), zone.id, SessionScope(session)), session)
        } catch (error: Failure.Http) {
            if (error.code != 404) throw error
            val old = await(api.getOverviewToday(day.toString(), zone.id, SessionScope(session)), session)
            return decode {
                val field = old.get("totalTodayKcal")
                require(field != null && field.isJsonPrimitive && field.asJsonPrimitive.isNumber)
                val value = field.asBigDecimal.intValueExact()
                require(value >= 0)
                ActivityOverviewSource.Energy(value.toDouble(), true)
            }
        }
        return decode {
            ActivityChartData.caloriesWithSummary(day, day, summary, emptyList(), emptyMap(), zone)
            val value = summary.days.single()
            ActivityOverviewSource.Energy(value.totalKcal, !value.hasWatchData)
        }
    }
    override suspend fun chart(weight: Boolean, range: ChartDateRange, session: String): ActivityOverviewSource.Chart = coroutineScope {
        checkActive(session)
        val data = if (weight) {
            val rows = pages(session) { page ->
                val body = await(api.getOverviewWeights(range.datetimeFrom(), range.datetimeTo(), page, 100, SessionScope(session)), session)
                body.totalItems to body.member
            }
            decode {
                val ids = mutableSetOf<Int>()
                rows.forEach { require(it != null && it.id > 0 && ids.add(it.id) && it.weight.isFinite() && it.weight > 0); ApiDateTime.parse(it.datetime) }
                ActivityChartData.weights(rows, range)
            }
        } else {
            val mealsJob = async {
                pages(session) { page ->
                    val body = await(api.getOverviewMeals(range.from.toString(), range.to.toString(), page, 100, SessionScope(session)), session)
                    body.totalItems to body.member
                }.also { rows -> decode {
                    val ids = mutableSetOf<Int>()
                    rows.forEach { require(it != null && it.id > 0 && ids.add(it.id) && it.foodId > 0 && it.amount > 0); LocalDate.parse(it.date) }
                } }
            }
            val energyJob = async {
                try { await(api.getActivitySummary(range.from.toString(), range.to.toString(), range.zone.id, SessionScope(session)), session) }
                catch (error: Failure.Http) { if (error.code == 404) null else throw error }
            }
            val meals = mealsJob.await()
            val permits = Semaphore(4)
            val foods = meals.map { it.foodId }.distinct().map { id -> async {
                permits.withPermit {
                    checkActive(session)
                    val food = await(api.getPortionFood(id, SessionScope(session)), session)
                    decode { require(food.id == id && food.calories >= 0) }
                    id to food
                }
            } }.awaitAll().toMap()
            val summary = energyJob.await()
            if (summary != null) decode { ActivityChartData.caloriesWithSummary(range.from, range.to, summary, meals, foods, range.zone) }
            else {
                val sessions = pages(session) { page ->
                    val body = await(api.getOverviewSessions(range.datetimeFrom(), range.datetimeTo(), page, 100, SessionScope(session)), session)
                    body.totalItems to body.member
                }
                decode {
                    sessions.forEach { require(it != null && it.totalKcal >= 0); ApiDateTime.parse(it.performedAt) }
                    ActivityChartData.calories(range.from, range.to, sessions, meals, foods, range.zone)
                }
            }
        }
        checkActive(session)
        ActivityOverviewSource.Chart(data.weightMode, Collections.unmodifiableList(data.points.map {
            ActivityOverviewSource.Point(it.label, it.datetime, it.spent, it.consumed, it.weight, it.spentKnown, it.manualOnly)
        }))
    }
    private suspend fun <T> pages(session: String, fetch: suspend (Int) -> Pair<Int, List<T>?>): List<T> {
        val rows = mutableListOf<T>()
        var expected: Int? = null
        for (page in 1..100) {
            checkActive(session)
            val (total, members) = fetch(page)
            if (total < 0 || expected != null && expected != total || members == null || members.size > 100 ||
                rows.size.toLong() + members.size > total || members.isEmpty() && rows.size < total) throw Failure.InvalidResponse()
            expected = total; rows.addAll(members)
            if (rows.size == total) return rows
        }
        throw Failure.InvalidResponse()
    }
    private inline fun <T> decode(block: () -> T): T = try { block() } catch (error: RuntimeException) { throw Failure.InvalidResponse(error) }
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
