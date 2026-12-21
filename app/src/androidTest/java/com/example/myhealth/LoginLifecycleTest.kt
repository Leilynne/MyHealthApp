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
import com.example.myhealth.ui.login.LoginActivity
import com.example.myhealth.ui.login.LoginViewModel
import java.io.IOException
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
class LoginLifecycleTest {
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
    private val gate = CountDownLatch(1)
    @Volatile private var hold = false
    @Volatile private var code = 200
    @Volatile private var invalid = false
    @Volatile private var offline = false
    private lateinit var monitor: Instrumentation.ActivityMonitor
    @Before fun setup() {
        preferences = context.getSharedPreferences("MyHealthPrefs", Context.MODE_PRIVATE); original = preferences.all
        preferences.edit().remove("auth_token").remove("refresh_token").remove("health_session_id").commit()
        oldApi = field.get(null)
        client = OkHttpClient.Builder().addInterceptor {
            val r = it.request(); requests += r
            assertEquals("POST", r.method); assertEquals("/api/login", r.url.encodedPath); assertNull(r.header("Authorization"))
            if (hold) { blocked.complete(Unit); check(gate.await(20, TimeUnit.SECONDS)) }
            if (offline) throw IOException("fixture offline")
            val json = if (invalid) "{}" else """{"token":"fixture-access","refreshToken":"fixture-refresh"}"""
            Response.Builder().request(r).protocol(Protocol.HTTP_1_1).code(code).message("fixture").body(json.toResponseBody()).build()
        }.build()
        field.set(null, Retrofit.Builder().baseUrl("https://fixture.invalid/").client(client)
            .addConverterFactory(GsonConverterFactory.create()).build().create(ApiService::class.java))
        monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (intent.component?.className in setOf(MainActivity::class.java.name, "com.example.myhealth.ui.registration.RegisterActivity")) {
                    destinations += Intent(intent); opened.complete(Intent(intent))
                    return Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
                }
                return null
            }
        }
        instrumentation.addMonitor(monitor)
    }
    @After fun cleanup() {
        gate.countDown(); instrumentation.removeMonitor(monitor); field.set(null, oldApi)
        preferences.edit().clear().apply { original.forEach { (key, value) -> when (value) {
            is String -> putString(key, value)
            is Int -> putInt(key, value)
            is Long -> putLong(key, value)
            is Boolean -> putBoolean(key, value)
            is Float -> putFloat(key, value)
        } } }.commit()
        client.dispatcher.executorService.shutdown(); client.connectionPool.evictAll()
    }
    private fun launch(screen: String = "heart") = ActivityScenario.launch<LoginActivity>(Intent(context, LoginActivity::class.java).putExtra("open_screen", screen))
    private fun model(scenario: ActivityScenario<LoginActivity>): LoginViewModel {
        lateinit var model: LoginViewModel; scenario.onActivity { model = ViewModelProvider(it)[LoginViewModel::class.java] }; return model
    }
    private fun fill(scenario: ActivityScenario<LoginActivity>) {
        AuthComposeActions.input(compose, R.id.registrationEmail, "fixture@example.com")
        AuthComposeActions.input(compose, R.id.registrationPassword, "Fixture-password-marker")
    }
    private fun click(scenario: ActivityScenario<LoginActivity>, id: Int) = AuthComposeActions.click(compose, id)
    private fun issue(model: LoginViewModel, issue: LoginViewModel.Issue) {
        runBlocking { withTimeout(10000) { model.state.first { !it.sending && it.issue == issue } } }; instrumentation.waitForIdleSync()
    }
    private fun opened(): Intent = runBlocking { withTimeout(10000) { opened.await() } }.also { instrumentation.waitForIdleSync() }
    @Test fun rotationDuringLoginKeepsOnePostAndPasswordInMemoryOnlyAndNavigatesOnce() {
        hold = true
        launch("notification").use { scenario ->
            val model = model(scenario); fill(scenario); click(scenario, R.id.buttonNewRegistration)
            runBlocking { withTimeout(5000) { blocked.await() } }
            scenario.onActivity {
                val saved = Bundle(); instrumentation.callActivityOnSaveInstanceState(it, saved)
                val parcel = Parcel.obtain()
                try { parcel.writeBundle(saved); assertFalse(String(parcel.marshall(), Charsets.UTF_16LE).contains("Fixture-password-marker")) } finally { parcel.recycle() }
            }
            scenario.recreate(); assertSame(model, model(scenario)); assertEquals(1, requests.size)
            run {
                compose.onNodeWithTag(com.example.myhealth.ui.login.AuthTags.LOGIN_PASSWORD)
                    .assert(SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.Password))
                assertFalse(AuthComposeActions.enabled(compose, R.id.buttonNewRegistration)); assertFalse(AuthComposeActions.enabled(compose, R.id.buttonRegistration))
            }
            gate.countDown(); val intent = opened()
            assertEquals("notification", intent.getStringExtra("open_screen")); assertEquals(1, destinations.size)
            assertEquals("fixture-access", preferences.getString("auth_token", null)); assertEquals("fixture-refresh", preferences.getString("refresh_token", null))
            assertNotNull(preferences.getString("health_session_id", null)); assertEquals("", model.state.value.password)
        }
    }
    @Test fun rejectedLoginKeepsFieldsAndRequiresExplicitRetryAfterRecreation() {
        code = 401
        launch().use { scenario ->
            val model = model(scenario); fill(scenario); click(scenario, R.id.buttonNewRegistration); issue(model, LoginViewModel.Issue.REJECTED)
            scenario.recreate(); assertSame(model, model(scenario)); assertEquals(1, requests.size)
            run { assertEquals(context.getString(R.string.login_rejected), AuthComposeActions.text(compose, R.id.loginStatus)) }
            assertNull(preferences.getString("auth_token", null)); code = 200; click(scenario, R.id.buttonNewRegistration)
            assertEquals("heart", opened().getStringExtra("open_screen")); assertEquals(2, requests.size)
        }
    }
    @Test fun invalidFieldsDoNotSendLogin() {
        launch().use { scenario ->
            click(scenario, R.id.buttonNewRegistration); instrumentation.waitForIdleSync()
            run {
                assertTrue(AuthComposeActions.error(compose, R.id.registrationEmail))
                assertTrue(AuthComposeActions.error(compose, R.id.registrationPassword))
            }
            assertTrue(requests.isEmpty()); assertTrue(destinations.isEmpty())
        }
    }
    @Test fun invalidSuccessfulResponseDoesNotStoreSessionOrNavigate() {
        invalid = true
        launch().use { scenario ->
            val model = model(scenario); fill(scenario); click(scenario, R.id.buttonNewRegistration); issue(model, LoginViewModel.Issue.INVALID_RESPONSE)
            assertNull(preferences.getString("auth_token", null)); assertTrue(destinations.isEmpty())
            invalid = false; click(scenario, R.id.buttonNewRegistration); opened(); assertEquals(2, requests.size)
        }
    }
    @Test fun legacyExistingTokenOpensRequestedScreenWithoutLoginRequest() {
        preferences.edit().putString("auth_token", "existing-access").remove("health_session_id").commit()
        launch("notification").use {
            assertEquals("notification", opened().getStringExtra("open_screen")); assertTrue(requests.isEmpty())
            assertEquals("existing-access", preferences.getString("auth_token", null)); assertNotNull(preferences.getString("health_session_id", null))
            assertEquals(1, destinations.size)
        }
    }
    @Test fun externalSessionWhileLoginIsPendingCannotBeOverwrittenByLateReply() {
        hold = true
        launch("notification").use { scenario ->
            fill(scenario); click(scenario, R.id.buttonNewRegistration)
            runBlocking { withTimeout(5000) { blocked.await() } }
            preferences.edit().putString("auth_token", "external-access").putString("refresh_token", "external-refresh").putString("health_session_id", "external").commit()
            assertEquals("notification", opened().getStringExtra("open_screen")); gate.countDown()
            assertEquals("external-access", preferences.getString("auth_token", null)); assertEquals("external", preferences.getString("health_session_id", null))
            assertEquals(1, destinations.size)
        }
    }
    @Test fun registrationButtonKeepsItsDestination() {
        launch().use { scenario ->
            click(scenario, R.id.buttonRegistration)
            assertEquals("com.example.myhealth.ui.registration.RegisterActivity", opened().component!!.className)
            assertTrue(requests.isEmpty())
        }
    }
    @Test fun securePasswordFollowsModelResetsAndAcceptsNewInput() {
        launch().use { scenario ->
            val model = model(scenario)
            fill(scenario)
            compose.waitForIdle()
            assertEquals("Fixture-password-marker", model.state.value.password)
            scenario.onActivity { model.editPassword("") }
            compose.waitForIdle()
            assertEquals("", AuthComposeActions.text(compose, R.id.registrationPassword))
            AuthComposeActions.input(compose, R.id.registrationPassword, "Replacement-password")
            compose.waitForIdle()
            assertEquals("Replacement-password", model.state.value.password)
            assertTrue(requests.isEmpty())
        }
    }

    @Test fun passwordToggleAndEmailImePreserveUnsubmittedDraft() {
        launch().use { scenario ->
            val model = model(scenario)
            AuthComposeActions.click(compose,R.id.registrationEmail)
            compose.onNodeWithTag(com.example.myhealth.ui.login.AuthTags.LOGIN_EMAIL).performImeAction()
            compose.onNodeWithTag(com.example.myhealth.ui.login.AuthTags.LOGIN_PASSWORD).assertIsFocused()
            fill(scenario)
            compose.onNodeWithTag(com.example.myhealth.ui.login.AuthTags.toggle(com.example.myhealth.ui.login.AuthTags.LOGIN_PASSWORD)).performScrollTo().performClick()
            compose.onNodeWithTag(com.example.myhealth.ui.login.AuthTags.LOGIN_PASSWORD).assertTextContains("Fixture-password-marker")
            assertEquals("fixture@example.com",model.state.value.email)
            assertTrue(requests.isEmpty())
        }
    }
    @Test fun serverRateLimitAndNetworkFailureHaveSeparateStatusesWithoutSessionWrites() {
        launch().use { scenario ->
            val model = model(scenario); fill(scenario)
            for ((status, expected) in listOf(503 to LoginViewModel.Issue.SERVER, 429 to LoginViewModel.Issue.RATE_LIMITED)) {
                code = status; click(scenario, R.id.buttonNewRegistration); issue(model, expected)
            }
            offline = true; click(scenario, R.id.buttonNewRegistration); issue(model, LoginViewModel.Issue.NETWORK)
            assertTrue(destinations.isEmpty()); assertNull(preferences.getString("auth_token", null)); assertEquals(3, requests.size)
        }
    }
}
