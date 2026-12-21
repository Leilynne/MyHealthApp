package com.example.myhealth

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkManager
import com.example.myhealth.health.*
import com.example.myhealth.health.HealthConnectTags as H
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*

/** Opt-in disposable AVD check with real Health Connect and an empty Fitbit source. */
class HealthConnectDeviceTest {
    @get:Rule val compose = createEmptyComposeRule()
    @Test fun realImportBackgroundConsentUploadTogglesAndDisconnect() {
        Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("fixtureHealthConnect") == "true")
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        instrumentation.uiAutomation.executeShellCommand("getprop ro.kernel.qemu").use { fd ->
            java.io.FileInputStream(fd.fileDescriptor).use { assertEquals("1", it.bufferedReader().readText().trim()) }
        }
        val prefs = context.getSharedPreferences("MyHealthPrefs", 0)
        val health = context.getSharedPreferences("health_connect", 0)
        val original = prefs.all; val originalHealth = health.all
        val client = HealthConnectClient.getOrCreate(context)
        val originalGrants = runBlocking { client.permissionController.getGrantedPermissions() }
        assertTrue(originalGrants.containsAll(HealthSync.permissions))
        assertFalse(HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND in originalGrants)
        val requests = mutableListOf<Intent>()
        val monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (intent.action?.contains("REQUEST") == true) {
                    requests += Intent(intent); return Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
                }
                return null
            }
        }
        fun click(tag: String) {
            compose.onNodeWithTag(tag).performScrollTo().performSemanticsAction(SemanticsActions.OnClick) { it() }
            compose.waitForIdle()
        }
        fun ready() {
            compose.waitUntil(20_000) {
                compose.onAllNodes(hasTestTag(H.STATUS) and hasText("Последнее обновление:", substring = true)).fetchSemanticsNodes().isNotEmpty() &&
                    compose.onAllNodes(hasTestTag(H.REFRESH) and isEnabled()).fetchSemanticsNodes().isNotEmpty()
            }
        }
        fun confirm(positive: Boolean) {
            instrumentation.waitForIdleSync()
            instrumentation.runOnMainSync {
                val id = if (positive) android.R.id.button1 else android.R.id.button2
                val button = android.view.inspector.WindowInspector.getGlobalWindowViews()
                    .mapNotNull { it.findViewById<android.widget.Button>(id) }.first { it.isShown }
                assertTrue(button.performClick())
            }
            compose.waitForIdle()
        }
        instrumentation.addMonitor(monitor)
        try {
            prefs.edit().putString("auth_token", "fixture-hc-device").putString("health_session_id", "hc-device").commit()
            health.edit().clear().commit()
            assertTrue(HealthSync.enable(context))
            ActivityScenario.launch(HealthConnectActivity::class.java).use { scenario ->
                ready()
                assertNotNull(HealthStore(context).use { it.state("last_sync") })
                assertFalse(WatchHeartSync.enabled(context)); assertFalse(WatchActivitySync.enabled(context))
                compose.onNodeWithTag(H.HEART).assertIsEnabled()
                compose.onNodeWithTag(H.ACTIVITY).assertIsEnabled()
                click(H.BACKGROUND)
                assertEquals(1, requests.size)
                val requested = requests.single().getStringArrayExtra("android.content.pm.extra.REQUEST_PERMISSIONS_NAMES")
                // Contract payload on the platform requests only background access.
                assertNotNull(requested)
                assertEquals(setOf(HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND), requested!!.toSet())
                ready()
                assertFalse(HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND in runBlocking { client.permissionController.getGrantedPermissions() })
                instrumentation.uiAutomation.grantRuntimePermission(context.packageName, HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND)
                scenario.recreate(); ready()
                compose.onNodeWithTag(H.BACKGROUND).assertDoesNotExist()
                assertTrue(WorkManager.getInstance(context).getWorkInfosForUniqueWork(HealthSync.WORK).get(10, TimeUnit.SECONDS).any { !it.state.isFinished })
                click(H.HEART); confirm(false)
                assertFalse(WatchHeartSync.enabled(context))
                click(H.HEART); confirm(true); ready()
                compose.waitUntil(10_000) { WatchHeartSync.enabled(context) }
                assertFalse(WatchActivitySync.enabled(context))
                click(H.ACTIVITY); confirm(true); ready()
                compose.waitUntil(10_000) { WatchActivitySync.enabled(context) }
                assertTrue(WatchHeartSync.enabled(context))
                click(H.HEART); confirm(true); ready()
                compose.waitUntil(10_000) { !WatchHeartSync.enabled(context) }
                assertTrue(WatchActivitySync.enabled(context))
                val before = HealthStore(context).use { it.state("last_sync") }
                click(H.REFRESH); ready()
                assertNotEquals(before, HealthStore(context).use { it.state("last_sync") })
                click(H.DISCONNECT); confirm(false)
                assertTrue(HealthSync.enabled(context))
                click(H.DISCONNECT); confirm(true)
                compose.waitUntil(10_000) { !HealthSync.enabled(context) }
                compose.onNodeWithTag(H.STATUS).assertTextEquals(context.getString(R.string.hc_disconnected))
                assertNull(HealthStore(context).use { it.state("last_sync") })
                assertFalse(WatchHeartSync.enabled(context)); assertFalse(WatchActivitySync.enabled(context))
            }
        } finally {
            instrumentation.removeMonitor(monitor)
            HealthSync.disconnect(context)
            // Permission grants are restored by the host runner after instrumentation exits.
            for ((p, values) in listOf(prefs to original, health to originalHealth)) p.edit().clear().apply {
                values.forEach { (k, v) -> when (v) {
                    is String -> putString(k, v); is Boolean -> putBoolean(k, v); is Int -> putInt(k, v)
                    is Long -> putLong(k, v); is Float -> putFloat(k, v)
                } }
            }.commit()
        }
    }
}
