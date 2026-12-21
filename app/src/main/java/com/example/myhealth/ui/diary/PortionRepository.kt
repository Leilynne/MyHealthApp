package com.example.myhealth.ui.diary

import com.example.myhealth.network.ApiClient
import com.example.myhealth.network.ApiService
import com.example.myhealth.network.SessionScope
import com.google.gson.JsonParseException
import com.google.gson.stream.MalformedJsonException
import java.io.IOException
import kotlinx.coroutines.CancellationException
import retrofit2.Call
import retrofit2.Response
import retrofit2.awaitResponse

interface PortionSource {
    data class Food(val id: Int, val name: String, val calories: Int,
        val proteins: Double, val fats: Double, val carbs: Double)
    suspend fun food(id: Int, session: String): Food
    suspend fun save(request: AddFoodIntakeRequest, session: String)
}

class PortionRepository(private val api: ApiService = ApiClient.getApiService()) : PortionSource {
    sealed class Failure(message: String, cause: Throwable? = null) : Exception(message, cause) {
        class Network(cause: IOException) : Failure("Portion network failure", cause)
        class Http(val code: Int) : Failure("Portion HTTP $code")
        class InvalidResponse(cause: Throwable? = null) : Failure("Invalid portion response", cause)
    }
    override suspend fun food(id: Int, session: String): PortionSource.Food {
        val food = await(api.getPortionFood(id, SessionScope(session))).body() ?: throw Failure.InvalidResponse()
        val name: String? = food.name
        if (food.id != id || food.id <= 0 || name.isNullOrBlank() || food.calories < 0 ||
            listOf(food.proteins, food.fats, food.carbohydrates).any { !it.isFinite() || it < 0 }) {
            throw Failure.InvalidResponse()
        }
        return PortionSource.Food(food.id, name, food.calories, food.proteins, food.fats, food.carbohydrates)
    }
    override suspend fun save(request: AddFoodIntakeRequest, session: String) {
        // The existing write contract accepts every successful HTTP status, including an empty 204.
        await(api.savePortion(request, SessionScope(session)))
    }
    private suspend fun <T> await(call: Call<T>): Response<T> {
        val response = try { call.awaitResponse()
        } catch (error: CancellationException) { throw error
        } catch (error: JsonParseException) { throw Failure.InvalidResponse(error)
        } catch (error: MalformedJsonException) { throw Failure.InvalidResponse(error)
        } catch (error: IOException) { throw Failure.Network(error) }
        if (!response.isSuccessful) {
            response.errorBody()?.close()
            throw Failure.Http(response.code())
        }
        return response
    }
}
