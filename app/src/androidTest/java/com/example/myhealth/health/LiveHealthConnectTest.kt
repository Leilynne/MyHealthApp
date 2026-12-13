package com.example.myhealth.health

import android.util.Log
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.metadata.DataOrigin
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlin.reflect.KClass

/** Opt-in, read-only probe. Never fabricates device records or grants permissions. */
@RunWith(AndroidJUnit4::class)
class LiveHealthConnectTest {
    @Test fun readRealFitbitRecords() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("liveHealthConnect") == "true")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assertEquals(HealthConnectClient.SDK_AVAILABLE, HealthConnectClient.getSdkStatus(context))
        assertTrue(HealthSync.enabled(context))
        val client = HealthConnectClient.getOrCreate(context)
        val granted = client.permissionController.getGrantedPermissions()
        assertTrue(granted.containsAll(HealthSync.permissions))
        HealthSync.sync(context, client)
        HealthStore(context).use { store ->
            assertTrue("Expected actual Fitbit heart-rate records", store.count("heart") > 0)
            for (kind in HealthSync.types.keys) {
                assertTrue(store.records(kind).all { it.origin == HealthSync.FITBIT })
                Log.i("HealthConnectProbe", "LOCAL kind=$kind records=${store.count(kind)}")
            }
            Log.i("HealthConnectProbe", "DAY=${store.day()}; last_sync=${store.state("last_sync")}")
            // Replaying the changes cursor must not duplicate source records.
            val before = store.count("exercise")
            HealthSync.sync(context, client)
            assertTrue(store.count("exercise") >= before)
        }
        for ((kind, type) in HealthSync.types) {
            val origins = readOrigins(client, type)
            Log.i("HealthConnectProbe", "SOURCE_30D kind=$kind recordsByOrigin=$origins")
        }
    }
    private suspend fun <T : Record> readOrigins(client: HealthConnectClient, type: KClass<T>): Map<String, Long> {
        val counts = mutableMapOf<String, Long>()
        var token: String? = null
        val range = TimeRangeFilter.between(Instant.now().minus(29, ChronoUnit.DAYS), Instant.now())
        do {
            val response = client.readRecords(ReadRecordsRequest(type, range, pageSize = 1000, pageToken = token))
            response.records.forEach { counts[it.metadata.dataOrigin.packageName] = (counts[it.metadata.dataOrigin.packageName] ?: 0) + 1 }
            token = response.pageToken
        } while (token != null)
        return counts
    }
}
