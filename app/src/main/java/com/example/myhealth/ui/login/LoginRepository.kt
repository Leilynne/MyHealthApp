package com.example.myhealth.ui.login

import com.example.myhealth.models.LoginRequest
import com.example.myhealth.network.ApiClient
import com.example.myhealth.network.ApiService
import com.google.gson.JsonObject
import com.google.gson.JsonParseException
import com.google.gson.stream.MalformedJsonException
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import retrofit2.awaitResponse

interface LoginSource {
    // Opaque credentials stay out of UiState, saved state and generated toString methods.
    class Credentials(val access: String, val refresh: String?)
    suspend fun authenticate(email: String, password: String): Credentials
}

class LoginRepository(private val api: ApiService = ApiClient.getApiService()) : LoginSource {
    sealed class Failure(message: String, cause: Throwable? = null) : Exception(message, cause) {
        class Network(cause: IOException) : Failure("Login network failure", cause)
        class Http(val code: Int) : Failure("Login HTTP $code")
        class InvalidResponse(cause: Throwable? = null) : Failure("Invalid login response", cause)
    }
    override suspend fun authenticate(email: String, password: String): LoginSource.Credentials {
        require(email.isNotBlank() && password.isNotEmpty())
        currentCoroutineContext().ensureActive()
        val response = try { api.authenticate(LoginRequest(email, password)).awaitResponse()
        } catch (error: CancellationException) { throw error
        } catch (error: JsonParseException) { throw Failure.InvalidResponse(error)
        } catch (error: MalformedJsonException) { throw Failure.InvalidResponse(error)
        } catch (error: IOException) { throw Failure.Network(error) }
        try {
            currentCoroutineContext().ensureActive()
            if (!response.isSuccessful) throw Failure.Http(response.code())
            val body = response.body() ?: throw Failure.InvalidResponse()
            return decode(body)
        } finally { response.errorBody()?.close() }
    }
    companion object {
        internal fun decode(body: JsonObject): LoginSource.Credentials = try {
            val access = body.get("token")
            require(access != null && access.isJsonPrimitive && access.asJsonPrimitive.isString)
            require(access.asString.isNotBlank() && access.asString.none { it.isWhitespace() })
            val refresh = body.get("refreshToken")?.takeUnless { it.isJsonNull }?.let {
                require(it.isJsonPrimitive && it.asJsonPrimitive.isString)
                require(it.asString.isEmpty() || it.asString.none { char -> char.isWhitespace() })
                it.asString
            }
            LoginSource.Credentials(access.asString, refresh)
        } catch (error: RuntimeException) { throw Failure.InvalidResponse(error) }
    }
}
