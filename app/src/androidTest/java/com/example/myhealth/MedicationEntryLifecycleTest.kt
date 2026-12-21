package com.example.myhealth

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.view.View
import android.widget.TextView
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleCallback
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.example.myhealth.network.ApiClient
import com.example.myhealth.network.ApiService
import com.example.myhealth.network.SessionScope
import com.example.myhealth.ui.notification.AddLsDiaryActivity
import com.example.myhealth.ui.notification.AddLsListActivity
import com.example.myhealth.ui.notification.MedicationEntryViewModel
import com.example.myhealth.ui.notification.MedicationEntryViewModel.Submission
import com.google.gson.JsonParser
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
import okio.Buffer
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import org.junit.Rule
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

/** Fixture HTTP only; no production writes or reminder changes. */
@RunWith(AndroidJUnit4::class)
class MedicationEntryLifecycleTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private lateinit var preferences: SharedPreferences
    private lateinit var reminders: SharedPreferences
    private lateinit var original: Map<String, *>
    private lateinit var originalReminders: Map<String, *>
    private var oldApi: Any? = null
    private val field = ApiClient::class.java.getDeclaredField("apiService").apply { isAccessible = true }
    private lateinit var client: OkHttpClient
    private val requests = CopyOnWriteArrayList<okhttp3.Request>()
    private val gate = CountDownLatch(1)
    private val started = CompletableDeferred<Unit>()
    private val replied = CompletableDeferred<Unit>()
    private val closed = CompletableDeferred<Unit>()
    @Volatile private var hold = false
    @Volatile private var status = 201
    private val callback = ActivityLifecycleCallback { activity, stage ->
        if (activity is AddLsDiaryActivity && stage == Stage.DESTROYED && !activity.isChangingConfigurations) closed.complete(Unit)
    }
    @Before fun setup() {
        preferences = context.getSharedPreferences("MyHealthPrefs", Context.MODE_PRIVATE)
        reminders = context.getSharedPreferences("notification_prefs", Context.MODE_PRIVATE)
        original = preferences.all; originalReminders = reminders.all
        preferences.edit().putString("auth_token", "fixture").putString("health_session_id", "A")
            .putString("dinner_medicine_name", "Legacy stays").commit()
        oldApi = field.get(null)
        client = OkHttpClient.Builder().addInterceptor {
            val request = it.request(); requests += request
            assertEquals("POST", request.method); assertEquals("/api/medication-schedule", request.url.encodedPath)
            assertNotNull(request.tag(SessionScope::class.java))
            assertEquals("application/ld+json", request.body!!.contentType().toString())
            val buffer = Buffer(); request.body!!.writeTo(buffer)
            val body = JsonParser.parseString(buffer.readUtf8()).asJsonObject
            assertEquals(setOf("medicineId", "timeOfDay"), body.keySet()); assertEquals(12, body.get("medicineId").asInt)
            val time = body.get("timeOfDay").asString
            started.complete(Unit)
            try {
                if (hold) check(gate.await(20, TimeUnit.SECONDS))
                Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(status).message("fixture")
                    .body("""{"medicationScheduleId":600,"medicineId":12,"timeOfDay":"$time"}""".toResponseBody()).build()
            } finally { replied.complete(Unit) }
        }.build()
        field.set(null, Retrofit.Builder().baseUrl("https://fixture.invalid/").client(client)
            .addConverterFactory(GsonConverterFactory.create()).build().create(ApiService::class.java))
        instrumentation.runOnMainSync { ActivityLifecycleMonitorRegistry.getInstance().addLifecycleCallback(callback) }
    }
    @After fun cleanup() {
        gate.countDown()
        instrumentation.runOnMainSync { ActivityLifecycleMonitorRegistry.getInstance().removeLifecycleCallback(callback) }
        field.set(null, oldApi)
        preferences.edit().clear().apply { original.forEach { (key, value) -> when (value) {
            is String -> putString(key, value)
            is Int -> putInt(key, value)
            is Long -> putLong(key, value)
            is Boolean -> putBoolean(key, value)
            is Float -> putFloat(key, value)
        } } }.commit()
        assertEquals(originalReminders, reminders.all)
        client.dispatcher.executorService.shutdown(); client.connectionPool.evictAll()
    }
    private fun intent(slot: String = "dinner", owner: String? = "A") = Intent(context, AddLsDiaryActivity::class.java)
        .putExtra("medicine_id", 12).putExtra("medicine_name", "Medicine").putExtra("medicine_description", "Details")
        .putExtra("time_of_day", slot).putExtra(AddLsListActivity.EXTRA_OWNER, owner)
    private fun model(scenario: ActivityScenario<AddLsDiaryActivity>): MedicationEntryViewModel {
        lateinit var result: MedicationEntryViewModel
        scenario.onActivity { result = ViewModelProvider(it)[MedicationEntryViewModel::class.java] }; return result
    }
    private fun waitFor(model: MedicationEntryViewModel, submission: Submission) {
        runBlocking { withTimeout(5000) { model.state.first { it.submission == submission } } }
        instrumentation.waitForIdleSync()
    }
    private fun finish(scenario: ActivityScenario<AddLsDiaryActivity>, result: Int = Activity.RESULT_OK) {
        runBlocking { withTimeout(5000) { closed.await() } }
        assertEquals(result, scenario.result.resultCode)
    }
    private fun click(scenario: ActivityScenario<AddLsDiaryActivity>) = MedicationComposeActions.click(compose,R.id.saveLs)

    @Test fun readonlyContextAndNullableDescriptionSurviveRecreationWithoutPost() {
        val i = intent().putExtra("medicine_description", null as String?)
        ActivityScenario.launchActivityForResult<AddLsDiaryActivity>(i).use { scenario ->
            scenario.recreate()
            assertEquals("evening", model(scenario).state.value.entry!!.slot)
            run {
                assertEquals("Medicine", MedicationComposeActions.text(compose,R.id.nameLs))
                assertEquals("", MedicationComposeActions.text(compose,R.id.viewDiscriptionLs))
                MedicationComposeActions.readonly(compose)
                assertTrue(MedicationComposeActions.enabled(compose,R.id.saveLs))
            }
            assertTrue(requests.isEmpty())
        }
    }
    @Test fun rotationAndTokenRefreshKeepOnePostAndReturnSuccess() {
        hold = true
        ActivityScenario.launchActivityForResult<AddLsDiaryActivity>(intent()).use { scenario ->
            val originalModel = model(scenario)
            val save = MedicationComposeActions.action(compose,com.example.myhealth.ui.notification.MedicationTags.SAVE)
            scenario.onActivity {save();save()}
            runBlocking { withTimeout(5000) { started.await() } }
            scenario.recreate(); assertSame(originalModel, model(scenario))
            preferences.edit().putString("auth_token", "rotated").commit()
            run {
                assertFalse(MedicationComposeActions.enabled(compose,R.id.saveLs))
                assertTrue(MedicationComposeActions.exists(compose,R.id.medicationSaveProgress))
                assertEquals("Details", MedicationComposeActions.text(compose,R.id.viewDiscriptionLs))
            }
            assertEquals(1, requests.size); gate.countDown(); finish(scenario)
            assertEquals(1, requests.size); assertEquals("Legacy stays", preferences.getString("dinner_medicine_name", null))
        }
    }
    @Test fun httpRejectionKeepsContextAndOnlyExplicitRetryPostsAgain() {
        status = 422
        ActivityScenario.launchActivityForResult<AddLsDiaryActivity>(intent("lunch")).use { scenario ->
            val vm = model(scenario); click(scenario); waitFor(vm, Submission.FAILED)
            scenario.recreate()
            run {
                assertEquals("Details", MedicationComposeActions.text(compose,R.id.viewDiscriptionLs))
                assertTrue(MedicationComposeActions.enabled(compose,R.id.saveLs))
                assertTrue(MedicationComposeActions.exists(compose,R.id.medicationSaveStatus))
            }
            assertEquals(1, requests.size); status = 201; click(scenario); finish(scenario); assertEquals(2, requests.size)
            val buffer = Buffer(); requests.last().body!!.writeTo(buffer)
            assertEquals("noon", JsonParser.parseString(buffer.readUtf8()).asJsonObject.get("timeOfDay").asString)
        }
    }
    @Test fun uncertainResponseSurvivesRotationWithoutAutomaticRetry() {
        status = 503
        ActivityScenario.launchActivityForResult<AddLsDiaryActivity>(intent()).use { scenario ->
            val vm = model(scenario); click(scenario); waitFor(vm, Submission.UNCERTAIN); scenario.recreate()
            run {
                assertEquals(context.getString(R.string.medication_save_uncertain), MedicationComposeActions.text(compose,R.id.medicationSaveStatus))
                assertEquals(context.getString(R.string.medication_save_again), MedicationComposeActions.text(compose,R.id.saveLs))
            }
            assertEquals(1, requests.size); status = 201; click(scenario); finish(scenario); assertEquals(2, requests.size)
        }
    }
    @Test fun staleCatalogOwnerCannotPostUnderNewAccount() {
        preferences.edit().putString("health_session_id", "B").commit()
        ActivityScenario.launchActivityForResult<AddLsDiaryActivity>(intent()).use { finish(it, Activity.RESULT_CANCELED) }
        assertTrue(requests.isEmpty())
    }
    private fun changeOwnerDuringPost(owner: String?) {
        hold = true
        ActivityScenario.launchActivityForResult<AddLsDiaryActivity>(intent()).use { scenario ->
            val vm = model(scenario); click(scenario)
            runBlocking { withTimeout(5000) { started.await() } }
            preferences.edit().apply { if (owner == null) remove("auth_token") else putString("health_session_id", owner) }.commit()
            finish(scenario, Activity.RESULT_CANCELED)
            assertFalse(vm.state.value.sessionValid); assertNull(vm.state.value.entry)
            gate.countDown(); runBlocking { withTimeout(5000) { replied.await() } }; instrumentation.waitForIdleSync()
            assertNull(vm.pendingResult()); assertEquals(1, requests.size); assertEquals("A", requests.single().tag(SessionScope::class.java)?.id)
        }
    }
    @Test fun accountSwitchCancelsSubmissionAndIgnoresLateSuccess() { changeOwnerDuringPost("B") }
    @Test fun logoutCancelsSubmissionAndIgnoresLateSuccess() { changeOwnerDuringPost(null) }
    @Test fun invalidContextReturnsCanceledWithoutPost() {
        ActivityScenario.launchActivityForResult<AddLsDiaryActivity>(intent().putExtra("medicine_id", 0)).use { finish(it, Activity.RESULT_CANCELED) }
        assertTrue(requests.isEmpty())
    }
    @Test fun legacyCallerWithoutOwnerGetsScopedPost() {
        preferences.edit().remove("health_session_id").commit()
        val i = intent("morning").apply { removeExtra(AddLsListActivity.EXTRA_OWNER) }
        ActivityScenario.launchActivityForResult<AddLsDiaryActivity>(i).use { scenario -> click(scenario); finish(scenario) }
        assertEquals(1, requests.size)
        assertEquals(preferences.getString("health_session_id", null), requests.single().tag(SessionScope::class.java)?.id)
    }
}
