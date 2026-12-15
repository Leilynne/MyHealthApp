package com.example.myhealth.health

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.google.gson.Gson

/** Source records stay separate from manually entered diary entries. */
data class HealthSample(val time: Long, val bpm: Long)
data class HealthRecord(
    val id: String, val kind: String, val origin: String,
    val start: Long, val end: Long, val modified: Long,
    val manufacturer: String?, val model: String?, val deviceType: Int?,
    val startOffset: String?, val endOffset: String?,
    val value: Double? = null, val samples: List<HealthSample> = emptyList(),
    val exerciseType: Int? = null, val title: String? = null
)
data class HealthMutation(val record: HealthRecord? = null, val deletedId: String? = null)
data class HealthDay(val date: String, val steps: Long?, val activeKcal: Double?, val totalKcal: Double?)

class HealthStore(private val context: Context) : SQLiteOpenHelper(context, "health_connect.db", null, 3) {
    private val gson = Gson()
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE records (id TEXT PRIMARY KEY, kind TEXT NOT NULL, start_ms INTEGER NOT NULL, end_ms INTEGER NOT NULL, payload TEXT NOT NULL)")
        db.execSQL("CREATE INDEX records_kind_time ON records(kind,end_ms)")
        db.execSQL("CREATE TABLE state (name TEXT PRIMARY KEY, value TEXT NOT NULL)")
        createOutbox(db)
        createActivityOutbox(db)
    }
    private fun createOutbox(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE watch_outbox (sequence INTEGER PRIMARY KEY AUTOINCREMENT, record_id TEXT NOT NULL, payload TEXT NOT NULL)")
        db.execSQL("CREATE INDEX watch_outbox_record ON watch_outbox(record_id,sequence)")
    }
    private fun createActivityOutbox(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE activity_outbox (sequence INTEGER PRIMARY KEY AUTOINCREMENT, kind TEXT NOT NULL, record_id TEXT NOT NULL, payload TEXT NOT NULL)")
        db.execSQL("CREATE INDEX activity_outbox_record ON activity_outbox(kind,record_id,sequence)")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) createOutbox(db)
        if (oldVersion < 3) createActivityOutbox(db)
    }
    fun state(name: String): String? = readableDatabase.rawQuery("SELECT value FROM state WHERE name=?", arrayOf(name)).use {
        if (it.moveToFirst()) it.getString(0) else null
    }
    fun putState(name: String, value: String) {
        writableDatabase.insertWithOnConflict("state", null, ContentValues().apply {
            put("name", name); put("value", value)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }
    fun forgetKinds(kinds: Set<String>) {
        if (kinds.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            kinds.forEach { kind ->
                db.delete("records", "kind=?", arrayOf(kind))
                db.delete("state", "name=?", arrayOf("token:$kind"))
            }
            kinds.filter { it == "exercise" || it == "total" }.forEach { db.delete("activity_outbox", "kind=?", arrayOf(it)) }
            if ("heart" in kinds) db.delete("watch_outbox", null, null)
            // Never display aggregate values after a permission change.
            db.delete("state", "name=?", arrayOf("day"))
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }
    fun apply(kind: String, reset: Boolean, changes: List<HealthMutation>, token: String, cutoff: Long) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val activityUpload = (kind == "exercise" || kind == "total") && WatchActivitySync.enabled(context)
            if (reset && activityUpload) {
                val present = mutableSetOf<String>()
                changes.forEach { c -> c.record?.let { if (it.end >= cutoff) present.add(it.id) }; c.deletedId?.let { present.remove(it) } }
                db.rawQuery("SELECT id FROM records WHERE kind=? AND end_ms>=?", arrayOf(kind, cutoff.toString())).use { cursor ->
                    while (cursor.moveToNext()) if (cursor.getString(0) !in present) enqueueActivity(WatchActivityOperation.deletion(cursor.getString(0), kind))
                }
            }
            val upload = kind == "heart" && WatchHeartSync.enabled(context)
            if (reset && upload) {
                val present = mutableSetOf<String>()
                changes.forEach { change ->
                    change.record?.let { if (it.end >= cutoff) present.add(it.id) }
                    change.deletedId?.let { present.remove(it) }
                }
                db.rawQuery("SELECT id FROM records WHERE kind='heart' AND end_ms>=?", arrayOf(cutoff.toString())).use { cursor ->
                    while (cursor.moveToNext()) if (cursor.getString(0) !in present)
                        enqueue(WatchHeartOperation.deletion(cursor.getString(0)))
                }
            }
            if (reset) db.delete("records", "kind=?", arrayOf(kind))
            changes.forEach { change ->
                if (activityUpload) {
                    change.deletedId?.let { enqueueActivity(WatchActivityOperation.deletion(it, kind)) }
                    change.record?.let { enqueueActivity(WatchActivityOperation.from(it)) }
                }
                if (upload) {
                    change.deletedId?.let { enqueue(WatchHeartOperation.deletion(it)) }
                    change.record?.let { enqueue(WatchHeartOperation.from(it)) }
                }
                change.deletedId?.let { db.delete("records", "id=?", arrayOf(it)) }
                change.record?.let { record ->
                    if (record.end >= cutoff) db.insertWithOnConflict("records", null, ContentValues().apply {
                        put("id", record.id); put("kind", record.kind)
                        put("start_ms", record.start); put("end_ms", record.end)
                        put("payload", gson.toJson(record))
                    }, SQLiteDatabase.CONFLICT_REPLACE)
                    else db.delete("records", "id=?", arrayOf(record.id))
                }
            }
            db.delete("records", "end_ms<?", arrayOf(cutoff.toString()))
            putState("token:$kind", token)
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }
    fun records(kind: String, limit: Int = 20): List<HealthRecord> = readableDatabase.rawQuery(
        "SELECT payload FROM records WHERE kind=? ORDER BY end_ms DESC LIMIT ?", arrayOf(kind, limit.toString())
    ).use { cursor -> buildList { while (cursor.moveToNext()) add(gson.fromJson(cursor.getString(0), HealthRecord::class.java)) } }
    fun count(kind: String): Long = readableDatabase.rawQuery("SELECT COUNT(*) FROM records WHERE kind=?", arrayOf(kind)).use {
        it.moveToFirst(); it.getLong(0)
    }
    fun prune(cutoff: Long) { writableDatabase.delete("records", "end_ms<?", arrayOf(cutoff.toString())) }
    fun day(): HealthDay? = state("day")?.let { gson.fromJson(it, HealthDay::class.java) }
    fun saveDay(day: HealthDay) = putState("day", gson.toJson(day))
    private fun enqueue(operation: WatchHeartOperation) {
        writableDatabase.insertOrThrow("watch_outbox", null, ContentValues().apply {
            put("record_id", operation.recordId); put("payload", gson.toJson(operation))
        })
    }
    fun seedHeartUpload() {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.rawQuery("SELECT payload FROM records WHERE kind='heart' ORDER BY end_ms", null).use { cursor ->
                while (cursor.moveToNext()) enqueue(WatchHeartOperation.from(gson.fromJson(cursor.getString(0), HealthRecord::class.java)))
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }
    fun pendingHeart(): List<WatchHeartOperation> = readableDatabase.rawQuery(
        "SELECT o.sequence,o.payload FROM watch_outbox o JOIN (SELECT MAX(sequence) AS latest FROM watch_outbox GROUP BY record_id) newest ON newest.latest=o.sequence ORDER BY o.sequence LIMIT 100", null
    ).use { cursor -> buildList {
        var samples = 0
        var bytes = 0
        while (cursor.moveToNext()) {
            val payload = cursor.getString(1)
            val operation = gson.fromJson(payload, WatchHeartOperation::class.java).copy(sequence = cursor.getLong(0))
            val count = operation.samples?.size ?: 0
            require(count <= 5000 && payload.toByteArray().size < 1900000) { "Source heart-rate record exceeds the import limit" }
            if (samples + count > 10000 || bytes + payload.toByteArray().size > 1900000) break
            add(operation); samples += count; bytes += payload.toByteArray().size
        }
    } }
    fun acknowledgeHeart(acknowledged: List<WatchHeartAcknowledgement>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            acknowledged.forEach { db.delete("watch_outbox", "record_id=? AND sequence<=?", arrayOf(it.recordId, it.sequence.toString())) }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }
    fun pendingHeartCount(): Long = readableDatabase.rawQuery("SELECT COUNT(DISTINCT record_id) FROM watch_outbox", null).use { it.moveToFirst(); it.getLong(0) }
    fun clearHeartQueue() { writableDatabase.delete("watch_outbox", null, null) }
    private fun enqueueActivity(operation: WatchActivityOperation) {
        writableDatabase.insertOrThrow("activity_outbox", null, ContentValues().apply {
            put("kind", operation.kind); put("record_id", operation.recordId); put("payload", gson.toJson(operation))
        })
    }
    fun seedActivityUpload() {
        val db = writableDatabase; db.beginTransaction()
        try {
            db.rawQuery("SELECT payload FROM records WHERE kind IN ('exercise','total') ORDER BY end_ms", null).use { c ->
                while (c.moveToNext()) enqueueActivity(WatchActivityOperation.from(gson.fromJson(c.getString(0), HealthRecord::class.java)))
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }
    fun pendingActivity(): List<WatchActivityOperation> = readableDatabase.rawQuery(
        "SELECT o.sequence,o.payload FROM activity_outbox o JOIN (SELECT MAX(sequence) latest FROM activity_outbox GROUP BY kind,record_id) newest ON newest.latest=o.sequence ORDER BY o.sequence LIMIT 1000", null
    ).use { c -> buildList {
        var bytes = 0
        while (c.moveToNext()) {
            val payload = c.getString(1); val size = payload.toByteArray().size
            require(size < 1900000) { "Activity record exceeds import limit" }
            if (bytes + size > 1900000) break
            add(gson.fromJson(payload, WatchActivityOperation::class.java).copy(sequence = c.getLong(0))); bytes += size
        }
    } }
    fun acknowledgeActivity(acknowledged: List<WatchActivityAcknowledgement>) {
        val db = writableDatabase; db.beginTransaction()
        try {
            acknowledged.forEach { db.delete("activity_outbox", "kind=? AND record_id=? AND sequence<=?", arrayOf(it.kind, it.recordId, it.sequence.toString())) }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }
    fun pendingActivityCount(): Long = readableDatabase.rawQuery("SELECT COUNT(*) FROM (SELECT kind,record_id FROM activity_outbox GROUP BY kind,record_id)", null).use { it.moveToFirst(); it.getLong(0) }
    fun clearActivityQueue() { writableDatabase.delete("activity_outbox", null, null) }
    fun clear() {
        writableDatabase.beginTransaction()
        try {
            writableDatabase.delete("records", null, null)
            writableDatabase.delete("state", null, null)
            writableDatabase.delete("watch_outbox", null, null)
            writableDatabase.delete("activity_outbox", null, null)
            writableDatabase.setTransactionSuccessful()
        } finally { writableDatabase.endTransaction() }
    }
}
