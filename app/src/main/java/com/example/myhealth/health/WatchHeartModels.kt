package com.example.myhealth.health

data class WatchHeartDevice(val manufacturer: String?, val model: String?, val type: Int?)
data class WatchHeartSample(val timeMs: Long, val bpm: Long)
data class WatchHeartOperation(
    val recordId: String, val sequence: Long, val sourcePackage: String,
    val deleted: Boolean = false, val startMs: Long? = null, val endMs: Long? = null,
    val modifiedMs: Long? = null, val device: WatchHeartDevice? = null,
    val samples: List<WatchHeartSample>? = null
) {
    companion object {
        fun from(record: HealthRecord) = if (record.samples.isEmpty()) deletion(record.id, record.origin) else
            WatchHeartOperation(record.id, 0, record.origin, startMs = record.start, endMs = record.end,
                modifiedMs = record.modified, device = if (record.manufacturer == null && record.model == null && record.deviceType == null)
                    null else WatchHeartDevice(record.manufacturer, record.model, record.deviceType),
                samples = record.samples.map { WatchHeartSample(it.time, it.bpm) })
        fun deletion(id: String, origin: String = HealthSync.FITBIT) = WatchHeartOperation(id, 0, origin, deleted = true)
    }
}
data class WatchHeartBatch(val installationId: String, val records: List<WatchHeartOperation>)
data class WatchHeartAcknowledgement(val recordId: String, val sequence: Long)
data class WatchHeartReceipt(val installationId: String, val acknowledged: List<WatchHeartAcknowledgement>, val applied: Int)
data class WatchHeartPoint(
    val startMs: Long, val endMs: Long, val minimum: Int, val maximum: Int, val average: Double,
    val count: Long, val firstSampleMs: Long, val lastSampleMs: Long
)
data class WatchHeartSummary(
    val fromMs: Long, val toMs: Long, val bucketMs: Long, val sourcePackage: String?,
    val totalSamples: Long, val lastSampleMs: Long?, val points: List<WatchHeartPoint>
)
