package com.example.myhealth.network

import com.example.myhealth.health.*
import com.google.gson.JsonParser
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test

class WatchActivityApiTest {
    @Test fun workoutHasNoEnergyAndTotalEnergyStaysAnIndependentRecord() {
        val workout = HealthRecord("workout", "exercise", HealthSync.FITBIT, 1796688000000, 1796691600000,
            1796691600000, null, null, null, null, null, value = 999.0, exerciseType = 79, title = "Walking")
        val energy = workout.copy(id = "energy", kind = "total", value = 120.5, exerciseType = null, title = null)
        val call = ApiClient.getApiService().importWatchActivity(WatchActivityBatch("d8f12268-34fc-4b5c-9446-38b7f285b7ce",
            listOf(WatchActivityOperation.from(workout).copy(sequence = 1), WatchActivityOperation.from(energy).copy(sequence = 2))), SessionScope("session"))
        val request = call.request(); val bytes = Buffer(); request.body!!.writeTo(bytes)
        val records = JsonParser.parseString(bytes.readUtf8()).asJsonObject.getAsJsonArray("records")
        assertEquals("/api/watch-activity/import", request.url.encodedPath)
        assertFalse(records[0].asJsonObject.has("energyKcal"))
        assertEquals(120.5, records[1].asJsonObject.get("energyKcal").asDouble, 0.0)
        assertEquals("session", request.tag(SessionScope::class.java)?.id)
    }
    @Test fun diaryAndDeletionKeepTheAccountAndSourceInTheRequest() {
        val api = ApiClient.getApiService()
        val request = api.getActivityDiary("2026-12-08", "2026-12-14", "Asia/Yekaterinburg", 2, 30, SessionScope("owner")).request()
        assertEquals("Asia/Yekaterinburg", request.url.queryParameter("timeZone"))
        assertEquals("2", request.url.queryParameter("page"))
        assertEquals("owner", request.tag(SessionScope::class.java)?.id)
        assertEquals("/api/activity-diary/watch/15", api.deleteActivity("watch", 15, SessionScope("owner")).request().url.encodedPath)
    }
}
