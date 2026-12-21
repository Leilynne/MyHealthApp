package com.example.myhealth

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.content.SharedPreferences
import androidx.activity.compose.setContent
import androidx.compose.runtime.*
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myhealth.health.*
import com.example.myhealth.health.HealthConnectTags as H
import com.example.myhealth.testing.DiaryTestHostActivity
import com.example.myhealth.ui.compose.MyHealthComposeTheme
import com.example.myhealth.ui.login.LoginActivity
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.*
import org.junit.Assert.*

class HealthConnectLifecycleTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val prefs get() = context.getSharedPreferences("MyHealthPrefs", 0)
    private val health get() = context.getSharedPreferences("health_connect", 0)
    private lateinit var original: Map<String, *>
    private lateinit var originalHealth: Map<String, *>
    private val outgoing = CopyOnWriteArrayList<Intent>()
    private lateinit var monitor: Instrumentation.ActivityMonitor
    @Before fun setup() {
        original = prefs.all; originalHealth = health.all
        prefs.edit().putString("auth_token", "fixture-hc").putString("health_session_id", "hc-ui").commit()
        health.edit().clear().commit()
        monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (intent.component?.className == LoginActivity::class.java.name ||
                    intent.action == HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS ||
                    intent.action?.contains("REQUEST") == true || intent.action == Intent.ACTION_VIEW) {
                    outgoing += Intent(intent)
                    return Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
                }
                return null
            }
        }
        instrumentation.addMonitor(monitor)
    }
    @After fun cleanup() {
        instrumentation.removeMonitor(monitor)
        restore(prefs, original); restore(health, originalHealth)
    }
    private fun restore(p: SharedPreferences, values: Map<String, *>) {
        p.edit().clear().apply { values.forEach { (key, value) -> when (value) {
            is String -> putString(key, value)
            is Boolean -> putBoolean(key, value)
            is Int -> putInt(key, value)
            is Long -> putLong(key, value)
            is Float -> putFloat(key, value)
            is Set<*> -> @Suppress("UNCHECKED_CAST") putStringSet(key, value as Set<String>)
        } } }.commit()
    }
    private fun click(tag: String) {
        compose.onNodeWithTag(tag).performScrollTo().performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.waitForIdle()
    }
    private fun disconnected() {
        compose.waitUntil(10_000) { compose.onAllNodesWithText(context.getString(R.string.hc_disconnected)).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag(H.REFRESH).assertIsNotEnabled()
        compose.onNodeWithTag(H.HEART).assertIsNotEnabled()
        compose.onNodeWithTag(H.ACTIVITY).assertIsNotEnabled()
        compose.onNodeWithTag(H.DISCONNECT).assertIsNotEnabled()
        compose.onNodeWithTag(H.BACKGROUND).assertDoesNotExist()
        compose.onNodeWithTag(H.PROGRESS).assertDoesNotExist()
    }
    @Test fun disconnectedControlsSurviveRecreationWithoutEnablingImport() {
        assertEquals(HealthConnectClient.SDK_AVAILABLE, HealthConnectClient.getSdkStatus(context))
        ActivityScenario.launch(HealthConnectActivity::class.java).use { scenario ->
            disconnected()
            scenario.recreate(); disconnected()
            assertFalse(HealthSync.enabled(context))
            assertTrue(outgoing.isEmpty())
        }
    }
    @Test fun permissionRequestUsesOriginalContractAndCancellationKeepsImportOff() {
        ActivityScenario.launch(HealthConnectActivity::class.java).use { scenario ->
            disconnected()
            lateinit var expected: Intent
            scenario.onActivity { expected = PermissionController.createRequestPermissionResultContract().createIntent(it, HealthSync.permissions) }
            click(H.CONNECT)
            compose.waitUntil(10_000) { outgoing.isNotEmpty() }
            val request = outgoing.single()
            // ActivityResult converts its internal contract into the platform permission Intent.
            assertEquals("android.content.pm.action.REQUEST_PERMISSIONS", request.action)
            assertEquals(expected.getStringArrayExtra("androidx.activity.result.contract.extra.PERMISSIONS")!!.toSet(),
                request.getStringArrayExtra("android.content.pm.extra.REQUEST_PERMISSIONS_NAMES")!!.toSet())
            disconnected(); assertFalse(HealthSync.enabled(context))
        }
    }
    @Test fun settingsKeepsProviderIntentAndPrivacyOpensFromScreen() {
        ActivityScenario.launch(HealthConnectActivity::class.java).use {
            disconnected(); click(H.SETTINGS)
            assertEquals(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS, outgoing.single().action)
            val privacy = instrumentation.addMonitor(HealthPrivacyActivity::class.java.name, null, false)
            try {
                click(H.PRIVACY)
                val activity = instrumentation.waitForMonitorWithTimeout(privacy, 5_000)
                assertNotNull(activity)
                compose.onNodeWithTag(H.PRIVACY_BODY).assertTextEquals(context.getString(R.string.hc_privacy_body))
                instrumentation.runOnMainSync { activity.finish() }
            } finally { instrumentation.removeMonitor(privacy) }
            disconnected()
        }
    }
    @Test fun missingSessionRedirectsToLogin() {
        prefs.edit().remove("auth_token").commit()
        ActivityScenario.launch(HealthConnectActivity::class.java).use { scenario ->
            compose.waitUntil(5_000) { outgoing.isNotEmpty() }
            assertEquals(LoginActivity::class.java.name, outgoing.single().component?.className)
            assertEquals(androidx.lifecycle.Lifecycle.State.DESTROYED, scenario.state)
        }
    }
    @Test fun privacyRationaleNeedsNoSessionAndRestoresScroll() {
        prefs.edit().remove("auth_token").commit()
        ActivityScenario.launch<HealthPrivacyActivity>(Intent(context, HealthPrivacyActivity::class.java)
            .setAction("androidx.health.ACTION_SHOW_PERMISSIONS_RATIONALE")).use { scenario ->
            compose.onNodeWithTag(H.PRIVACY_BODY).assertTextEquals(context.getString(R.string.hc_privacy_body))
            compose.onNodeWithTag(H.PRIVACY_CONTENT).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 350f) }
            compose.waitForIdle()
            val y = compose.onNodeWithTag(H.PRIVACY_BODY).fetchSemanticsNode().positionInRoot.y
            scenario.recreate(); compose.waitForIdle()
            assertEquals(y, compose.onNodeWithTag(H.PRIVACY_BODY).fetchSemanticsNode().positionInRoot.y, 2f)
            assertTrue(outgoing.isEmpty())
            scenario.onActivity { assertTrue(it.onSupportNavigateUp()) }
        }
    }
    @Test fun uiUpdatesAvailabilityProgressAndIndependentUploadActions() {
        var state by mutableStateOf(HealthConnectUiState(status = "loading", busy = true))
        val actions = mutableListOf<String>()
        ActivityScenario.launch(DiaryTestHostActivity::class.java).use { scenario ->
            scenario.onActivity { it.setContent { MyHealthComposeTheme {
                HealthConnectScreen(state, { actions += "connect" }, { actions += "refresh" }, { actions += "background" },
                    { actions += "settings" }, { actions += "privacy" }, { actions += "heart" },
                    { actions += "activity" }, { actions += "disconnect" })
            } } }
            compose.onNodeWithTag(H.PROGRESS).assertExists()
            compose.onNodeWithTag(H.HEART).assertIsNotEnabled()
            compose.onNodeWithTag(H.ACTIVITY).assertIsNotEnabled()
            compose.runOnIdle { state = state.copy(busy = false, refreshEnabled = true, disconnectEnabled = true,
                showBackground = true, heartUploadEnabled = true, heartUploadOn = true) }
            compose.onNodeWithTag(H.PROGRESS).assertDoesNotExist()
            compose.onNodeWithTag(H.HEART).assertTextContains(context.getString(R.string.hc_upload_disable))
            compose.onNodeWithTag(H.ACTIVITY).assertIsNotEnabled()
            for (tag in listOf(H.CONNECT, H.REFRESH, H.BACKGROUND, H.SETTINGS, H.PRIVACY, H.HEART, H.DISCONNECT)) click(tag)
            compose.runOnIdle { state = state.copy(activityUploadEnabled = true, activityUploadOn = true) }
            compose.onNodeWithTag(H.ACTIVITY).assertTextContains(context.getString(R.string.activity_upload_disable))
            click(H.ACTIVITY)
            assertEquals(listOf("connect", "refresh", "background", "settings", "privacy", "heart", "disconnect", "activity"), actions)
        }
    }
}
