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
class WatchHeartOutboxTest {
    private fun isolated(): Context = object : ContextWrapper(InstrumentationRegistry.getInstrumentation().targetContext) {
        override fun getDatabasePath(name: String) = super.getDatabasePath("test_watch_$name")
        override fun getSharedPreferences(name: String, mode: Int) = super.getSharedPreferences("test_watch_$name", mode)
        override fun openOrCreateDatabase(name: String, mode: Int, factory: SQLiteDatabase.CursorFactory?) = SQLiteDatabase.openOrCreateDatabase(getDatabasePath(name), factory)
        override fun openOrCreateDatabase(name: String, mode: Int, factory: SQLiteDatabase.CursorFactory?, handler: DatabaseErrorHandler?) = SQLiteDatabase.openOrCreateDatabase(getDatabasePath(name).path, factory, handler)
        override fun deleteDatabase(name: String) = SQLiteDatabase.deleteDatabase(getDatabasePath(name))
    }
    private fun record() = HealthRecord("fitbit-heart", "heart", HealthSync.FITBIT, 1796580000000, 1796580060000,
        1796580060000, "Fitbit", "Charge 6", 1, "+05:00", "+05:00", samples = listOf(HealthSample(1796580000000, 72)))
    @Test fun durableQueueSurvivesRetryPruningAndConcurrentNewerUpdates() {
        val context = isolated()
        context.deleteDatabase("health_connect.db")
        val session = context.getSharedPreferences("MyHealthPrefs", 0)
        val settings = context.getSharedPreferences("health_connect", 0)
        session.edit().putString("auth_token", "fixture").putString("health_session_id", "session-one").commit()
        settings.edit().putBoolean("enabled", true).putString("owner", "session-one").putString("upload_owner", "session-one").commit()
        try {
            var oldSequence: Long
            HealthStore(context).use { store ->
                store.apply("heart", false, listOf(HealthMutation(record())), "cursor-1", 0)
                oldSequence = store.pendingHeart().single().sequence
                store.apply("heart", false, listOf(HealthMutation(record().copy(samples = listOf(HealthSample(1796580000000, 80))))), "cursor-2", 0)
                store.acknowledgeHeart(listOf(WatchHeartAcknowledgement("fitbit-heart", oldSequence)))
                assertEquals(80L, store.pendingHeart().single().samples!!.single().bpm)
                store.prune(Long.MAX_VALUE)
                assertEquals(0L, store.count("heart"))
                assertEquals(1L, store.pendingHeartCount())
            }
            HealthStore(context).use { store ->
                assertEquals("cursor-2", store.state("token:heart"))
                val retry = store.pendingHeart().single()
                assertTrue(retry.sequence > oldSequence)
                store.acknowledgeHeart(listOf(WatchHeartAcknowledgement(retry.recordId, retry.sequence)))
                assertEquals(0L, store.pendingHeartCount())
                store.apply("heart", false, listOf(HealthMutation(deletedId = "fitbit-heart")), "cursor-3", 0)
                assertTrue(store.pendingHeart().single().deleted)
                assertNull(store.pendingHeart().single().samples)
                val beforeClear = store.pendingHeart().single().sequence
                store.clear()
                store.apply("heart", false, listOf(HealthMutation(record())), "cursor-4", 0)
                assertTrue("The same installation must never reuse sequence numbers", store.pendingHeart().single().sequence > beforeClear)
                settings.edit().remove("upload_owner").commit()
                store.clearHeartQueue()
                store.apply("heart", false, listOf(HealthMutation(record())), "cursor-5", 0)
                assertEquals(0L, store.pendingHeartCount())
                assertEquals(1L, store.count("heart"))
            }
        } finally {
            context.deleteDatabase("health_connect.db")
            session.edit().clear().commit(); settings.edit().clear().commit()
        }
    }
    @Test fun versionOneDatabaseMigratesWithoutLosingExistingFitbitSamples() {
        val context = isolated()
        context.deleteDatabase("health_connect.db")
        try {
            context.openOrCreateDatabase("health_connect.db", 0, null).use { db ->
                db.execSQL("CREATE TABLE records (id TEXT PRIMARY KEY, kind TEXT NOT NULL, start_ms INTEGER NOT NULL, end_ms INTEGER NOT NULL, payload TEXT NOT NULL)")
                db.execSQL("CREATE TABLE state (name TEXT PRIMARY KEY,value TEXT NOT NULL)")
                db.execSQL("INSERT INTO records VALUES (?,?,?,?,?)", arrayOf("fitbit-heart", "heart", record().start, record().end, Gson().toJson(record())))
                db.version = 1
            }
            HealthStore(context).use { store ->
                assertEquals(1L, store.count("heart"))
                assertEquals(0L, store.pendingHeartCount())
                store.seedHeartUpload()
                assertEquals(72L, store.pendingHeart().single().samples!!.single().bpm)
            }
        } finally { context.deleteDatabase("health_connect.db") }
    }
}
