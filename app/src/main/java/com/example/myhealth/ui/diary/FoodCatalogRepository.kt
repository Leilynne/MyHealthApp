package com.example.myhealth.ui.diary

import com.example.myhealth.models.FoodItem
import com.example.myhealth.network.ApiClient
import com.example.myhealth.network.ApiService
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParseException
import com.google.gson.stream.MalformedJsonException
import java.io.IOException
import kotlinx.coroutines.CancellationException
import retrofit2.awaitResponse

/** Reads one server page. Search timing, page navigation and session ownership belong to the caller. */
class FoodCatalogRepository(private val api: ApiService = ApiClient.getApiService()) {
    companion object {
        const val PAGE_SIZE = 30
    }

    data class Page(val items: List<FoodItem>, val page: Int, val total: Int) {
        val hasNext: Boolean get() = page.toLong() * PAGE_SIZE < total
    }

    sealed class Failure(message: String, cause: Throwable? = null) : Exception(message, cause) {
        class Network(cause: IOException) : Failure("Food catalog network failure", cause)
        class Http(val code: Int) : Failure("Food catalog HTTP $code")
        class InvalidResponse(cause: Throwable? = null) : Failure("Invalid food catalog response", cause)
    }

    /** Uses the shared client's pagination, authorization and token refresh interceptors. */
    suspend fun search(query: String, page: Int = 1, scope: com.example.myhealth.network.SessionScope? = null): Page {
        require(page >= 1) { "Page must be positive" }
        val name = query.trim()
        val filters = if (name.isEmpty()) emptyMap() else mapOf("name" to name)
        val response = try {
            api.getFoodCatalogPage(page, PAGE_SIZE, filters, scope).awaitResponse()
        } catch (error: CancellationException) {
            throw error
        } catch (error: JsonParseException) {
            throw Failure.InvalidResponse(error)
        } catch (error: MalformedJsonException) {
            throw Failure.InvalidResponse(error)
        } catch (error: IOException) {
            throw Failure.Network(error)
        }
        if (!response.isSuccessful) {
            response.errorBody()?.close()
            throw Failure.Http(response.code())
        }
        return decode(response.body() ?: throw Failure.InvalidResponse(), page)
    }

    private fun decode(body: JsonObject, page: Int): Page = try {
        val totalValue = body.get("totalItems")
        require(totalValue != null && totalValue.isJsonPrimitive && totalValue.asJsonPrimitive.isNumber)
        val total = totalValue.asBigDecimal.intValueExact()
        require(total >= 0)
        val member = body.get("member")
        require(member != null && member.isJsonArray && member.asJsonArray.size() <= PAGE_SIZE)
        val gson = Gson()
        val ids = mutableSetOf<Int>()
        val items = member.asJsonArray.map { row ->
            require(row.isJsonObject)
            val id = row.asJsonObject.get("id")
            val name = row.asJsonObject.get("name")
            require(id != null && id.isJsonPrimitive && id.asJsonPrimitive.isNumber &&
                id.asBigDecimal.intValueExact() > 0)
            require(ids.add(id.asInt)) // LazyColumn keys must identify one product per page.
            require(name != null && name.isJsonPrimitive && name.asJsonPrimitive.isString)
            gson.fromJson(row, FoodItem::class.java)
        }
        Page(items, page, total)
    } catch (error: RuntimeException) {
        throw Failure.InvalidResponse(error)
    }
}
