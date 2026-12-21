package com.example.myhealth.ui.profile

import com.example.myhealth.network.ApiClient
import com.example.myhealth.network.ApiService
import com.example.myhealth.network.SessionScope
import com.example.myhealth.ui.profile.ProfileRepository.Failure
import com.google.gson.JsonParseException
import com.google.gson.stream.MalformedJsonException
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import retrofit2.awaitResponse

interface ProfileEditSource : ProfileSource {
    // Deliberately not a data class: generated toString must not include the optional password.
    class Update(val name: String, val birthDate: LocalDate, val height: Int, val targetWeight: Double, val password: String?)
    suspend fun save(update: Update, session: String)
}

class ProfileEditRepository(
    private val api: ApiService = ApiClient.getApiService(),
    private val currentSession: () -> String? = { ApiClient.currentSessionId() },
) : ProfileEditSource {
    private val reader = ProfileRepository(api, currentSession)
    override suspend fun load(session: String) = reader.load(session)
    override suspend fun save(update: ProfileEditSource.Update, session: String) {
        require(update.name.length >= 2 && update.height > 0 && update.targetWeight.isFinite() && update.targetWeight > 0)
        require(update.password == null || update.password.length >= 8)
        checkActive(session)
        val body = mutableMapOf<String, Any>("name" to update.name, "dateOfBirth" to update.birthDate.toString(),
            "height" to update.height, "targetWeight" to update.targetWeight)
        update.password?.let { body["password"] = it }
        val response = try { api.updateProfile(body, SessionScope(session)).awaitResponse()
        } catch (error: CancellationException) { throw error
        } catch (error: JsonParseException) { checkActive(session); throw Failure.InvalidResponse(error)
        } catch (error: MalformedJsonException) { checkActive(session); throw Failure.InvalidResponse(error)
        } catch (error: IOException) { checkActive(session); throw Failure.Network(error) }
        try {
            checkActive(session)
            if (!response.isSuccessful) throw Failure.Http(response.code())
            val profile = ProfileRepository.decode(response.body() ?: throw Failure.InvalidResponse())
            if (profile.name != update.name || profile.birthDate != update.birthDate || profile.height != update.height || profile.targetWeight != update.targetWeight) throw Failure.InvalidResponse()
            checkActive(session)
        } finally { response.errorBody()?.close() }
    }
    private suspend fun checkActive(expected: String) {
        currentCoroutineContext().ensureActive()
        if (expected.isBlank() || currentSession() != expected) throw Failure.SessionChanged()
    }
}
