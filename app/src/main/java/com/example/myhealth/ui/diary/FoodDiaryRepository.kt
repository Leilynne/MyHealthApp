package com.example.myhealth.ui.diary

import com.example.myhealth.network.ApiClient
import com.example.myhealth.network.ApiService
import com.example.myhealth.network.SessionScope
import com.google.gson.Gson
import com.google.gson.JsonParseException
import com.google.gson.stream.MalformedJsonException
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import retrofit2.Call
import retrofit2.Response
import retrofit2.awaitResponse

interface FoodDiarySource {
    data class Entry(val id: Int, val type: String, val foodId: Int, val name: String, val amount: Int, val date: LocalDate)
    data class Nutrition(val calories: Double, val proteins: Double, val fats: Double, val carbs: Double)
    data class MealTotal(val nutrition: Nutrition? = null, val failed: Boolean = false)
    data class Nutrients(val calories: Int?, val proteins: Double, val fats: Double, val carbs: Double)
    suspend fun entries(date: LocalDate, session: String): List<Entry>
    suspend fun meals(entries: List<Entry>, session: String): Map<String, MealTotal>
    suspend fun nutrients(from: LocalDate, to: LocalDate, session: String): Nutrients
    suspend fun delete(id: Int, session: String)
}

class FoodDiaryRepository(private val api: ApiService = ApiClient.getApiService(),
    private val foods: PortionSource = PortionRepository(api)) : FoodDiarySource {
    sealed class Failure(message: String, cause: Throwable? = null) : Exception(message, cause) {
        class Network(cause: IOException) : Failure("Food diary network failure", cause)
        class Http(val code: Int) : Failure("Food diary HTTP $code")
        class InvalidResponse(cause: Throwable? = null) : Failure("Invalid food diary response", cause)
    }
    override suspend fun entries(date: LocalDate, session: String): List<FoodDiarySource.Entry> {
        val rows = mutableListOf<FoodDiarySource.Entry>()
        val ids = mutableSetOf<Int>()
        var page = 1
        while (true) {
            val body = await(api.getFoodDiaryPage(date.toString(), page, 30, SessionScope(session))).body()
                ?: throw Failure.InvalidResponse()
            val total: Int
            val members: List<FoodDiarySource.Entry>
            try {
                val totalValue = body.get("totalItems")
                require(totalValue.isJsonPrimitive && totalValue.asJsonPrimitive.isNumber)
                total = totalValue.asBigDecimal.intValueExact()
                require(total >= 0)
                val array = body.getAsJsonArray("member")
                require(array.size() <= 30)
                members = array.map { json ->
                    require(json.isJsonObject)
                    val dto = Gson().fromJson(json, FoodIntakeItem::class.java)
                    require(dto.id > 0 && dto.foodId > 0 && dto.amount > 0 &&
                        dto.type in setOf("breakfast", "lunch", "dinner") && dto.foodName != null)
                    val day = dto.date?.let(LocalDate::parse) ?: date
                    require(day == date && ids.add(dto.id))
                    FoodDiarySource.Entry(dto.id, dto.type, dto.foodId, dto.foodName, dto.amount, day)
                }
                if (page.toLong() * 30 < total) require(members.isNotEmpty())
            } catch (error: RuntimeException) { throw Failure.InvalidResponse(error) }
            rows.addAll(members)
            if (page.toLong() * 30 >= total) return rows.toList()
            page++
        }
    }
    override suspend fun meals(entries: List<FoodDiarySource.Entry>, session: String): Map<String, FoodDiarySource.MealTotal> = supervisorScope {
        val permits = Semaphore(4)
        val results = entries.map { it.foodId }.distinct().map { id ->
            async {
                val food = try { permits.withPermit { foods.food(id, session) } } catch (error: CancellationException) { throw error
                } catch (_: PortionRepository.Failure) { null }
                id to food
            }
        }.awaitAll().toMap()
        entries.groupBy { it.type }.mapValues { (_, meal) ->
            if (meal.any { results[it.foodId] == null }) FoodDiarySource.MealTotal(failed = true)
            else {
                var calories = 0.0; var proteins = 0.0; var fats = 0.0; var carbs = 0.0
                meal.forEach { entry ->
                    val food = results.getValue(entry.foodId)!!
                    val dto = com.example.myhealth.models.FoodItem().apply {
                        this.calories = food.calories; this.proteins = food.proteins
                        this.fats = food.fats; carbohydrates = food.carbs
                    }
                    val portion = NutritionTotals.portion(dto, entry.amount.toDouble())
                    calories += portion.calories; proteins += portion.proteins
                    fats += portion.fats; carbs += portion.carbohydrates
                }
                FoodDiarySource.MealTotal(FoodDiarySource.Nutrition(calories, proteins, fats, carbs))
            }
        }
    }
    override suspend fun nutrients(from: LocalDate, to: LocalDate, session: String): FoodDiarySource.Nutrients {
        val dto = await(api.getDiaryNutrients(from.toString(), to.toString(), SessionScope(session))).body()
            ?: throw Failure.InvalidResponse()
        if (dto.totalCalories?.let { it < 0 } == true ||
            listOf(dto.totalProteins, dto.totalFats, dto.totalCarbohydrates).any { !it.isFinite() || it < 0 }) {
            throw Failure.InvalidResponse()
        }
        return FoodDiarySource.Nutrients(dto.totalCalories, dto.totalProteins.toDouble(), dto.totalFats.toDouble(), dto.totalCarbohydrates.toDouble())
    }
    override suspend fun delete(id: Int, session: String) {
        await(api.deleteDiaryEntry(id, SessionScope(session)), allowNotFound = true)
    }
    private suspend fun <T> await(call: Call<T>, allowNotFound: Boolean = false): Response<T> {
        val response = try { call.awaitResponse()
        } catch (error: CancellationException) { throw error
        } catch (error: JsonParseException) { throw Failure.InvalidResponse(error)
        } catch (error: MalformedJsonException) { throw Failure.InvalidResponse(error)
        } catch (error: IOException) { throw Failure.Network(error) }
        if (!response.isSuccessful) {
            response.errorBody()?.close()
            if (!allowNotFound || response.code() != 404) throw Failure.Http(response.code())
        }
        return response
    }
}
