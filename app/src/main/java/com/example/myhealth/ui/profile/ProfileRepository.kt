package com.example.myhealth.ui.profile

import com.example.myhealth.network.ApiClient
import com.example.myhealth.network.ApiService
import com.example.myhealth.network.SessionScope
import com.google.gson.JsonObject
import com.google.gson.JsonParseException
import com.google.gson.stream.MalformedJsonException
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import retrofit2.awaitResponse

interface ProfileSource {
    data class Profile(val name: String?, val email: String?, val birthDate: LocalDate?, val height: Int, val targetWeight: Double)
    suspend fun load(session: String): Profile
}

class ProfileRepository(
    private val api: ApiService = ApiClient.getApiService(),
    private val currentSession: () -> String? = { ApiClient.currentSessionId() },
) : ProfileSource {
    sealed class Failure(message: String, cause: Throwable? = null) : Exception(message, cause) {
        class Network(cause: IOException) : Failure("Profile network failure", cause)
        class Http(val code: Int) : Failure("Profile HTTP $code")
        class InvalidResponse(cause: Throwable? = null) : Failure("Invalid profile response", cause)
        class SessionChanged : Failure("Profile session changed")
    }
    override suspend fun load(session: String): ProfileSource.Profile {
        checkActive(session)
        val response = try { api.getProfile(SessionScope(session)).awaitResponse()
        } catch (error: CancellationException) { throw error
        } catch (error: JsonParseException) { checkActive(session); throw Failure.InvalidResponse(error)
        } catch (error: MalformedJsonException) { checkActive(session); throw Failure.InvalidResponse(error)
        } catch (error: IOException) { checkActive(session); throw Failure.Network(error) }
        try {
            checkActive(session)
            if (!response.isSuccessful) throw Failure.Http(response.code())
            val body = response.body() ?: throw Failure.InvalidResponse()
            val result = decode(body)
            checkActive(session)
            return result
        } finally { response.errorBody()?.close() }
    }
    companion object {
        internal fun decode(body: JsonObject): ProfileSource.Profile = try {
            fun text(key: String, required: Boolean = true): String? {
                require(!required || body.has(key))
                val value = body.get(key) ?: return null
                if (value.isJsonNull) return null
                require(value.isJsonPrimitive && value.asJsonPrimitive.isString)
                return value.asString
            }
            val height = body.get("height")
            val weight = body.get("targetWeight")
            require(height != null && height.isJsonPrimitive && height.asJsonPrimitive.isNumber)
            require(weight != null && weight.isJsonPrimitive && weight.asJsonPrimitive.isNumber)
            val heightValue = height.asBigDecimal.intValueExact()
            val weightValue = weight.asDouble
            require(heightValue >= 0 && weightValue.isFinite() && weightValue >= 0)
            val date = text("dateOfBirth", required = false)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            ProfileSource.Profile(text("name"), text("email"), date, heightValue, weightValue)
        } catch (error: RuntimeException) { throw Failure.InvalidResponse(error) }
    }
    private suspend fun checkActive(expected: String) {
        currentCoroutineContext().ensureActive()
        if (expected.isBlank() || currentSession() != expected) throw Failure.SessionChanged()
    }
}
