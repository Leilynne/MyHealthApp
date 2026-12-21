package com.example.myhealth.ui.profile

import com.example.myhealth.network.ApiService
import com.example.myhealth.network.SessionScope
import java.io.IOException
import java.time.LocalDate
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

class ProfileEditRepositoryTest {
    private val date = LocalDate.of(2000, 2, 29)
    private val profile = """{"name":"Fixture","email":"fixture@example.com","dateOfBirth":"$date","height":181,"targetWeight":72.5}"""
    private fun update(password: String? = null) = ProfileEditSource.Update("Fixture", date, 181, 72.5, password)
    private fun api(client: OkHttpClient) = Retrofit.Builder().baseUrl("https://fixture.invalid/").client(client)
        .addConverterFactory(GsonConverterFactory.create()).build().create(ApiService::class.java)
    private fun response(request: okhttp3.Request, json: String, code: Int = 200) = Response.Builder().request(request)
        .protocol(Protocol.HTTP_1_1).code(code).message("fixture").body(json.toResponseBody()).build()
    private fun close(client: OkHttpClient) { client.dispatcher.executorService.shutdown(); client.connectionPool.evictAll() }
    @Test fun loadAndMergePatchKeepScopedContractIsoDateAndOptionalPassword() = runBlocking {
        var password: String? = null
        val client = OkHttpClient.Builder().addInterceptor {
            val r = it.request(); assertEquals("A", r.tag(SessionScope::class.java)?.id)
            if (r.method == "GET") assertEquals("/api/user/current", r.url.encodedPath) else {
                assertEquals("PATCH", r.method); assertEquals("/api/user/edit", r.url.encodedPath)
                assertEquals("application/merge-patch+json", r.body!!.contentType()?.toString())
                val buffer = okio.Buffer(); r.body!!.writeTo(buffer)
                val body = com.google.gson.JsonParser.parseString(buffer.readUtf8()).asJsonObject
                assertEquals("Fixture", body.get("name").asString); assertEquals(date.toString(), body.get("dateOfBirth").asString)
                assertEquals(181, body.get("height").asInt); assertEquals(72.5, body.get("targetWeight").asDouble, 0.0)
                if (password == null) assertFalse(body.has("password")) else assertEquals(password, body.get("password").asString)
            }
            response(r, profile)
        }.build()
        try {
            val repo = ProfileEditRepository(api(client)) { "A" }
            assertEquals(date, repo.load("A").birthDate)
            repo.save(update(), "A"); password = "Fixture-password"; repo.save(update(password), "A")
        } finally { close(client) }
    }
    @Test fun invalidSuccessfulReplyCannotReportSaved() = runBlocking {
        var body = "{}"
        val client = OkHttpClient.Builder().addInterceptor { response(it.request(), body) }.build()
        try {
            val repo = ProfileEditRepository(api(client)) { "A" }
            for (json in listOf("{}", "bad-json", profile.replace("Fixture", "Other"), profile.replace("181", "180"), profile.replace("72.5", "73"), profile.replace("2000-02-29", "2000-03-01"))) {
                body = json; assertTrue(runCatching { repo.save(update(), "A") }.exceptionOrNull() is ProfileRepository.Failure.InvalidResponse)
            }
        } finally { close(client) }
    }
    @Test fun failuresRemainTypedAndEmptyBodyIsUnknown() = runBlocking {
        var code = 422; var offline = false
        val client = OkHttpClient.Builder().addInterceptor { if (offline) throw IOException("offline"); response(it.request(), "", code) }.build()
        try {
            val repo = ProfileEditRepository(api(client)) { "A" }
            assertEquals(422, (runCatching { repo.save(update(), "A") }.exceptionOrNull() as ProfileRepository.Failure.Http).code)
            code = 204; assertTrue(runCatching { repo.save(update(), "A") }.exceptionOrNull() is ProfileRepository.Failure.InvalidResponse)
            offline = true; assertTrue(runCatching { repo.save(update(), "A") }.exceptionOrNull() is ProfileRepository.Failure.Network)
        } finally { close(client) }
    }
    @Test fun sessionChangeBeforeAndAfterPatchRejectsResult() = runBlocking {
        var owner = "B"; var calls = 0
        val client = OkHttpClient.Builder().addInterceptor { calls++; owner = "B"; response(it.request(), profile) }.build()
        try {
            val repo = ProfileEditRepository(api(client)) { owner }
            assertTrue(runCatching { repo.save(update(), "A") }.exceptionOrNull() is ProfileRepository.Failure.SessionChanged); assertEquals(0, calls)
            owner = "A"; assertTrue(runCatching { repo.save(update(), "A") }.exceptionOrNull() is ProfileRepository.Failure.SessionChanged); assertEquals(1, calls)
        } finally { close(client) }
    }
    @Test fun cancellationCancelsPatchCall() = runBlocking {
        val gate = CountDownLatch(1); val started = CompletableDeferred<Unit>()
        val client = OkHttpClient.Builder().addInterceptor { started.complete(Unit); check(gate.await(5, TimeUnit.SECONDS)); response(it.request(), profile) }.build()
        try {
            val repo = ProfileEditRepository(api(client)) { "A" }; val job = async { repo.save(update("Fixture-password"), "A") }
            withTimeout(3000) { started.await() }; job.cancelAndJoin()
            assertTrue(client.dispatcher.runningCalls().all { it.isCanceled() })
        } finally { gate.countDown(); close(client) }
    }
}
