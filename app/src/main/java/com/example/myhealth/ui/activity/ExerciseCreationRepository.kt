package com.example.myhealth.ui.activity

import com.example.myhealth.network.ApiClient
import com.example.myhealth.network.ApiService
import com.example.myhealth.network.SessionScope
import com.google.gson.JsonParseException
import com.google.gson.stream.MalformedJsonException
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import retrofit2.awaitResponse

data class ExerciseDraft(val name: String, val description: String, val kcalPerHour: Int)

class ExerciseCreationRepository(
    private val api: ApiService = ApiClient.getApiService(),
    private val currentSession: () -> String? = { ApiClient.currentSessionId() },
) {
    sealed class Failure(message: String, cause: Throwable? = null) : Exception(message, cause) {
        class Network(cause: IOException) : Failure("Exercise creation network failure", cause)
        class Http(val code: Int) : Failure("Exercise creation HTTP $code")
        class InvalidResponse(cause: Throwable? = null) : Failure("Invalid exercise creation response", cause)
        class SessionChanged : Failure("Exercise creation session changed")
    }

    suspend fun create(draft: ExerciseDraft, session: String): Int {
        require(session.isNotBlank())
        currentCoroutineContext().ensureActive()
        checkSession(session)
        val response = try {
            api.createExercise(mapOf("name" to draft.name, "description" to draft.description,
                "kcalPerHour" to draft.kcalPerHour), SessionScope(session)).awaitResponse()
        } catch (error: CancellationException) { throw error
        } catch (error: JsonParseException) { checkSession(session); throw Failure.InvalidResponse(error)
        } catch (error: MalformedJsonException) { checkSession(session); throw Failure.InvalidResponse(error)
        } catch (error: IOException) { checkSession(session); throw Failure.Network(error) }
        try {
            currentCoroutineContext().ensureActive()
            checkSession(session)
            if (!response.isSuccessful) throw Failure.Http(response.code())
            return response.body()?.id?.takeIf { it > 0 } ?: throw Failure.InvalidResponse()
        } finally { response.errorBody()?.close() }
    }

    private fun checkSession(expected: String) {
        if (currentSession() != expected) throw Failure.SessionChanged()
    }
}
