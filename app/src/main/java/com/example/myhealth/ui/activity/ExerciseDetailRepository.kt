package com.example.myhealth.ui.activity

import com.example.myhealth.network.ApiClient
import com.example.myhealth.network.ApiService
import com.example.myhealth.network.SessionScope
import com.google.gson.JsonElement
import com.google.gson.JsonParseException
import com.google.gson.stream.MalformedJsonException
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import retrofit2.Call
import retrofit2.Response
import retrofit2.awaitResponse

interface ExerciseDetailSource {
    data class Exercise(val id: Int, val name: String, val description: String, val kcalPerHour: Int)
    suspend fun load(id: Int, session: String): Exercise
    suspend fun save(id: Int, durationMinutes: Int, session: String)
}

class ExerciseDetailRepository(
    private val api: ApiService = ApiClient.getApiService(),
    private val currentSession: () -> String? = { ApiClient.currentSessionId() },
) : ExerciseDetailSource {
    sealed class Failure(message: String, cause: Throwable? = null) : Exception(message, cause) {
        class Network(cause: IOException) : Failure("Exercise detail network failure", cause)
        class Http(val code: Int) : Failure("Exercise detail HTTP $code")
        class InvalidResponse(cause: Throwable? = null) : Failure("Invalid exercise detail response", cause)
        class SessionChanged : Failure("Exercise detail session changed")
    }

    override suspend fun load(id: Int, session: String): ExerciseDetailSource.Exercise {
        require(id > 0 && session.isNotBlank())
        checkActiveSession(session)
        val body = await(api.getExerciseCard(id, SessionScope(session)), session).body() ?: throw Failure.InvalidResponse()
        return try {
            fun integer(value: JsonElement?): Int {
                require(value != null && value.isJsonPrimitive && value.asJsonPrimitive.isNumber)
                return value.asBigDecimal.intValueExact()
            }
            require(integer(body.get("id")) == id)
            val name = body.get("name")
            require(name != null && name.isJsonPrimitive && name.asJsonPrimitive.isString && name.asString.isNotBlank())
            val description = body.get("description")
            require(description == null || description.isJsonNull || description.isJsonPrimitive && description.asJsonPrimitive.isString)
            val kcal = integer(body.get("kcalPerHour"))
            require(kcal >= 0)
            ExerciseDetailSource.Exercise(id, name.asString, description?.takeUnless { it.isJsonNull }?.asString.orEmpty(), kcal)
        } catch (error: RuntimeException) { throw Failure.InvalidResponse(error) }
    }

    override suspend fun save(id: Int, durationMinutes: Int, session: String) {
        require(id > 0 && durationMinutes in 1..1439 && session.isNotBlank())
        checkActiveSession(session)
        // Preserve the API's current-time contract: no invented date/timeZone fields.
        // Every 2xx is success, including 204 with no response body.
        await(api.saveExerciseSession(mapOf("exerciseId" to id, "duration" to durationMinutes), SessionScope(session)), session)
    }

    private suspend fun <T> await(call: Call<T>, session: String): Response<T> {
        val response = try { call.awaitResponse()
        } catch (error: CancellationException) { throw error
        } catch (error: JsonParseException) { checkActiveSession(session); throw Failure.InvalidResponse(error)
        } catch (error: MalformedJsonException) { checkActiveSession(session); throw Failure.InvalidResponse(error)
        } catch (error: IOException) { checkActiveSession(session); throw Failure.Network(error) }
        try {
            checkActiveSession(session)
            if (!response.isSuccessful) throw Failure.Http(response.code())
            return response
        } finally { response.errorBody()?.close() }
    }
    private suspend fun checkActiveSession(expected: String) {
        currentCoroutineContext().ensureActive()
        if (currentSession() != expected) throw Failure.SessionChanged()
    }
}
