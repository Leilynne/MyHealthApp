package com.example.myhealth.health

data class WatchActivityOperation(
    val recordId: String, val kind: String, val sequence: Long, val sourcePackage: String,
    val deleted: Boolean = false, val startMs: Long? = null, val endMs: Long? = null,
    val modifiedMs: Long? = null, val exerciseType: Int? = null, val title: String? = null,
    val energyKcal: Double? = null
) {
    companion object {
        fun from(record: HealthRecord) = WatchActivityOperation(record.id, record.kind, 0, record.origin,
            startMs = record.start, endMs = record.end, modifiedMs = record.modified,
            exerciseType = record.exerciseType, title = record.title,
            energyKcal = if (record.kind == "total") record.value else null)
        fun deletion(id: String, kind: String) = WatchActivityOperation(id, kind, 0, HealthSync.FITBIT, deleted = true)
    }
}
data class WatchActivityBatch(val installationId: String, val records: List<WatchActivityOperation>)
data class WatchActivityAcknowledgement(val kind: String, val recordId: String, val sequence: Long)
data class WatchActivityReceipt(val installationId: String, val acknowledged: List<WatchActivityAcknowledgement>, val applied: Int)
data class ActivitySummaryDay(val date: String, val manualKcal: Double, val watchTotalKcal: Double?,
    val totalKcal: Double?, val hasWatchData: Boolean, val watchCoveredMs: Long, val dayMs: Long)
data class ActivitySummary(val timeZone: String, val days: List<ActivitySummaryDay>)
