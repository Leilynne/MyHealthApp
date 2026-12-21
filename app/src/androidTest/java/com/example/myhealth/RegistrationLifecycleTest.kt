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
import androidx.test.runner.lifecycle.ActivityLifecycleCallback
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.example.myhealth.network.ApiClient
import com.example.myhealth.network.ApiService
import com.example.myhealth.ui.login.LoginActivity
import com.example.myhealth.ui.login.LoginViewModel
import com.example.myhealth.ui.registration.RegisterActivity
import com.example.myhealth.ui.registration.RegistrationViewModel
import com.example.myhealth.ui.registration.RegistrationViewModel.Field
import com.example.myhealth.ui.registration.RegistrationViewModel.Issue
import com.google.android.material.datepicker.MaterialDatePicker
import java.time.LocalDate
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
class RegistrationLifecycleTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private lateinit var preferences: SharedPreferences
    private lateinit var original: Map<String, *>
    private var oldApi: Any? = null
    private val field = ApiClient::class.java.getDeclaredField("apiService").apply { isAccessible = true }
    private lateinit var client: OkHttpClient
    private val requests = CopyOnWriteArrayList<okhttp3.Request>()
    private val destinations = CopyOnWriteArrayList<Intent>()
    private val opened = CompletableDeferred<Intent>()
    private val blocked = CompletableDeferred<Unit>()
    private val replied = CompletableDeferred<Unit>()
    private val gate = CountDownLatch(1)
    @Volatile private var hold = false
    @Volatile private var code = 201
    @Volatile private var invalid = false
    @Volatile private var blockLogin = false
    private lateinit var monitor: Instrumentation.ActivityMonitor
    private val lifecycleCallbacks = mutableListOf<ActivityLifecycleCallback>()
    private var registrationMonitor: Instrumentation.ActivityMonitor? = null
    @Before fun setup() {
        preferences = context.getSharedPreferences("MyHealthPrefs", Context.MODE_PRIVATE); original = preferences.all
        preferences.edit().remove("auth_token").remove("refresh_token").remove("health_session_id").commit()
        oldApi = field.get(null)
        client = OkHttpClient.Builder().addInterceptor {
            val r = it.request(); requests += r
            assertEquals("POST", r.method); assertEquals("/api/register", r.url.encodedPath); assertNull(r.header("Authorization"))
            try {
                if (hold) { blocked.complete(Unit); check(gate.await(20, TimeUnit.SECONDS)) }
                val json = if (invalid) "{}" else """{"token":"registration-access","refreshToken":"registration-refresh"}"""
                Response.Builder().request(r).protocol(Protocol.HTTP_1_1).code(code).message("fixture").body(json.toResponseBody()).build()
            } finally { replied.complete(Unit) }
        }.build()
        field.set(null, Retrofit.Builder().baseUrl("https://fixture.invalid/").client(client)
            .addConverterFactory(GsonConverterFactory.create()).build().create(ApiService::class.java))
        monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (intent.component?.className == MainActivity::class.java.name || blockLogin && intent.component?.className == LoginActivity::class.java.name) {
                    destinations += Intent(intent); opened.complete(Intent(intent))
                    return Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
                }
                return null
            }
        }
        instrumentation.addMonitor(monitor)
    }
    @After fun cleanup() {
        gate.countDown(); instrumentation.removeMonitor(monitor)
        lifecycleCallbacks.forEach { ActivityLifecycleMonitorRegistry.getInstance().removeLifecycleCallback(it) }
        registrationMonitor?.let { instrumentation.removeMonitor(it) }; field.set(null, oldApi)
        preferences.edit().clear().apply { original.forEach { (key, value) -> when (value) {
            is String -> putString(key, value)
            is Int -> putInt(key, value)
            is Long -> putLong(key, value)
            is Boolean -> putBoolean(key, value)
            is Float -> putFloat(key, value)
        } } }.commit()
        client.dispatcher.executorService.shutdown(); client.connectionPool.evictAll()
    }
    private fun launch(screen: String = "heart") = ActivityScenario.launch<RegisterActivity>(Intent(context, RegisterActivity::class.java).putExtra("open_screen", screen))
    private fun model(scenario: ActivityScenario<RegisterActivity>): RegistrationViewModel {
        lateinit var model: RegistrationViewModel; scenario.onActivity { model = ViewModelProvider(it)[RegistrationViewModel::class.java] }; return model
    }
    private fun fill(model: RegistrationViewModel) {
        AuthComposeActions.input(compose, R.id.registrationName, "Fixture User")
        AuthComposeActions.input(compose, R.id.registrationEmailAddress, "fixture@example.com")
        AuthComposeActions.input(compose, R.id.registrationPass, "Registration-password-marker")
        AuthComposeActions.input(compose, R.id.myHeight, "180")
        AuthComposeActions.input(compose, R.id.weight, "72,55")
        instrumentation.runOnMainSync { model.selectDate(LocalDate.of(2000, 2, 29)) }
    }
    private fun click(scenario: ActivityScenario<RegisterActivity>, id: Int) = AuthComposeActions.click(compose, id)
    private fun issue(model: RegistrationViewModel, issue: Issue) {
        runBlocking { withTimeout(10000) { model.state.first { !it.sending && it.issue == issue } } }; instrumentation.waitForIdleSync()
    }
    private fun watch(activity: Activity, expected: Stage): CompletableDeferred<Unit> {
        val result = CompletableDeferred<Unit>()
        val callback = ActivityLifecycleCallback { current, stage -> if (current === activity && stage == expected) result.complete(Unit) }
        lifecycleCallbacks += callback
        ActivityLifecycleMonitorRegistry.getInstance().addLifecycleCallback(callback)
        return result
    }
    private fun opened(): Intent = runBlocking { withTimeout(10000) { opened.await() } }.also { instrumentation.waitForIdleSync() }
    @Test fun draftCalendarAndPasswordSurviveRotationButPasswordIsNotInParcel() {
        launch().use { scenario ->
            val model = model(scenario)
            fill(model); AuthComposeActions.click(compose, R.id.dateOfBirth)
            scenario.onActivity {
                it.supportFragmentManager.executePendingTransactions()
                val state = Bundle(); instrumentation.callActivityOnSaveInstanceState(it, state)
                val parcel = Parcel.obtain()
                try { parcel.writeBundle(state); assertFalse(String(parcel.marshall(), Charsets.UTF_16LE).contains("Registration-password-marker")) } finally { parcel.recycle() }
            }
            scenario.recreate(); assertSame(model, model(scenario))
            assertEquals("72,55", AuthComposeActions.text(compose, R.id.weight))
            assertEquals("Registration-password-marker", model.state.value.password)
            compose.onNodeWithTag(AuthComposeActions.tag(R.id.registrationPass)).assert(SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.Password))
            scenario.onActivity {
                val picker = it.supportFragmentManager.findFragmentByTag("registration-birth-date") as MaterialDatePicker<*>
                assertEquals(com.example.myhealth.ui.profile.BirthDates.pickerValue(LocalDate.of(2000, 2, 29)), picker.selection)
                picker.requireView().findViewById<View>(com.google.android.material.R.id.confirm_button).performClick()
            }
            assertTrue(requests.isEmpty()); assertEquals(LocalDate.of(2000, 2, 29), model.state.value.date)
        }
    }
    @Test fun rotationDuringPostKeepsSingleRequestSessionAndDestination() {
        hold = true
        launch("notification").use { scenario ->
            val model = model(scenario); fill(model); click(scenario, R.id.Registration)
            runBlocking { withTimeout(5000) { blocked.await() } }
            scenario.recreate(); assertSame(model, model(scenario)); assertEquals(1, requests.size)
            run { assertFalse(AuthComposeActions.enabled(compose, R.id.Registration)); assertFalse(AuthComposeActions.enabled(compose, R.id.registrationEmailAddress)) }
            gate.countDown(); assertEquals("notification", opened().getStringExtra("open_screen"))
            assertEquals(1, requests.size); assertEquals(1, destinations.size)
            assertEquals("registration-access", preferences.getString("auth_token", null)); assertEquals("registration-refresh", preferences.getString("refresh_token", null))
            assertNotNull(preferences.getString("health_session_id", null)); assertEquals("", model.state.value.password)
        }
    }
    @Test fun invalidFieldsDoNotCreateAccount() {
        launch().use { scenario ->
            click(scenario, R.id.Registration); instrumentation.waitForIdleSync()
            run {
                assertTrue(AuthComposeActions.error(compose, R.id.registrationName))
                assertTrue(AuthComposeActions.error(compose, R.id.dateOfBirth))
                assertTrue(AuthComposeActions.error(compose, R.id.registrationPass))
            }
            assertTrue(requests.isEmpty()); assertTrue(destinations.isEmpty())
        }
    }
    @Test fun failuresAndUnknownOutcomeKeepDraftAndNeverRetryAfterRotation() {
        launch().use { scenario ->
            val model = model(scenario); fill(model)
            for ((status, expected) in listOf(422 to Issue.REJECTED, 409 to Issue.CONFLICT, 503 to Issue.UNCERTAIN)) {
                code = status; click(scenario, R.id.Registration); issue(model, expected)
            }
            scenario.recreate(); assertSame(model, model(scenario)); assertEquals(3, requests.size)
            assertEquals(context.getString(R.string.registration_uncertain), AuthComposeActions.text(compose, R.id.registrationStatus)); assertTrue(AuthComposeActions.exists(compose, R.id.registrationLogin))
            code = 201; click(scenario, R.id.Registration); opened(); assertEquals(4, requests.size)
        }
    }
    @Test fun invalidSuccessfulReplyLeavesSessionUntouchedAndOffersLogin() {
        invalid = true
        launch().use { scenario ->
            val model = model(scenario); fill(model); click(scenario, R.id.Registration); issue(model, Issue.UNCERTAIN)
            assertNull(preferences.getString("auth_token", null)); assertTrue(destinations.isEmpty())
            assertTrue(AuthComposeActions.exists(compose, R.id.registrationLogin))
        }
    }
    @Test fun conflictRecoveryClearsOnlyOriginalSessionAndOpensLoginWithEmailAndRoute() {
        preferences.edit().putString("auth_token", "old-access").putString("health_session_id", "old-owner").commit()
        code = 409; blockLogin = true
        launch("notification").use { scenario ->
            val model = model(scenario); fill(model); click(scenario, R.id.Registration); issue(model, Issue.CONFLICT)
            click(scenario, R.id.registrationLogin)
            val login = opened(); assertEquals(LoginActivity::class.java.name, login.component!!.className)
            assertEquals("fixture@example.com", login.getStringExtra("email")); assertEquals("notification", login.getStringExtra("open_screen"))
            assertNull(preferences.getString("auth_token", null)); assertEquals(1, requests.size)
        }
    }
    @Test fun nameEmailLimitsKeyboardOrderAndPasswordVisibilityKeepDraftIndependent() {
        launch().use { scenario ->
            val model = model(scenario)
            AuthComposeActions.click(compose, R.id.registrationName)
            compose.onNodeWithTag(com.example.myhealth.ui.login.AuthTags.field(Field.NAME)).performImeAction()
            compose.onNodeWithTag(com.example.myhealth.ui.login.AuthTags.field(Field.WEIGHT)).assertIsFocused()
            AuthComposeActions.input(compose,R.id.registrationName,"A".repeat(256))
            AuthComposeActions.input(compose,R.id.registrationEmailAddress,"e".repeat(181))
            assertEquals(255,model.state.value.fields[Field.NAME]!!.length)
            assertEquals(180,model.state.value.fields[Field.EMAIL]!!.length)
            AuthComposeActions.input(compose,R.id.registrationPass,"Registration-visible-marker")
            val password=com.example.myhealth.ui.login.AuthTags.field(Field.PASSWORD)
            compose.onNodeWithTag(com.example.myhealth.ui.login.AuthTags.toggle(password)).performScrollTo().performClick()
            compose.onNodeWithTag(password).assertTextContains("Registration-visible-marker")
            compose.onNodeWithTag(com.example.myhealth.ui.login.AuthTags.toggle(password)).performClick()
            assertEquals("Registration-visible-marker",model.state.value.password)
            assertTrue(requests.isEmpty())
        }
    }
    @Test fun otherSessionDuringRegistrationClosesFormWithoutReplacingAccount() {
        hold = true
        launch().use { scenario ->
            val model = model(scenario); fill(model); click(scenario, R.id.Registration)
            runBlocking { withTimeout(5000) { blocked.await() } }
            preferences.edit().putString("auth_token", "other-access").putString("health_session_id", "other").commit()
            runBlocking { withTimeout(5000) { model.state.first { !it.sessionValid } } }
            gate.countDown(); runBlocking { withTimeout(5000) { replied.await() } }; instrumentation.waitForIdleSync()
            assertEquals("other-access", preferences.getString("auth_token", null)); assertEquals("other", preferences.getString("health_session_id", null))
            assertEquals("", model.state.value.password); assertTrue(destinations.isEmpty())
        }
    }
    private fun openRegistrationFromLogin(scenario: ActivityScenario<LoginActivity>): RegisterActivity {
        registrationMonitor = instrumentation.addMonitor(RegisterActivity::class.java.name, null, false)
        AuthComposeActions.click(compose, R.id.buttonRegistration)
        val activity = instrumentation.waitForMonitorWithTimeout(registrationMonitor, 5000) as? RegisterActivity
        assertNotNull(activity); instrumentation.waitForIdleSync(); return activity!!
    }
    @Test fun loginRegistrationSuccessDelegatesOneMainTransitionAndPreservesRoute() {
        val intent = Intent(context, LoginActivity::class.java).putExtra("open_screen", "notification")
        ActivityScenario.launch<LoginActivity>(intent).use { scenario ->
            lateinit var destroyed: CompletableDeferred<Unit>
            scenario.onActivity { destroyed = watch(it, Stage.DESTROYED) }
            AuthComposeActions.input(compose, R.id.registrationPassword, "parent-password")
            val registration = openRegistrationFromLogin(scenario)
            lateinit var model: RegistrationViewModel
            instrumentation.runOnMainSync { model = ViewModelProvider(registration)[RegistrationViewModel::class.java] }
            fill(model); AuthComposeActions.click(compose, R.id.Registration)
            assertEquals("notification", opened().getStringExtra("open_screen")); assertEquals(1, destinations.size)
            assertEquals(1, requests.size); assertEquals("/api/register", requests.single().url.encodedPath)
            runBlocking { withTimeout(10000) { destroyed.await() } }
        }
    }
    @Test fun recoveryReturnsToParentLoginWithEmailAndWithoutPasswordOrExtraActivity() {
        code = 409
        ActivityScenario.launch<LoginActivity>(Intent(context, LoginActivity::class.java).putExtra("open_screen", "notification")).use { scenario ->
            lateinit var login: LoginViewModel
            lateinit var parent: LoginActivity
            scenario.onActivity { parent = it; login = ViewModelProvider(it)[LoginViewModel::class.java] }
            AuthComposeActions.input(compose, R.id.registrationPassword, "parent-password")
            val registration = openRegistrationFromLogin(scenario)
            lateinit var model: RegistrationViewModel
            instrumentation.runOnMainSync { model = ViewModelProvider(registration)[RegistrationViewModel::class.java] }
            fill(model); AuthComposeActions.click(compose, R.id.Registration)
            issue(model, Issue.CONFLICT)
            lateinit var resumed: CompletableDeferred<Unit>
            // The parent is currently stopped behind registration.
            instrumentation.runOnMainSync {
                resumed = watch(parent, Stage.RESUMED)

            }
            AuthComposeActions.click(compose, R.id.registrationLogin)
            runBlocking { withTimeout(10000) { resumed.await() } }
            runBlocking { withTimeout(5000) { login.state.first { it.email == "fixture@example.com" && it.password.isEmpty() } } }; instrumentation.waitForIdleSync()
            assertTrue(destinations.isEmpty()); assertEquals(1, requests.size)
            assertEquals("fixture@example.com", AuthComposeActions.text(compose, R.id.registrationEmail)); assertEquals("", AuthComposeActions.text(compose, R.id.registrationPassword))
        }
    }
}
