package com.example.myhealth

import android.app.Activity
import android.app.Instrumentation
import android.content.Context
import android.content.IntentFilter
import android.content.SharedPreferences
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myhealth.network.ApiClient
import com.example.myhealth.network.ApiService
import com.example.myhealth.network.SessionScope
import com.example.myhealth.ui.notification.ProfileActivity
import com.example.myhealth.ui.notification.MedicationReminders
import com.example.myhealth.ui.notification.MedicationTimeSlot
import com.example.myhealth.ui.profile.ProfileViewModel
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import org.junit.Rule
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

@RunWith(AndroidJUnit4::class)
class ProfileLifecycleTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private lateinit var preferences: SharedPreferences
    private lateinit var original: Map<String, *>
    private lateinit var reminders: Map<String, *>
    private lateinit var health: Map<String, *>
    private var oldApi: Any? = null
    private val field = ApiClient::class.java.getDeclaredField("apiService").apply { isAccessible = true }
    private val requests = CopyOnWriteArrayList<okhttp3.Request>()
    private lateinit var client: OkHttpClient
    private val gate = CountDownLatch(1)
    private val blocked = CompletableDeferred<Unit>()
    @Volatile private var holdRead = false
    @Volatile private var status = 200
    @Volatile private var name = "Account A"
    private var monitor: Instrumentation.ActivityMonitor? = null
    @Before fun setup() {
        preferences = context.getSharedPreferences("MyHealthPrefs", Context.MODE_PRIVATE)
        original = preferences.all; reminders = MedicationReminders.preferences(context).all
        health = context.getSharedPreferences("health_connect", 0).all
        preferences.edit().putString("auth_token", "fixture-profile").putString("health_session_id", "A").commit()
        oldApi = field.get(null)
        client = OkHttpClient.Builder().addInterceptor {
            val r = it.request(); requests += r
            assertEquals("GET", r.method); assertEquals("/api/user/current", r.url.encodedPath)
            val owner = r.tag(SessionScope::class.java)?.id
            if (owner == "A" && holdRead) { blocked.complete(Unit); check(gate.await(20, TimeUnit.SECONDS)) }
            val display = if (owner == "B") "Account B" else name
            val json = """{"name":"$display","email":"$owner@example.com","dateOfBirth":"2000-02-29","height":180,"targetWeight":72.5}"""
            Response.Builder().request(r).protocol(Protocol.HTTP_1_1).code(status).message("fixture").body(json.toResponseBody()).build()
        }.build()
        field.set(null, Retrofit.Builder().baseUrl("https://fixture.invalid/").client(client)
            .addConverterFactory(GsonConverterFactory.create()).build().create(ApiService::class.java))
    }
    @After fun cleanup() {
        gate.countDown(); monitor?.let { instrumentation.removeMonitor(it) }
        field.set(null, oldApi); restore(preferences, original)
        restore(MedicationReminders.preferences(context), reminders); restore(context.getSharedPreferences("health_connect", 0), health)
        client.dispatcher.executorService.shutdown(); client.connectionPool.evictAll()
    }
    private fun restore(prefs: SharedPreferences, values: Map<String, *>) {
        prefs.edit().clear().apply { values.forEach { (key, value) -> when (value) {
            is String -> putString(key, value)
            is Int -> putInt(key, value)
            is Long -> putLong(key, value)
            is Boolean -> putBoolean(key, value)
            is Float -> putFloat(key, value)
        } } }.commit()
    }
    private fun model(scenario: ActivityScenario<ProfileActivity>): ProfileViewModel {
        lateinit var model: ProfileViewModel
        scenario.onActivity { model = ViewModelProvider(it)[ProfileViewModel::class.java] }
        return model
    }
    private fun ready(model: ProfileViewModel, predicate: (ProfileViewModel.UiState) -> Boolean = { it.profile != null }) {
        runBlocking { withTimeout(10000) { model.state.first { !it.loading && predicate(it) } } }
        instrumentation.waitForIdleSync()
    }
    private fun click(scenario: ActivityScenario<ProfileActivity>, id: Int) = ProfileComposeActions.click(compose, id)
    private fun logoutButton(scenario: ActivityScenario<ProfileActivity>): View {
        click(scenario, R.id.profileLogout)
        lateinit var button: View
        scenario.onActivity {
            val dialog = it.javaClass.getDeclaredField("logoutDialog").apply { isAccessible = true }.get(it) as AlertDialog
            button = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
        }
        return button
    }
    @Test fun rotationPreservesPendingReadAndLoadedStateWithoutAnotherGet() {
        holdRead = true
        ActivityScenario.launch(ProfileActivity::class.java).use { scenario ->
            val model = model(scenario)
            runBlocking { withTimeout(5000) { blocked.await() } }
            scenario.recreate(); assertSame(model, model(scenario)); assertEquals(1, requests.size)
            gate.countDown(); ready(model)
            scenario.recreate(); assertSame(model, model(scenario)); ready(model)
            assertEquals(1, requests.size)
            run { assertEquals("Account A", ProfileComposeActions.text(compose, R.id.profileName)); assertTrue(ProfileComposeActions.enabled(compose, R.id.ToEditProfile)) }
        }
    }
    @Test fun httpFailureAndRetryDisplayStatusAndKeepEditingDisabledUntilSuccess() {
        status = 503
        ActivityScenario.launch(ProfileActivity::class.java).use { scenario ->
            val model = model(scenario); ready(model) { it.error != null }
            run {
                assertFalse(ProfileComposeActions.enabled(compose, R.id.ToEditProfile))
                assertEquals(context.getString(R.string.request_failed), ProfileComposeActions.text(compose, R.id.profileStatus))
            }
            status = 200; click(scenario, R.id.retryProfile); ready(model)
            assertEquals(2, requests.size)
        }
    }
    @Test fun accountChangeDuringReadClearsOldDataAndLogoutDisablesActions() {
        holdRead = true
        ActivityScenario.launch(ProfileActivity::class.java).use { scenario ->
            val model = model(scenario); runBlocking { withTimeout(5000) { blocked.await() } }
            preferences.edit().putString("auth_token", "fixture-B").putString("health_session_id", "B").commit()
            ready(model) { it.sessionId == "B" && it.profile != null }; gate.countDown()
            run { assertEquals("Account B", ProfileComposeActions.text(compose, R.id.profileName)) }
            preferences.edit().remove("auth_token").remove("health_session_id").commit()
            ready(model) { it.sessionId == null }
            run {
                assertEquals("—", ProfileComposeActions.text(compose, R.id.profileName))
                assertEquals("—", ProfileComposeActions.text(compose, R.id.ProfileEmailAddress))
                assertFalse(ProfileComposeActions.enabled(compose, R.id.ToEditProfile))
                assertFalse(ProfileComposeActions.enabled(compose, R.id.profileLogout))
            }
        }
    }
    @Test fun staleLogoutConfirmationCannotClearTheNewAccount() {
        ActivityScenario.launch(ProfileActivity::class.java).use { scenario ->
            val model = model(scenario); ready(model); val positive = logoutButton(scenario)
            preferences.edit().putString("auth_token", "fixture-B").putString("health_session_id", "B").commit()
            ready(model) { it.sessionId == "B" && it.profile != null }
            scenario.onActivity { positive.performClick() }
            instrumentation.waitForIdleSync()
            assertEquals("B", preferences.getString("health_session_id", null)); assertEquals("fixture-B", preferences.getString("auth_token", null))
        }
    }
    @Test fun returningFromChildRefreshesAndTokenRotationDoesNotReload() {
        ActivityScenario.launch(ProfileActivity::class.java).use { scenario ->
            val model = model(scenario); ready(model)
            preferences.edit().putString("auth_token", "refreshed-token").commit(); instrumentation.waitForIdleSync()
            assertEquals(1, requests.size)
            scenario.moveToState(androidx.lifecycle.Lifecycle.State.STARTED)
            name = "Updated profile"
            scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
            ready(model) { it.profile?.name == "Updated profile" }
            assertEquals(2, requests.size)
        }
    }
    @Test fun editAndHealthConnectButtonsKeepTheirDestinations() {
        for ((id, className) in listOf(R.id.ToEditProfile to "com.example.myhealth.ui.notification.EditProfileActivity", R.id.profileHealthConnect to "com.example.myhealth.health.HealthConnectActivity")) {
            monitor = instrumentation.addMonitor(className, Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null), true)
            ActivityScenario.launch(ProfileActivity::class.java).use { scenario ->
                ready(model(scenario)); click(scenario, id); assertEquals(1, monitor!!.hits)
            }
            instrumentation.removeMonitor(monitor); monitor = null
        }
    }
    @Test fun confirmedLogoutClearsSessionRemindersAndHealthConnectionBeforeLogin() {
        for (slot in MedicationTimeSlot.values()) MedicationReminders.preferences(context).edit().putInt(slot.legacyKey + "_time_hour", 8).putInt(slot.legacyKey + "_time_minute", 15).commit()
        context.getSharedPreferences("health_connect", 0).edit().putBoolean("enabled", true).putString("owner", "A").commit()
        monitor = instrumentation.addMonitor("com.example.myhealth.ui.login.LoginActivity", Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null), true)
        ActivityScenario.launch(ProfileActivity::class.java).use { scenario ->
            ready(model(scenario)); val positive = logoutButton(scenario)
            scenario.onActivity { positive.performClick() }
            instrumentation.waitForIdleSync()
            assertNull(preferences.getString("auth_token", null)); assertNull(preferences.getString("health_session_id", null))
            assertFalse(context.getSharedPreferences("health_connect", 0).getBoolean("enabled", true))
            for (slot in MedicationTimeSlot.values()) assertEquals(-1, MedicationReminders.hour(context, slot))
            assertEquals(1, monitor!!.hits)
        }
    }
}
