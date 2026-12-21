package com.example.myhealth

import android.app.Activity
import android.app.Instrumentation
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.os.Parcel
import android.view.View
import android.widget.TextView
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myhealth.network.ApiClient
import com.example.myhealth.network.ApiService
import com.example.myhealth.network.SessionScope
import com.example.myhealth.ui.notification.EditProfileActivity
import com.example.myhealth.ui.notification.MedicationReminders
import com.example.myhealth.ui.notification.MedicationTimeSlot
import com.example.myhealth.ui.profile.EditProfileViewModel
import com.example.myhealth.ui.profile.EditProfileViewModel.Submission
import com.google.android.material.datepicker.MaterialDatePicker
import com.google.gson.JsonObject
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

@RunWith(AndroidJUnit4::class)
class EditProfileLifecycleTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private lateinit var preferences: SharedPreferences
    private lateinit var original: Map<String, *>
    private lateinit var reminders: Map<String, *>
    private var oldApi: Any? = null
    private val field = ApiClient::class.java.getDeclaredField("apiService").apply { isAccessible = true }
    private lateinit var client: OkHttpClient
    private val requests = CopyOnWriteArrayList<okhttp3.Request>()
    private val updates = CopyOnWriteArrayList<JsonObject>()
    private val blocked = CompletableDeferred<Unit>()
    private val gate = CountDownLatch(1)
    @Volatile private var holdGet = false
    @Volatile private var holdPatch = false
    @Volatile private var getStatus = 200
    @Volatile private var patchStatus = 200
    private var monitor: Instrumentation.ActivityMonitor? = null
    @Before fun setup() {
        preferences = context.getSharedPreferences("MyHealthPrefs", Context.MODE_PRIVATE)
        original = preferences.all; reminders = MedicationReminders.preferences(context).all
        preferences.edit().putString("auth_token", "fixture-edit").putString("health_session_id", "A").commit()
        oldApi = field.get(null)
        client = OkHttpClient.Builder().addInterceptor {
            val r = it.request(); requests += r
            assertEquals("A", r.tag(SessionScope::class.java)?.id)
            if (holdGet && r.method == "GET" || holdPatch && r.method == "PATCH") { blocked.complete(Unit); check(gate.await(20, TimeUnit.SECONDS)) }
            val profile = JsonParser.parseString("""{"name":"Fixture","email":"fixture@example.com","dateOfBirth":"2000-02-29","height":180,"targetWeight":72.5}""").asJsonObject
            val code = if (r.method == "PATCH") {
                assertEquals("/api/user/edit", r.url.encodedPath)
                val buffer = okio.Buffer(); r.body!!.writeTo(buffer)
                val update = JsonParser.parseString(buffer.readUtf8()).asJsonObject; updates += update
                update.entrySet().filter { (key, _) -> key != "password" }.forEach { (key, value) -> profile.add(key, value) }
                patchStatus
            } else { assertEquals("/api/user/current", r.url.encodedPath); getStatus }
            Response.Builder().request(r).protocol(Protocol.HTTP_1_1).code(code).message("fixture").body(profile.toString().toResponseBody()).build()
        }.build()
        field.set(null, Retrofit.Builder().baseUrl("https://fixture.invalid/").client(client)
            .addConverterFactory(GsonConverterFactory.create()).build().create(ApiService::class.java))
    }
    @After fun cleanup() {
        gate.countDown(); monitor?.let { instrumentation.removeMonitor(it) }; field.set(null, oldApi)
        restore(preferences, original); restore(MedicationReminders.preferences(context), reminders)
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
    private fun launch() = ActivityScenario.launchActivityForResult<EditProfileActivity>(Intent(context, EditProfileActivity::class.java))
    private fun model(scenario: ActivityScenario<EditProfileActivity>): EditProfileViewModel {
        lateinit var model: EditProfileViewModel
        scenario.onActivity { model = ViewModelProvider(it)[EditProfileViewModel::class.java] }
        return model
    }
    private fun ready(model: EditProfileViewModel, predicate: (EditProfileViewModel.UiState) -> Boolean = { it.loaded }) {
        runBlocking { withTimeout(10000) { model.state.first { !it.loading && predicate(it) } } }; instrumentation.waitForIdleSync()
    }
    private fun submitted(model: EditProfileViewModel, submission: Submission) {
        runBlocking { withTimeout(10000) { model.state.first { it.submission == submission } } }; instrumentation.waitForIdleSync()
    }
    private fun click(scenario: ActivityScenario<EditProfileActivity>, id: Int) = ProfileComposeActions.click(compose, id)
    @Test fun rotationKeepsPendingLoadAndLaterDraftCalendarAndPasswordWithoutSavingPassword() {
        holdGet = true
        launch().use { scenario ->
            val model = model(scenario); runBlocking { withTimeout(5000) { blocked.await() } }
            scenario.recreate(); assertSame(model, model(scenario)); assertEquals(1, requests.size)
            gate.countDown(); ready(model)
            run {
                ProfileComposeActions.input(compose, R.id.heightProfileEdit, "181")
                ProfileComposeActions.input(compose, R.id.ProfilePassEdit, "Fixture-secret-marker")
                ProfileComposeActions.click(compose, R.id.dateOfBirthProfileEdit)
            }
            scenario.onActivity {
                it.supportFragmentManager.executePendingTransactions()
                val saved = Bundle(); instrumentation.callActivityOnSaveInstanceState(it, saved)
                val parcel = Parcel.obtain()
                try { parcel.writeBundle(saved); assertFalse(String(parcel.marshall(), Charsets.UTF_16LE).contains("Fixture-secret-marker")) } finally { parcel.recycle() }
            }
            scenario.recreate(); assertSame(model, model(scenario)); ready(model)
            run {
                assertEquals("181", ProfileComposeActions.text(compose, R.id.heightProfileEdit))
                assertEquals("Fixture-secret-marker", model.state.value.password)
                compose.onNodeWithTag(ProfileComposeActions.tag(R.id.ProfilePassEdit)).assert(SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.Password))
            }
            scenario.onActivity {
                val picker = it.supportFragmentManager.findFragmentByTag("profile-birth-date") as MaterialDatePicker<*>
                picker.requireView().findViewById<View>(com.google.android.material.R.id.confirm_button).performClick()
            }
            assertEquals(1, requests.size)
        }
    }
    @Test fun rotationDuringPatchKeepsOneSaveAndReturnsResult() {
        holdPatch = true
        launch().use { scenario ->
            val model = model(scenario); ready(model)
            run { ProfileComposeActions.input(compose, R.id.weightProfileEdit, "73,25") }
            click(scenario, R.id.saveProfile); runBlocking { withTimeout(5000) { blocked.await() } }
            scenario.recreate(); assertSame(model, model(scenario))
            run { assertFalse(ProfileComposeActions.enabled(compose, R.id.saveProfile)); assertFalse(ProfileComposeActions.enabled(compose, R.id.profileNameEdit)) }
            gate.countDown(); assertEquals(Activity.RESULT_OK, scenario.result.resultCode)
            assertEquals(1, updates.size); assertEquals(73.25, updates.single().get("targetWeight").asDouble, 0.0)
            assertFalse(updates.single().has("password"))
        }
    }
    @Test fun loadFailureAndPatchFailureExposeRetryAndDoNotResendOnRotation() {
        getStatus = 503
        launch().use { scenario ->
            val model = model(scenario); ready(model) { it.loadError != null }
            getStatus = 200; click(scenario, R.id.retryEditProfile); ready(model)
            patchStatus = 422; click(scenario, R.id.saveProfile); submitted(model, Submission.FAILED)
            patchStatus = 503; click(scenario, R.id.saveProfile); submitted(model, Submission.UNCERTAIN)
            scenario.recreate(); ready(model); assertEquals(2, updates.size)
            run { assertEquals(context.getString(R.string.profile_edit_save_uncertain), ProfileComposeActions.text(compose, R.id.editProfileStatus)) }
            patchStatus = 200; click(scenario, R.id.saveProfile); assertEquals(Activity.RESULT_OK, scenario.result.resultCode)
            assertEquals(3, updates.size)
        }
    }
    @Test fun invalidFieldsDoNotSendPatchAndDateStaysCalendarBased() {
        launch().use { scenario ->
            val model = model(scenario); ready(model)
            run {
                ProfileComposeActions.input(compose, R.id.profileNameEdit, "x")
                ProfileComposeActions.input(compose, R.id.ProfilePassEdit, "short")
                ProfileComposeActions.click(compose, R.id.saveProfile)
            }
            instrumentation.waitForIdleSync()
            assertTrue(updates.isEmpty())
            run {
                assertTrue(ProfileComposeActions.error(compose, R.id.profileNameEdit))
                assertTrue(ProfileComposeActions.error(compose, R.id.ProfilePassEdit))
            }
            assertEquals(java.time.LocalDate.of(2000, 2, 29), model.state.value.date)
        }
    }
    @Test fun numericReplacementBoundsAndPasswordVisibilityPreserveIndependentDraftFields() {
        launch().use { scenario ->
            val model = model(scenario); ready(model)
            ProfileComposeActions.click(compose, R.id.profileNameEdit)
            compose.onNodeWithTag(com.example.myhealth.ui.profile.ProfileTags.field(EditProfileViewModel.Field.NAME)).performImeAction()
            compose.onNodeWithTag(com.example.myhealth.ui.profile.ProfileTags.field(EditProfileViewModel.Field.HEIGHT)).assertIsFocused()
            ProfileComposeActions.input(compose, R.id.heightProfileEdit, "2147483647")
            ProfileComposeActions.input(compose, R.id.heightProfileEdit, "9999999999")
            assertEquals("2147483647", ProfileComposeActions.text(compose, R.id.heightProfileEdit))
            ProfileComposeActions.input(compose, R.id.heightProfileEdit, "")
            assertEquals("", model.state.value.height)
            ProfileComposeActions.input(compose, R.id.heightProfileEdit, "181")
            ProfileComposeActions.input(compose, R.id.weightProfileEdit, "73,123456")
            ProfileComposeActions.input(compose, R.id.weightProfileEdit, "73,1234567")
            assertEquals("73,123456", ProfileComposeActions.text(compose, R.id.weightProfileEdit))
            ProfileComposeActions.input(compose, R.id.ProfilePassEdit, "Fixture-visible-password")
            compose.onNodeWithTag(com.example.myhealth.ui.profile.ProfileTags.PASSWORD_TOGGLE).performScrollTo().performClick()
            compose.onNodeWithTag(com.example.myhealth.ui.profile.ProfileTags.field(EditProfileViewModel.Field.PASSWORD)).assertTextContains("Fixture-visible-password")
            compose.onNodeWithTag(com.example.myhealth.ui.profile.ProfileTags.PASSWORD_TOGGLE).performClick()
            assertEquals("181", model.state.value.height)
            assertEquals("73,123456", model.state.value.weight)
            assertEquals("Fixture", model.state.value.name)
            ProfileComposeActions.input(compose, R.id.profileNameEdit, "A".repeat(256))
            assertEquals("A".repeat(255), model.state.value.name)
            assertTrue(updates.isEmpty())
        }
    }
    @Test fun changingAccountDuringLoadClosesEditorWithoutLoadingNewOwner() {
        holdGet = true
        launch().use { scenario ->
            val model = model(scenario); runBlocking { withTimeout(5000) { blocked.await() } }
            preferences.edit().putString("auth_token", "fixture-B").putString("health_session_id", "B").commit()
            assertEquals(Activity.RESULT_CANCELED, scenario.result.resultCode); gate.countDown()
            assertFalse(model.state.value.sessionValid); assertEquals("", model.state.value.name)
            assertEquals(1, requests.size); assertEquals("B", preferences.getString("health_session_id", null))
        }
    }
    @Test fun changingAccountDuringPasswordPatchCannotLogoutNewOwnerOrDeliverSuccess() {
        holdPatch = true
        monitor = instrumentation.addMonitor("com.example.myhealth.ui.login.LoginActivity", Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null), true)
        launch().use { scenario ->
            val model = model(scenario); ready(model)
            run { ProfileComposeActions.input(compose, R.id.ProfilePassEdit, "Fixture-password") }
            click(scenario, R.id.saveProfile); runBlocking { withTimeout(5000) { blocked.await() } }
            preferences.edit().putString("auth_token", "fixture-B").putString("health_session_id", "B").commit()
            assertEquals(Activity.RESULT_CANCELED, scenario.result.resultCode); gate.countDown(); instrumentation.waitForIdleSync()
            assertFalse(model.state.value.sessionValid); assertNull(model.takeCompletion())
            assertEquals("fixture-B", preferences.getString("auth_token", null)); assertEquals(0, monitor!!.hits)
        }
    }
    @Test fun successfulPasswordChangeClearsSessionAndRemindersAndOpensLoginOnce() {
        for (slot in MedicationTimeSlot.values()) MedicationReminders.preferences(context).edit().putInt(slot.legacyKey + "_time_hour", 8).commit()
        monitor = instrumentation.addMonitor("com.example.myhealth.ui.login.LoginActivity", Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null), true)
        launch().use { scenario ->
            val model = model(scenario); ready(model)
            run { ProfileComposeActions.input(compose, R.id.ProfilePassEdit, "Fixture-password") }
            click(scenario, R.id.saveProfile); assertEquals(Activity.RESULT_CANCELED, scenario.result.resultCode)
            instrumentation.waitForIdleSync()
            assertEquals(1, updates.size); assertEquals("Fixture-password", updates.single().get("password").asString)
            assertEquals(1, monitor!!.hits); assertNull(preferences.getString("auth_token", null)); assertNull(preferences.getString("health_session_id", null))
            for (slot in MedicationTimeSlot.values()) assertEquals(-1, MedicationReminders.hour(context, slot))
        }
    }
}
