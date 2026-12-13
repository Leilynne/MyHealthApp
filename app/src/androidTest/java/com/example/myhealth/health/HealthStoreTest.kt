package com.example.myhealth.health

import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HealthStoreTest {
    @Test fun replayUpdatesDeletesAndRevokedPermissions() {
        val context = object : ContextWrapper(InstrumentationRegistry.getInstrumentation().targetContext) {
            override fun getDatabasePath(name: String) = super.getDatabasePath("test_hc_$name")
            override fun openOrCreateDatabase(name: String, mode: Int, factory: android.database.sqlite.SQLiteDatabase.CursorFactory?): android.database.sqlite.SQLiteDatabase =
                android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(getDatabasePath(name), factory)
            override fun openOrCreateDatabase(name: String, mode: Int, factory: android.database.sqlite.SQLiteDatabase.CursorFactory?, handler: android.database.DatabaseErrorHandler?): android.database.sqlite.SQLiteDatabase =
                android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(getDatabasePath(name).path, factory, handler)
            override fun deleteDatabase(name: String) = android.database.sqlite.SQLiteDatabase.deleteDatabase(getDatabasePath(name))
        }
        context.deleteDatabase("health_connect.db")
        HealthStore(context).use { store ->
            val row = HealthRecord("id", "steps", HealthSync.FITBIT, 10, 20, 30, "Fitbit", "Charge 6", 1,
                "+05:00", "+05:00", value = 12.0)
            store.apply("steps", true, listOf(HealthMutation(row)), "cursor1", 0)
            store.apply("steps", false, listOf(HealthMutation(row.copy(value = 18.0))), "cursor2", 0)
            store.apply("steps", false, listOf(HealthMutation(row.copy(value = 18.0))), "cursor2", 0)
            assertEquals(1L, store.count("steps"))
            assertEquals(18.0, store.records("steps").single().value!!, 0.0)
            assertEquals("cursor2", store.state("token:steps"))
            assertEquals(HealthSync.FITBIT, store.records("steps").single().origin)
            store.apply("steps", false, listOf(HealthMutation(deletedId = "id")), "cursor3", 0)
            assertEquals(0L, store.count("steps"))
            store.apply("steps", false, listOf(HealthMutation(row)), "cursor4", 0)
            store.saveDay(HealthDay("2026-12-13", 12, null, 100.0))
            store.forgetKinds(setOf("steps"))
            assertEquals(0L, store.count("steps"))
            assertNull(store.state("token:steps"))
            assertNull(store.day())
            store.apply("steps", true, listOf(HealthMutation(row)), "cursor5", 21)
            assertEquals(0L, store.count("steps"))
            store.clear()
            assertNull(store.state("token:steps"))
        }
        context.deleteDatabase("health_connect.db")
    }
}
