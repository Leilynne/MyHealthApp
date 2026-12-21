package com.example.myhealth.ui.diary

import com.example.myhealth.models.FoodRequest
import com.example.myhealth.network.ApiClient
import com.example.myhealth.network.ApiService
import com.example.myhealth.network.SessionScope
import com.google.gson.JsonParseException
import com.google.gson.stream.MalformedJsonException
import java.io.IOException
import kotlinx.coroutines.CancellationException
import retrofit2.Call
import retrofit2.awaitResponse

interface ProductSource {
    enum class Kind(val collection: String) { BRAND("brand"), CATEGORY("category") }
    data class Option(val id: Int, val name: String)
    suspend fun initialOption(kind: Kind, session: String): Option
    suspend fun create(request: FoodRequest, session: String): Int
}

class ProductRepository(private val api: ApiService = ApiClient.getApiService()) : ProductSource {
    sealed class Failure(message: String, cause: Throwable? = null) : Exception(message, cause) {
        class Network(cause: IOException) : Failure("Product network failure", cause)
        class Http(val code: Int) : Failure("Product HTTP $code")
        class InvalidResponse(cause: Throwable? = null) : Failure("Invalid product response", cause)
    }

    override suspend fun initialOption(kind: ProductSource.Kind, session: String): ProductSource.Option {
        val body = await(api.getProductOptions(kind.collection, 1, 30, SessionScope(session)))
        return try {
            val total = body.get("totalItems")
            require(total != null && total.isJsonPrimitive && total.asJsonPrimitive.isNumber && total.asBigDecimal.intValueExact() > 0)
            val rows = body.getAsJsonArray("member")
            require(rows.size() in 1..30)
            val first = rows[0].asJsonObject
            val id = first.get("id")
            val name = first.get("name")
            require(id.isJsonPrimitive && id.asJsonPrimitive.isNumber && id.asBigDecimal.intValueExact() > 0)
            require(name.isJsonPrimitive && name.asJsonPrimitive.isString)
            ProductSource.Option(id.asInt, name.asString)
        } catch (error: RuntimeException) {
            throw Failure.InvalidResponse(error)
        }
    }

    override suspend fun create(request: FoodRequest, session: String): Int {
        val food = await(api.createProduct(request, SessionScope(session)))
        if (food.id <= 0) throw Failure.InvalidResponse()
        return food.id
    }

    private suspend fun <T : Any> await(call: Call<T>): T {
        val response = try {
            call.awaitResponse()
        } catch (error: CancellationException) { throw error
        } catch (error: JsonParseException) { throw Failure.InvalidResponse(error)
        } catch (error: MalformedJsonException) { throw Failure.InvalidResponse(error)
        } catch (error: IOException) { throw Failure.Network(error) }
        if (!response.isSuccessful) {
            response.errorBody()?.close()
            throw Failure.Http(response.code())
        }
        return response.body() ?: throw Failure.InvalidResponse()
    }
}
