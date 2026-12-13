package com.example.myhealth.network

import com.example.myhealth.health.*
import com.google.gson.JsonParser
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test

class WatchHeartApiTest {
    @Test fun missingOptionalDeviceMetadataDoesNotProduceAnInvalidEmptyObject() {
        val record = HealthRecord("fitbit-id", "heart", HealthSync.FITBIT, 1796580000000, 1796580000000,
            1796580060000, null, null, null, null, null, samples = listOf(HealthSample(1796580000000, 72)))
        val request = ApiClient.getApiService().importWatchHeart(WatchHeartBatch("d8f12268-34fc-4b5c-9446-38b7f285b7ce",
            listOf(WatchHeartOperation.from(record).copy(sequence = 1))), SessionScope("session")).request()
        val bytes = Buffer(); request.body!!.writeTo(bytes)
        val json = JsonParser.parseString(bytes.readUtf8()).asJsonObject.getAsJsonArray("records")[0].asJsonObject
        assertFalse(json.has("device"))
        assertEquals(72, json.getAsJsonArray("samples")[0].asJsonObject.get("bpm").asInt)
    }
    @Test fun importPreservesMillisecondsSampleTimesAndScopedIdentity() {
        val record = HealthRecord("fitbit-id", "heart", HealthSync.FITBIT, 1796580000000, 1796580000000,
            1796580060000, "Fitbit", "Charge 6", 1, "+05:00", "+05:00", samples = listOf(HealthSample(1796580000000, 72)))
        val operation = WatchHeartOperation.from(record).copy(sequence = 99)
        val request = ApiClient.getApiService().importWatchHeart(WatchHeartBatch("d8f12268-34fc-4b5c-9446-38b7f285b7ce", listOf(operation)), SessionScope("session")).request()
        assertEquals("/api/watch-heart/import", request.url.encodedPath)
        assertEquals("application/json", request.body!!.contentType().toString())
        assertEquals("session", request.tag(SessionScope::class.java)?.id)
        val bytes = Buffer(); request.body!!.writeTo(bytes)
        val json = JsonParser.parseString(bytes.readUtf8()).asJsonObject.getAsJsonArray("records")[0].asJsonObject
        assertEquals(99L, json.get("sequence").asLong)
        assertEquals(record.start, json.get("startMs").asLong)
        assertEquals(record.end, json.get("endMs").asLong)
        assertEquals(72, json.getAsJsonArray("samples")[0].asJsonObject.get("bpm").asInt)
        assertFalse(json.has("systola"))
    }
}
