package com.example.myhealth.ui.registration

import com.example.myhealth.models.RegisterRequest
import com.example.myhealth.network.ApiClient
import com.example.myhealth.network.ApiService
import com.example.myhealth.ui.login.LoginRepository
import com.example.myhealth.ui.login.LoginSource
import com.google.gson.JsonParseException
import com.google.gson.stream.MalformedJsonException
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import retrofit2.awaitResponse

interface RegistrationSource {
    suspend fun create(request: RegisterRequest): LoginSource.Credentials
}

class RegistrationRepository(private val api: ApiService = ApiClient.getApiService()) : RegistrationSource {
    sealed class Failure(message: String, cause: Throwable? = null) : Exception(message, cause) {
        class Network(cause: IOException) : Failure("Registration network failure", cause)
        class Http(val code: Int) : Failure("Registration HTTP $code")
        class InvalidResponse(cause: Throwable? = null) : Failure("Invalid registration response", cause)
    }
    override suspend fun create(request: RegisterRequest): LoginSource.Credentials {
        currentCoroutineContext().ensureActive()
        val response = try { api.createAccount(request).awaitResponse()
        } catch (error: CancellationException) { throw error
        } catch (error: JsonParseException) { throw Failure.InvalidResponse(error)
        } catch (error: MalformedJsonException) { throw Failure.InvalidResponse(error)
        } catch (error: IOException) { throw Failure.Network(error) }
        try {
            currentCoroutineContext().ensureActive()
            if (!response.isSuccessful) throw Failure.Http(response.code())
            return try { LoginRepository.decode(response.body() ?: throw Failure.InvalidResponse()) }
                catch (error: LoginRepository.Failure) { throw Failure.InvalidResponse(error) }
        } finally { response.errorBody()?.close() }
    }
}
