package com.example.myhealth.network

import com.google.gson.JsonParser
import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import okio.Buffer
import java.io.IOException

class TokenRefreshClientTest {
    private fun client(code: Int, json: String): TokenRefreshClient {
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            assertEquals("https://example.test/api/token/refresh", request.url.toString())
            assertEquals("POST", request.method)
            assertNull(request.header("Authorization"))
            val buffer = Buffer()
            request.body!!.writeTo(buffer)
            assertEquals("rotate-me", JsonParser.parseString(buffer.readUtf8()).asJsonObject["refreshToken"].asString)
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(code).message("Test")
                .body(json.toResponseBody()).build()
        }.build()
        return TokenRefreshClient("https://example.test/", http)
    }
    @Test fun usesRefreshEndpointAndReadsRotatedPair() {
        assertEquals(SessionTokens("new", "next"), client(200, """{"token":"new","refreshToken":"next"}""").refresh("rotate-me"))
    }
    @Test fun onlyUnauthorizedInvalidatesSession() {
        assertNull(client(401, "{}").refresh("rotate-me"))
        listOf(400, 429, 500, 503).forEach { status ->
            assertThrows(IOException::class.java) { client(status, "{}").refresh("rotate-me") }
        }
    }
    @Test fun malformedSuccessIsNotAValidSession() {
        assertThrows(IOException::class.java) { client(200, "{}").refresh("rotate-me") }
    }
}
