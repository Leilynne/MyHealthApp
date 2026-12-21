package com.example.myhealth.health

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord
import androidx.work.*
import com.example.myhealth.network.ApiClient
import com.example.myhealth.network.SessionScope
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Workouts and total energy are sent only after their separate account-upload opt-in. */
object WatchActivitySync {
    const val WORK = "watch-activity-upload"
    private val mutex = Mutex()
    private fun prefs(context: Context) = context.getSharedPreferences("health_connect", Context.MODE_PRIVATE)
    fun enabled(context: Context): Boolean = HealthSync.enabled(context) &&
        prefs(context).getString("activity_upload_owner", null) == HealthSync.owner(context)
    fun status(context: Context) = if (enabled(context)) prefs(context).getString("activity_upload_status", "queued") ?: "queued" else "disabled"

    suspend fun enable(context: Context): Boolean = withContext(Dispatchers.IO) {
        val session = HealthSync.owner(context) ?: return@withContext false
        val changed = HealthSync.withConnection(context, session) {
            HealthStore(context).use { store ->
                store.seedActivityUpload()
                prefs(context).edit().putString("activity_upload_owner", session).putString("activity_upload_status", "queued").commit()
            }
        }
        if (changed) schedule(context)
        changed
    }
    suspend fun disable(context: Context) = withContext(Dispatchers.IO) {
        val session = HealthSync.owner(context) ?: return@withContext
        HealthSync.withConnection(context, session) {
            prefs(context).edit().remove("activity_upload_owner").remove("activity_upload_status").remove("last_activity_upload").commit()
            HealthStore(context).use { it.clearActivityQueue() }
            WorkManager.getInstance(context).cancelUniqueWork(WORK)
        }
    }
    fun schedule(context: Context) {
        if (!enabled(context)) return
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<WatchActivityUploadWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build())
    }
    suspend fun upload(context: Context): String = mutex.withLock {
        withContext(Dispatchers.IO) {
            if (!enabled(context)) return@withContext "disabled"
            val session = HealthSync.owner(context) ?: return@withContext "disabled"
            fun state(value: String): String {
                HealthSync.withConnection(context, session) {
                    if (enabled(context)) prefs(context).edit().putString("activity_upload_status", value).apply()
                }
                return value
            }
            try {
                if (HealthConnectClient.getSdkStatus(context) != HealthConnectClient.SDK_AVAILABLE) return@withContext state("permission")
                val permissions = HealthConnectClient.getOrCreate(context).permissionController.getGrantedPermissions()
                if (!permissions.containsAll(setOf(HealthPermission.getReadPermission(ExerciseSessionRecord::class), HealthPermission.getReadPermission(TotalCaloriesBurnedRecord::class)))) return@withContext state("permission")
                var installation = prefs(context).getString("activity_installation_id", null)
                if (installation == null) {
                    installation = UUID.randomUUID().toString()
                    val saved = HealthSync.withConnection(context, session) {
                        check(prefs(context).edit().putString("activity_installation_id", installation).commit())
                    }
                    if (!saved) return@withContext "disabled"
                }
                HealthStore(context).use { store ->
                    repeat(20) {
                        currentCoroutineContext().ensureActive()
                        if (!enabled(context) || HealthSync.owner(context) != session) return@withContext "disabled"
                        val pending = store.pendingActivity()
                        if (pending.isEmpty()) {
                            HealthSync.withConnection(context, session) { prefs(context).edit().putString("last_activity_upload", Instant.now().toString()).apply() }
                            return@withContext state("ready")
                        }
                        state("uploading")
                        val response = ApiClient.getApiService().importWatchActivity(WatchActivityBatch(installation, pending), SessionScope(session)).execute()
                        if (!response.isSuccessful) {
                            val code = response.code()
                            response.errorBody()?.close()
                            return@withContext state(when (code) {
                                404, 405, 501 -> "not_deployed"
                                401, 403 -> "auth"
                                400, 409, 413, 422 -> "invalid"
                                else -> "failed"
                            })
                        }
                        val receipt = response.body()
                        val expected = pending.map { WatchActivityAcknowledgement(it.kind, it.recordId, it.sequence) }.toSet()
                        // Gson may populate a non-null Kotlin property with JSON null.
                        val acknowledged: List<WatchActivityAcknowledgement>? = receipt?.acknowledged
                        if (receipt?.installationId != installation || acknowledged == null ||
                            acknowledged.size != expected.size || acknowledged.toSet() != expected) return@withContext state("invalid")
                        currentCoroutineContext().ensureActive()
                        val saved = HealthSync.withConnection(context, session) {
                            if (enabled(context)) store.acknowledgeActivity(acknowledged)
                        }
                        if (!saved) return@withContext "disabled"
                    }
                    state(if (store.pendingActivityCount() == 0L) "ready" else "queued")
                }
            } catch (cancelled: CancellationException) { throw cancelled
            } catch (_: Exception) { state("failed") }
        }
    }
}

class WatchActivityUploadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val state = WatchActivitySync.upload(applicationContext)
        return if (state == "failed" && runAttemptCount < 3) Result.retry() else Result.success()
    }
}
