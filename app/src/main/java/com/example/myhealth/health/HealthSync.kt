package com.example.myhealth.health

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.HealthConnectFeatures
import androidx.health.connect.client.changes.DeletionChange
import androidx.health.connect.client.changes.UpsertionChange
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.*
import androidx.health.connect.client.records.metadata.DataOrigin
import androidx.health.connect.client.request.*
import androidx.health.connect.client.time.TimeRangeFilter
import androidx.work.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.concurrent.TimeUnit
import kotlin.reflect.KClass

object HealthSync {
    const val FITBIT = "com.fitbit.FitbitMobile"
    const val WORK = "health-connect-fitbit"
    private val mutex = Mutex()
    private val commitLock = Any()
    val types: Map<String, KClass<out Record>> = linkedMapOf(
        "heart" to HeartRateRecord::class, "steps" to StepsRecord::class,
        "exercise" to ExerciseSessionRecord::class,
        "active" to ActiveCaloriesBurnedRecord::class, "total" to TotalCaloriesBurnedRecord::class
    )
    val permissions = types.values.map { HealthPermission.getReadPermission(it) }.toSet()
    private fun prefs(context: Context) = context.getSharedPreferences("health_connect", Context.MODE_PRIVATE)
    internal fun owner(context: Context): String? {
        val session = context.getSharedPreferences("MyHealthPrefs", Context.MODE_PRIVATE)
        if (session.getString("auth_token", null).isNullOrBlank()) return null
        return session.getString("health_session_id", null)
    }
    fun enabled(context: Context): Boolean {
        val owner = owner(context) ?: return false
        return prefs(context).getBoolean("enabled", false) && prefs(context).getString("owner", null) == owner
    }
    internal fun withConnection(context: Context, session: String, block: () -> Unit): Boolean = synchronized(commitLock) {
        if (!enabled(context) || owner(context) != session) return@synchronized false
        block()
        true
    }
    fun enable(context: Context): Boolean = synchronized(commitLock) {
        val owner = owner(context) ?: return@synchronized false
        if (prefs(context).getString("owner", null) != owner) {
            HealthStore(context).use { it.clear() }
            prefs(context).edit().remove("upload_owner").remove("upload_status").remove("activity_upload_owner").remove("activity_upload_status")
                .putLong("generation", prefs(context).getLong("generation", 0) + 1).commit()
        }
        prefs(context).edit().putBoolean("enabled", true).putString("owner", owner).commit()
        true
    }
    @JvmStatic fun disconnect(context: Context) {
        synchronized(commitLock) {
            val p = prefs(context)
            p.edit().putBoolean("enabled", false).remove("upload_owner").remove("upload_status").remove("activity_upload_owner").remove("activity_upload_status")
                .putLong("generation", p.getLong("generation", 0) + 1).commit()
            HealthStore(context).use { it.clear() }
            WorkManager.getInstance(context).cancelUniqueWork(WORK)
            WorkManager.getInstance(context).cancelUniqueWork(WatchHeartSync.WORK)
            WorkManager.getInstance(context).cancelUniqueWork(WatchActivitySync.WORK)
        }
    }
    fun backgroundAvailable(client: HealthConnectClient) = client.features.getFeatureStatus(
        HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_IN_BACKGROUND
    ) == HealthConnectFeatures.FEATURE_STATUS_AVAILABLE

    suspend fun schedule(context: Context, client: HealthConnectClient) {
        val granted = client.permissionController.getGrantedPermissions()
        if (enabled(context) && granted.any { it in permissions } &&
            backgroundAvailable(client) && HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND in granted) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<HealthSyncWorker>(15, TimeUnit.MINUTES).build())
        } else WorkManager.getInstance(context).cancelUniqueWork(WORK)
    }

    suspend fun sync(context: Context, client: HealthConnectClient) = mutex.withLock {
        withContext(Dispatchers.IO) {
            if (!enabled(context)) return@withContext
            val generation = prefs(context).getLong("generation", 0)
            fun commit(block: () -> Unit) = synchronized(commitLock) {
                check(enabled(context) && prefs(context).getLong("generation", 0) == generation) { "Disconnected" }
                block()
            }
            val granted = client.permissionController.getGrantedPermissions()
            val allowed = types.filterValues { HealthPermission.getReadPermission(it) in granted }
            HealthStore(context).use { store ->
                commit { store.forgetKinds(types.keys - allowed.keys) }
                if (allowed.isEmpty()) throw SecurityException("No Health Connect permissions")
                val now = Instant.now()
                val cutoff = now.minus(7, ChronoUnit.DAYS)
                for ((kind, type) in allowed) {
                    var token = store.state("token:$kind")
                    var reset = token == null
                    val changes = mutableListOf<HealthMutation>()
                    if (token != null) {
                        val response = client.getChanges(token)
                        if (response.changesTokenExpired) { reset = true; token = null }
                    }
                    if (reset) {
                        // Reserve the cursor before the snapshot so concurrent updates/deletes are replayed.
                        token = client.getChangesToken(ChangesTokenRequest(setOf(type), setOf(DataOrigin(FITBIT))))
                        changes += readAll(client, type, cutoff, now).map { HealthMutation(record = mapRecord(it)) }
                    }
                    var more: Boolean
                    do {
                        val response = client.getChanges(requireNotNull(token))
                        check(!response.changesTokenExpired) { "Changes token expired during import" }
                        response.changes.forEach { change -> when (change) {
                            is UpsertionChange -> if (change.record.metadata.dataOrigin.packageName == FITBIT)
                                changes += HealthMutation(record = mapRecord(change.record))
                            is DeletionChange -> changes += HealthMutation(deletedId = change.recordId)
                        } }
                        token = response.nextChangesToken
                        more = response.hasMore
                    } while (more)
                    commit { store.apply(kind, reset, changes, requireNotNull(token), cutoff.toEpochMilli()) }
                }
                val date = LocalDate.now()
                val range = TimeRangeFilter.between(date.atStartOfDay(ZoneId.systemDefault()).toInstant(), Instant.now())
                val origin = setOf(DataOrigin(FITBIT))
                val steps = if ("steps" in allowed) client.aggregate(AggregateRequest(setOf(StepsRecord.COUNT_TOTAL), range, origin))[StepsRecord.COUNT_TOTAL] else null
                val active = if ("active" in allowed) client.aggregate(AggregateRequest(setOf(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL), range, origin))[ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL]?.inKilocalories else null
                val total = if ("total" in allowed) client.aggregate(AggregateRequest(setOf(TotalCaloriesBurnedRecord.ENERGY_TOTAL), range, origin))[TotalCaloriesBurnedRecord.ENERGY_TOTAL]?.inKilocalories else null
                // A permission revoked during the request must not leave a valid-looking cached summary.
                check(client.permissionController.getGrantedPermissions().containsAll(allowed.values.map { HealthPermission.getReadPermission(it) }))
                commit {
                    store.saveDay(HealthDay(date.toString(), steps, active, total))
                    store.putState("last_sync", Instant.now().toString())
                }
            }
        }
    }
    private suspend fun <T : Record> readAll(client: HealthConnectClient, type: KClass<T>, start: Instant, end: Instant): List<T> {
        val records = mutableListOf<T>()
        var token: String? = null
        do {
            val response = client.readRecords(ReadRecordsRequest(type, TimeRangeFilter.between(start, end),
                dataOriginFilter = setOf(DataOrigin(FITBIT)), pageSize = 1000, pageToken = token))
            records += response.records
            token = response.pageToken
        } while (token != null)
        return records
    }
    internal fun mapRecord(record: Record): HealthRecord {
        val (kind, start, end) = when (record) {
            is HeartRateRecord -> Triple("heart", record.startTime, record.endTime)
            is StepsRecord -> Triple("steps", record.startTime, record.endTime)
            is ExerciseSessionRecord -> Triple("exercise", record.startTime, record.endTime)
            is ActiveCaloriesBurnedRecord -> Triple("active", record.startTime, record.endTime)
            is TotalCaloriesBurnedRecord -> Triple("total", record.startTime, record.endTime)
            else -> error("Unsupported Health Connect record")
        }
        val offsets = when (record) {
            is HeartRateRecord -> record.startZoneOffset to record.endZoneOffset
            is StepsRecord -> record.startZoneOffset to record.endZoneOffset
            is ExerciseSessionRecord -> record.startZoneOffset to record.endZoneOffset
            is ActiveCaloriesBurnedRecord -> record.startZoneOffset to record.endZoneOffset
            is TotalCaloriesBurnedRecord -> record.startZoneOffset to record.endZoneOffset
            else -> error("Unsupported Health Connect record")
        }
        val m = record.metadata
        return HealthRecord(m.id, kind, m.dataOrigin.packageName, start.toEpochMilli(), end.toEpochMilli(),
            m.lastModifiedTime.toEpochMilli(), m.device?.manufacturer, m.device?.model, m.device?.type,
            offsets.first?.toString(), offsets.second?.toString(),
            value = when (record) {
                is StepsRecord -> record.count.toDouble()
                is ActiveCaloriesBurnedRecord -> record.energy.inKilocalories
                is TotalCaloriesBurnedRecord -> record.energy.inKilocalories
                else -> null
            },
            samples = if (record is HeartRateRecord) record.samples.map { HealthSample(it.time.toEpochMilli(), it.beatsPerMinute) } else emptyList(),
            exerciseType = (record as? ExerciseSessionRecord)?.exerciseType,
            title = (record as? ExerciseSessionRecord)?.title)
    }
}

class HealthSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (!HealthSync.enabled(applicationContext) ||
            HealthConnectClient.getSdkStatus(applicationContext) != HealthConnectClient.SDK_AVAILABLE) return Result.success()
        val client = HealthConnectClient.getOrCreate(applicationContext)
        return try {
            val granted = client.permissionController.getGrantedPermissions()
            if (HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND !in granted) return Result.success()
            HealthSync.sync(applicationContext, client)
            WatchHeartSync.upload(applicationContext)
            WatchActivitySync.upload(applicationContext)
            Result.success()
        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled
        } catch (_: SecurityException) { Result.failure()
        } catch (_: Exception) { if (runAttemptCount < 3) Result.retry() else Result.failure() }
    }
}
