package com.example.myhealth.health

import android.content.Context
import android.content.ContextWrapper
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WatchActivityOutboxTest {
    private fun isolated(): Context = object : ContextWrapper(InstrumentationRegistry.getInstrumentation().targetContext) {
        override fun getDatabasePath(name: String) = super.getDatabasePath("test_activity_$name")
        override fun getSharedPreferences(name: String, mode: Int) = super.getSharedPreferences("test_activity_$name", mode)
        override fun openOrCreateDatabase(name: String, mode: Int, factory: SQLiteDatabase.CursorFactory?) = SQLiteDatabase.openOrCreateDatabase(getDatabasePath(name), factory)
        override fun openOrCreateDatabase(name: String, mode: Int, factory: SQLiteDatabase.CursorFactory?, handler: DatabaseErrorHandler?) = SQLiteDatabase.openOrCreateDatabase(getDatabasePath(name).path, factory, handler)
        override fun deleteDatabase(name: String) = SQLiteDatabase.deleteDatabase(getDatabasePath(name))
    }
    private fun record(kind: String) = HealthRecord("fitbit-$kind", kind, HealthSync.FITBIT, 1796688000000, 1796691600000,
        1796691600000, "Fitbit", "Charge 6", 1, "+05:00", "+05:00", value = if (kind == "total") 100.0 else null,
        exerciseType = if (kind == "exercise") 79 else null, title = if (kind == "exercise") "Walking" else null)
    @Test fun optInDurabilityNewerVersionsAndTombstonesKeepIndependentSequences() {
        val context = isolated(); context.deleteDatabase("health_connect.db")
        val session = context.getSharedPreferences("MyHealthPrefs", 0)
        val settings = context.getSharedPreferences("health_connect", 0)
        session.edit().putString("auth_token", "fixture").putString("health_session_id", "owner").commit()
        settings.edit().clear().putBoolean("enabled", true).putString("owner", "owner").commit()
        try {
            var first: WatchActivityOperation
            HealthStore(context).use { store ->
                store.apply("total", false, listOf(HealthMutation(record("total"))), "cursor-one", 0)
                assertEquals(0L, store.pendingActivityCount())
                settings.edit().putString("activity_upload_owner", "owner").commit()
                store.seedActivityUpload(); first = store.pendingActivity().single()
                assertEquals(100.0, first.energyKcal!!, 0.0)
                store.apply("total", false, listOf(HealthMutation(record("total").copy(value = 120.0))), "cursor-two", 0)
                store.acknowledgeActivity(listOf(WatchActivityAcknowledgement(first.kind, first.recordId, first.sequence)))
                assertEquals(120.0, store.pendingActivity().single().energyKcal!!, 0.0)
                store.apply("exercise", false, listOf(HealthMutation(record("exercise"))), "exercise-cursor", 0)
                assertNull(store.pendingActivity().first { it.kind == "exercise" }.energyKcal)
                store.prune(Long.MAX_VALUE); assertEquals(2L, store.pendingActivityCount())
            }
            HealthStore(context).use { store ->
                val retry = store.pendingActivity(); assertEquals(2, retry.size)
                store.acknowledgeActivity(retry.map { WatchActivityAcknowledgement(it.kind, it.recordId, it.sequence) })
                assertEquals(0L, store.pendingActivityCount())
                store.apply("total", false, listOf(HealthMutation(deletedId = "fitbit-total")), "cursor-three", 0)
                val deletion = store.pendingActivity().single(); assertTrue(deletion.deleted); assertTrue(deletion.sequence > first.sequence)
                store.clear(); store.apply("exercise", false, listOf(HealthMutation(record("exercise"))), "cursor-four", 0)
                assertTrue(store.pendingActivity().single().sequence > deletion.sequence)
            }
        } finally { context.deleteDatabase("health_connect.db"); settings.edit().clear().commit(); session.edit().clear().commit() }
    }
    @Test fun versionTwoMigrationPreservesHeartQueueAndCachedRecords() {
        val context = isolated(); context.deleteDatabase("health_connect.db")
        try {
            context.openOrCreateDatabase("health_connect.db", 0, null).use { db ->
                db.execSQL("CREATE TABLE records (id TEXT PRIMARY KEY, kind TEXT NOT NULL, start_ms INTEGER NOT NULL, end_ms INTEGER NOT NULL, payload TEXT NOT NULL)")
                db.execSQL("CREATE TABLE state (name TEXT PRIMARY KEY, value TEXT NOT NULL)")
                db.execSQL("CREATE TABLE watch_outbox (sequence INTEGER PRIMARY KEY AUTOINCREMENT, record_id TEXT NOT NULL, payload TEXT NOT NULL)")
                db.execSQL("INSERT INTO records VALUES (?, ?, ?, ?, ?)", arrayOf("fitbit-total", "total", 1796688000000L, 1796691600000L, Gson().toJson(record("total"))))
                db.execSQL("INSERT INTO watch_outbox(record_id,payload) VALUES ('heart','{}')")
                db.version = 2
            }
            HealthStore(context).use { store ->
                assertEquals(1L, store.count("total")); assertEquals(1L, store.pendingHeartCount())
                assertEquals(0L, store.pendingActivityCount()); store.seedActivityUpload(); assertEquals(1L, store.pendingActivityCount())
                store.clearActivityQueue(); assertEquals(1L, store.pendingHeartCount())
            }
        } finally { context.deleteDatabase("health_connect.db") }
    }
}
