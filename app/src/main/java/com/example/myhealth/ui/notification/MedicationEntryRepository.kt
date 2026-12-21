package com.example.myhealth.ui.notification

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

class MedicationEntryRepository(
    private val api: ApiService = ApiClient.getApiService(),
    private val currentSession: () -> String? = { ApiClient.currentSessionId() },
) {
    sealed class Failure(message: String, cause: Throwable? = null) : Exception(message, cause) {
        class Network(cause: IOException) : Failure("Medication entry network failure", cause)
        class Http(val code: Int) : Failure("Medication entry HTTP $code")
        class InvalidResponse(cause: Throwable? = null) : Failure("Invalid medication entry response", cause)
        class SessionChanged : Failure("Medication entry session changed")
    }

    suspend fun save(medicineId: Int, slot: String, owner: String): Int {
        require(medicineId > 0 && slot in setOf("morning", "noon", "evening") && owner.isNotBlank())
        currentCoroutineContext().ensureActive()
        checkSession(owner)
        val response = try {
            api.createMedicationEntry(MedicationScheduleRequest(slot, medicineId), SessionScope(owner)).awaitResponse()
        } catch (error: CancellationException) { throw error
        } catch (error: JsonParseException) { checkSession(owner); throw Failure.InvalidResponse(error)
        } catch (error: MalformedJsonException) { checkSession(owner); throw Failure.InvalidResponse(error)
        } catch (error: IOException) { checkSession(owner); throw Failure.Network(error) }
        try {
            currentCoroutineContext().ensureActive()
            checkSession(owner)
            if (!response.isSuccessful) throw Failure.Http(response.code())
            val id = try {
                val body = requireNotNull(response.body())
                fun integer(key: String): Int {
                    val value = body.get(key)
                    require(value != null && value.isJsonPrimitive && value.asJsonPrimitive.isNumber)
                    return value.asBigDecimal.intValueExact()
                }
                val id = integer("medicationScheduleId")
                require(id > 0 && integer("medicineId") == medicineId)
                val time = body.get("timeOfDay")
                require(time != null && time.isJsonPrimitive && time.asJsonPrimitive.isString && time.asString == slot)
                id
            } catch (error: RuntimeException) { throw Failure.InvalidResponse(error) }
            currentCoroutineContext().ensureActive()
            checkSession(owner)
            return id
        } finally { response.errorBody()?.close() }
    }

    private fun checkSession(expected: String) {
        if (currentSession() != expected) throw Failure.SessionChanged()
    }
}
