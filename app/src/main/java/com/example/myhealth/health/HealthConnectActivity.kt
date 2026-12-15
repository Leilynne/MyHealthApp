package com.example.myhealth.health

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.lifecycle.lifecycleScope
import com.example.myhealth.R
import com.example.myhealth.validation.DecimalInput
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.*
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

class HealthConnectActivity : AppCompatActivity() {
    private var refreshJob: Job? = null
    private val dateFormat get() = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT).withZone(ZoneId.systemDefault())
    private val permissionRequest = registerForActivityResult(PermissionController.createRequestPermissionResultContract()) { granted ->
        if (granted.any { it in HealthSync.permissions } && !HealthSync.enable(this)) {
            startActivity(Intent(this, com.example.myhealth.ui.login.LoginActivity::class.java))
            finish()
            return@registerForActivityResult
        }
        refresh()
    }
    private val backgroundRequest = registerForActivityResult(PermissionController.createRequestPermissionResultContract()) { refresh() }
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        if (getSharedPreferences("MyHealthPrefs", MODE_PRIVATE).getString("auth_token", null).isNullOrBlank()) {
            startActivity(Intent(this, com.example.myhealth.ui.login.LoginActivity::class.java)); finish(); return
        }
        setContentView(R.layout.activity_health_connect)
        title = getString(R.string.hc_title)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        findViewById<Button>(R.id.healthConnect).setOnClickListener {
            if (HealthConnectClient.getSdkStatus(this) == HealthConnectClient.SDK_AVAILABLE)
                permissionRequest.launch(HealthSync.permissions)
            else openProvider()
        }
        findViewById<Button>(R.id.healthRefresh).setOnClickListener { refresh() }
        findViewById<Button>(R.id.healthBackground).setOnClickListener {
            backgroundRequest.launch(setOf(HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND))
        }
        findViewById<Button>(R.id.healthSettings).setOnClickListener { openProvider() }
        findViewById<Button>(R.id.healthPrivacy).setOnClickListener { startActivity(Intent(this, HealthPrivacyActivity::class.java)) }
        findViewById<Button>(R.id.healthUploadToggle).setOnClickListener {
            val uploading = WatchHeartSync.enabled(this)
            MaterialAlertDialogBuilder(this)
                .setMessage(if (uploading) R.string.hc_upload_disable_confirm else R.string.hc_upload_enable_confirm)
                .setNegativeButton(R.string.diary_cancel, null)
                .setPositiveButton(if (uploading) R.string.hc_upload_disable else R.string.hc_upload_enable) { _, _ ->
                    lifecycleScope.launch {
                        refreshJob?.cancelAndJoin()
                        refreshJob = null
                        if (uploading) WatchHeartSync.disable(this@HealthConnectActivity)
                        else WatchHeartSync.enable(this@HealthConnectActivity)
                        refresh()
                    }
                }.show()
        }
        findViewById<Button>(R.id.healthActivityUploadToggle).setOnClickListener {
            val enabled = WatchActivitySync.enabled(this)
            MaterialAlertDialogBuilder(this).setMessage(if (enabled) R.string.activity_upload_disable_confirm else R.string.activity_upload_confirm)
                .setNegativeButton(R.string.diary_cancel, null)
                .setPositiveButton(if (enabled) R.string.activity_upload_disable else R.string.activity_upload_enable) { _, _ ->
                    lifecycleScope.launch {
                        refreshJob?.cancelAndJoin(); refreshJob = null
                        if (enabled) WatchActivitySync.disable(this@HealthConnectActivity) else WatchActivitySync.enable(this@HealthConnectActivity)
                        refresh()
                    }
                }.show()
        }
        findViewById<Button>(R.id.healthDisconnect).setOnClickListener {
            MaterialAlertDialogBuilder(this).setMessage(R.string.hc_disconnect_confirm)
                .setNegativeButton(R.string.diary_cancel, null)
                .setPositiveButton(R.string.hc_disconnect) { _, _ ->
                    refreshJob?.cancel()
                    HealthSync.disconnect(this)
                    refreshJob = null
                    refresh()
                }.show()
        }
    }
    override fun onResume() { super.onResume(); if (!isFinishing) refresh() }
    private fun text(id: Int, value: String) { findViewById<TextView>(id).text = value }
    private fun openProvider() {
        val intent = if (HealthConnectClient.getSdkStatus(this) == HealthConnectClient.SDK_AVAILABLE)
            Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS)
        else Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=com.google.android.apps.healthdata"))
        try { startActivity(intent) } catch (_: android.content.ActivityNotFoundException) { text(R.id.healthStatus, getString(R.string.hc_unavailable)) }
    }
    private fun refresh() {
        if (refreshJob?.isActive == true) return
        refreshJob = lifecycleScope.launch {
            val available = HealthConnectClient.getSdkStatus(this@HealthConnectActivity) == HealthConnectClient.SDK_AVAILABLE
            val enabled = HealthSync.enabled(this@HealthConnectActivity)
            findViewById<Button>(R.id.healthActivityUploadToggle).isEnabled = false
            findViewById<Button>(R.id.healthUploadToggle).isEnabled = false
            renderUpload()
            findViewById<Button>(R.id.healthRefresh).isEnabled = available && enabled
            findViewById<Button>(R.id.healthDisconnect).isEnabled = enabled
            findViewById<Button>(R.id.healthBackground).visibility = View.GONE
            if (!available) { text(R.id.healthStatus, getString(R.string.hc_unavailable)); render(emptySet()); return@launch }
            val client = HealthConnectClient.getOrCreate(this@HealthConnectActivity)
            try {
                val granted = client.permissionController.getGrantedPermissions()
                val reads = granted.intersect(HealthSync.permissions)
                findViewById<Button>(R.id.healthUploadToggle).isEnabled = enabled &&
                    HealthPermission.getReadPermission(androidx.health.connect.client.records.HeartRateRecord::class) in reads
                findViewById<Button>(R.id.healthActivityUploadToggle).isEnabled = enabled &&
                    granted.containsAll(setOf(HealthPermission.getReadPermission(ExerciseSessionRecord::class),
                        HealthPermission.getReadPermission(androidx.health.connect.client.records.TotalCaloriesBurnedRecord::class)))
                val background = HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND in granted
                text(R.id.healthBackgroundStatus, getString(if (background) R.string.hc_background_on else R.string.hc_background_off))
                if (enabled && reads.isNotEmpty() && !background && HealthSync.backgroundAvailable(client))
                    findViewById<Button>(R.id.healthBackground).visibility = View.VISIBLE
                if (!enabled || reads.isEmpty()) {
                    if (enabled) HealthSync.disconnect(this@HealthConnectActivity)
                    render(emptySet())
                    text(R.id.healthStatus, getString(if (enabled) R.string.hc_no_permissions else R.string.hc_disconnected))
                    return@launch
                }
                render(reads)
                text(R.id.healthStatus, getString(R.string.hc_busy))
                findViewById<View>(R.id.healthProgress).visibility = View.VISIBLE
                findViewById<Button>(R.id.healthRefresh).isEnabled = false
                HealthSync.schedule(this@HealthConnectActivity, client)
                HealthSync.sync(this@HealthConnectActivity, client)
                WatchHeartSync.schedule(this@HealthConnectActivity)
                WatchHeartSync.upload(this@HealthConnectActivity)
                WatchActivitySync.schedule(this@HealthConnectActivity)
                WatchActivitySync.upload(this@HealthConnectActivity)
                renderUpload()
                val current = client.permissionController.getGrantedPermissions().intersect(HealthSync.permissions)
                render(current)
                val last = withContext(Dispatchers.IO) { HealthStore(this@HealthConnectActivity).use { it.state("last_sync") } }
                text(R.id.healthStatus, getString(R.string.hc_ready, last?.let { dateFormat.format(Instant.parse(it)) } ?: "—", current.size))
            } catch (cancelled: CancellationException) { throw cancelled
            } catch (_: SecurityException) {
                render(emptySet())
                text(R.id.healthStatus, getString(R.string.hc_no_permissions))
            } catch (_: Exception) { text(R.id.healthStatus, getString(R.string.hc_failed))
            } finally {
                findViewById<View>(R.id.healthProgress).visibility = View.GONE
                findViewById<Button>(R.id.healthRefresh).isEnabled = HealthSync.enabled(this@HealthConnectActivity)
            }
        }
    }
    private suspend fun renderUpload() {
        val activityStatus = when (WatchActivitySync.status(this)) {
            "ready" -> R.string.hc_upload_ready
            "queued", "uploading" -> R.string.hc_upload_queued
            "not_deployed" -> R.string.hc_upload_not_deployed
            "auth" -> R.string.hc_upload_auth
            "invalid" -> R.string.hc_upload_invalid
            "permission" -> R.string.hc_upload_permission
            "failed" -> R.string.hc_upload_failed
            else -> R.string.hc_upload_disabled
        }
        val activityPending = withContext(Dispatchers.IO) { HealthStore(this@HealthConnectActivity).use { it.pendingActivityCount() } }
        text(R.id.healthActivityUploadStatus, getString(R.string.activity_upload_status, getString(activityStatus), activityPending))
        findViewById<Button>(R.id.healthActivityUploadToggle).setText(if (WatchActivitySync.enabled(this)) R.string.activity_upload_disable else R.string.activity_upload_enable)
        val uploading = WatchHeartSync.enabled(this)
        findViewById<Button>(R.id.healthUploadToggle).setText(if (uploading) R.string.hc_upload_disable else R.string.hc_upload_enable)
        val status = when (WatchHeartSync.status(this)) {
            "ready" -> R.string.hc_upload_ready
            "queued", "uploading" -> R.string.hc_upload_queued
            "not_deployed" -> R.string.hc_upload_not_deployed
            "auth" -> R.string.hc_upload_auth
            "invalid" -> R.string.hc_upload_invalid
            "permission" -> R.string.hc_upload_permission
            "failed" -> R.string.hc_upload_failed
            else -> R.string.hc_upload_disabled
        }
        val pending = withContext(Dispatchers.IO) { HealthStore(this@HealthConnectActivity).use { it.pendingHeartCount() } }
        text(R.id.healthUploadStatus, getString(R.string.hc_upload_status, getString(status), if (uploading) pending else 0))
    }
    private suspend fun render(granted: Set<String>) {
        val allowed = HealthSync.types.filterValues { HealthPermission.getReadPermission(it) in granted }.keys
        val snapshot = withContext(Dispatchers.IO) {
            HealthStore(this@HealthConnectActivity).use { store ->
                store.prune(Instant.now().minus(7, java.time.temporal.ChronoUnit.DAYS).toEpochMilli())
                Triple(store.day()?.takeIf { it.date == LocalDate.now().toString() },
                    HealthSync.types.keys.associateWith { if (it in allowed) store.count(it) else 0L },
                    Pair(if ("heart" in allowed) store.records("heart", 1).flatMap { it.samples }.maxByOrNull { it.time } else null,
                        if ("exercise" in allowed) store.records("exercise", 20) else emptyList()))
            }
        }
        val (day, counts, records) = snapshot
        val numbers = NumberFormat.getNumberInstance(resources.configuration.locales[0]).apply { maximumFractionDigits = 1 }
        fun value(kind: String, number: Number?, kcal: Boolean = false): String = when {
            kind !in allowed -> getString(R.string.hc_denied)
            number == null -> getString(R.string.hc_empty)
            kcal -> getString(
                R.string.hc_kcal,
                DecimalInput.formatCalories(number.toDouble(), resources.configuration.locales[0])
            )
            else -> numbers.format(number)
        }
        text(R.id.healthSteps, getString(R.string.hc_steps, value("steps", day?.steps)))
        text(R.id.healthActive, getString(R.string.hc_active, value("active", day?.activeKcal, true)))
        text(R.id.healthTotal, getString(R.string.hc_total, value("total", day?.totalKcal, true)))
        val heart = records.first
        text(R.id.healthHeart, if (heart != null) getString(R.string.hc_heart, heart.bpm, dateFormat.format(Instant.ofEpochMilli(heart.time)))
            else getString(R.string.hc_heart_empty, value("heart", null)))
        text(R.id.healthCounts, getString(R.string.hc_counts, counts["heart"], counts["steps"], counts["exercise"], counts["active"], counts["total"]))
        findViewById<LinearLayout>(R.id.healthWorkouts).apply {
            removeAllViews()
            val lines = records.second.map { record ->
                getString(R.string.hc_workout, record.title?.takeIf { it.isNotBlank() } ?: exerciseName(record.exerciseType),
                    dateFormat.format(Instant.ofEpochMilli(record.start)), (record.end - record.start) / 60000)
            }.ifEmpty { listOf(getString(if ("exercise" in allowed) R.string.hc_empty else R.string.hc_denied)) }
            lines.forEach { line -> addView(TextView(this@HealthConnectActivity).apply {
                text = line; setTextAppearance(R.style.Text_MyHealth_Body); setPadding(0, 12, 0, 12)
            }) }
        }
    }
    private fun exerciseName(type: Int?): String = getString(when (type) {
        ExerciseSessionRecord.EXERCISE_TYPE_RUNNING -> R.string.hc_running
        ExerciseSessionRecord.EXERCISE_TYPE_WALKING -> R.string.hc_walking
        ExerciseSessionRecord.EXERCISE_TYPE_BIKING -> R.string.hc_cycling
        ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_POOL, ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_OPEN_WATER -> R.string.hc_swimming
        ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING -> R.string.hc_strength
        else -> R.string.hc_exercise_generic
    })
    override fun onSupportNavigateUp(): Boolean { finish(); return true }
}

class HealthPrivacyActivity : AppCompatActivity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        title = getString(R.string.hc_privacy)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        val view = TextView(this).apply {
            text = getString(R.string.hc_privacy_body)
            setTextAppearance(R.style.Text_MyHealth_Body)
            val pad = (24 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
        }
        setContentView(android.widget.ScrollView(this).apply { isFillViewport = true; fitsSystemWindows = true; addView(view) })
    }
    override fun onSupportNavigateUp(): Boolean { finish(); return true }
}
