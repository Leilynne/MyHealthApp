package com.example.myhealth.ui.notification

import com.example.myhealth.network.ApiClient
import com.example.myhealth.network.ApiService
import com.example.myhealth.network.SessionScope
import com.google.gson.JsonElement
import com.google.gson.JsonObject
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

interface MedicationScheduleSource {
    data class Item(val id: Int, val slot: MedicationTimeSlot, val medicineId: Int, val name: String, val description: String?)
    suspend fun load(owner: String): List<Item>
    suspend fun delete(id: Int, owner: String)
}

class MedicationScheduleRepository(
    private val api: ApiService = ApiClient.getApiService(),
    private val currentSession: () -> String? = { ApiClient.currentSessionId() },
) : MedicationScheduleSource {
    sealed class Failure(message: String, cause: Throwable? = null) : Exception(message, cause) {
        class Network(cause: IOException) : Failure("Medication schedule network failure", cause)
        class Http(val code: Int) : Failure("Medication schedule HTTP $code")
        class InvalidResponse(cause: Throwable? = null) : Failure("Invalid medication schedule response", cause)
        class SessionChanged : Failure("Medication schedule session changed")
    }
    override suspend fun load(owner: String): List<MedicationScheduleSource.Item> {
        require(owner.isNotBlank())
        var page = 1
        var total: Int? = null
        val result = mutableListOf<MedicationScheduleSource.Item>()
        val ids = mutableSetOf<Int>()
        do {
            checkActive(owner)
            val body = await(api.getMedicationSchedulePage(page, SIZE, SessionScope(owner)), owner).body()
                ?: throw Failure.InvalidResponse()
            try {
                val count = integer(body.get("totalItems") ?: body.get("hydra:totalItems"))
                require(count >= 0 && (total == null || total == count))
                total = count
                body.get("page")?.let { require(integer(it) == page) }
                body.get("itemsPerPage")?.let { require(integer(it) == SIZE) }
                val member = body.get("member") ?: body.get("hydra:member")
                require(member != null && member.isJsonArray)
                val expected = minOf(SIZE.toLong(), (count.toLong() - (page.toLong() - 1) * SIZE).coerceAtLeast(0)).toInt()
                require(member.asJsonArray.size() == expected)
                for (row in member.asJsonArray) {
                    require(row.isJsonObject)
                    val json = row.asJsonObject
                    val id = integer(json.get("medicationScheduleId"))
                    val medicine = integer(json.get("medicineId"))
                    require(id > 0 && medicine > 0 && ids.add(id))
                    val time = text(json, "timeOfDay")
                    val slot = MedicationTimeSlot.values().find { it.apiValue == time }
                    require(slot != null)
                    result += MedicationScheduleSource.Item(id, slot, medicine, text(json, "medicineName").orEmpty(), text(json, "medicineDescription"))
                }
            } catch (error: RuntimeException) { throw Failure.InvalidResponse(error) }
            checkActive(owner)
            page++
        } while (result.size < total!!)
        return Collections.unmodifiableList(result)
    }
    override suspend fun delete(id: Int, owner: String) {
        require(id > 0 && owner.isNotBlank())
        checkActive(owner)
        await(api.deleteMedicationScheduleEntry(id, SessionScope(owner)), owner, allowMissing = true)
    }
    private suspend fun <T> await(call: Call<T>, owner: String, allowMissing: Boolean = false): Response<T> {
        val response = try { call.awaitResponse()
        } catch (error: CancellationException) { throw error
        } catch (error: JsonParseException) { checkActive(owner); throw Failure.InvalidResponse(error)
        } catch (error: MalformedJsonException) { checkActive(owner); throw Failure.InvalidResponse(error)
        } catch (error: IOException) { checkActive(owner); throw Failure.Network(error) }
        try {
            checkActive(owner)
            if (!response.isSuccessful && !(allowMissing && response.code() == 404)) throw Failure.Http(response.code())
            return response
        } finally { response.errorBody()?.close() }
    }
    private suspend fun checkActive(owner: String) {
        currentCoroutineContext().ensureActive()
        if (currentSession() != owner) throw Failure.SessionChanged()
    }
    private fun integer(value: JsonElement?): Int {
        require(value != null && value.isJsonPrimitive && value.asJsonPrimitive.isNumber)
        return value.asBigDecimal.intValueExact()
    }
    private fun text(json: JsonObject, key: String): String? {
        val value = json.get(key)
        require(value == null || value.isJsonNull || value.isJsonPrimitive && value.asJsonPrimitive.isString)
        return value?.takeUnless { it.isJsonNull }?.asString
    }
    companion object { const val SIZE = 30 }
}
