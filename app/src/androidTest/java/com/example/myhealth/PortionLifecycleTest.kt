package com.example.myhealth

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import com.example.myhealth.ui.diary.PortionTags
import org.junit.Rule
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myhealth.network.ApiClient
import com.example.myhealth.network.ApiService
import com.example.myhealth.network.SessionScope
import com.example.myhealth.ui.diary.AddDishDiaryActivity
import com.example.myhealth.ui.diary.DiaryDates
import com.example.myhealth.ui.diary.PortionViewModel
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
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

@RunWith(AndroidJUnit4::class)
class PortionLifecycleTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private lateinit var preferences: SharedPreferences
    private var oldToken: String? = null
    private var oldSession: String? = null
    private var oldApi: Any? = null
    private val field = ApiClient::class.java.getDeclaredField("apiService").apply { isAccessible = true }
    private val requests = CopyOnWriteArrayList<okhttp3.Request>()
    private lateinit var client: OkHttpClient
    private val gate = CountDownLatch(1)
    private val sending = CompletableDeferred<Unit>()
    @Volatile private var readFails = false
    @Volatile private var writeFails = false
    @Before fun setup() {
        preferences = instrumentation.targetContext.getSharedPreferences("MyHealthPrefs", Context.MODE_PRIVATE)
        oldToken = preferences.getString("auth_token", null)
        oldSession = preferences.getString("health_session_id", null)
        preferences.edit().putString("auth_token", "fixture").putString("health_session_id", "A").commit()
        oldApi = field.get(null)
        client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request(); requests += request
            val write = request.method == "POST"
            if (write) { sending.complete(Unit); check(gate.await(10, TimeUnit.SECONDS)) }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(if ((write && writeFails) || (!write && readFails)) 503 else if (write) 204 else 200).message("fixture")
                .body((if (write) "" else """{"id":42,"name":"Rice","calories":123,"proteins":2.5,"fats":1,"carbohydrates":10.25}""").toResponseBody()).build()
        }.build()
        field.set(null, Retrofit.Builder().baseUrl("https://fixture.invalid/").client(client)
            .addConverterFactory(GsonConverterFactory.create()).build().create(ApiService::class.java))
    }
    @After fun cleanup() {
        gate.countDown(); field.set(null, oldApi)
        preferences.edit().apply {
            if (oldToken == null) remove("auth_token") else putString("auth_token", oldToken)
            if (oldSession == null) remove("health_session_id") else putString("health_session_id", oldSession)
        }.commit()
        client.dispatcher.executorService.shutdown(); client.connectionPool.evictAll()
    }
    private fun intent(date: String = "2026-12-18") = Intent(instrumentation.targetContext, AddDishDiaryActivity::class.java)
        .putExtra("food_id", 42).putExtra("meal_type", "dinner").putExtra(DiaryDates.EXTRA_DATE, date)
    private fun model(scenario: ActivityScenario<AddDishDiaryActivity>): PortionViewModel {
        lateinit var model: PortionViewModel
        scenario.onActivity { model = ViewModelProvider(it)[PortionViewModel::class.java] }
        return model
    }
    private fun ready(model: PortionViewModel, predicate: (PortionViewModel.UiState) -> Boolean) {
        runBlocking { withTimeout(10000) { model.state.first(predicate) } }
        instrumentation.waitForIdleSync()
    }
    private fun submit() {
        compose.onNodeWithTag(PortionTags.INPUT).scrollIfNeeded().performTextReplacement("150")
        compose.onNodeWithTag(PortionTags.SAVE).scrollIfNeeded().assertIsEnabled().performClick()
        runBlocking { withTimeout(5000) { sending.await() } }
    }

    @Test fun recreationDuringWritePreservesInputContextAndReturnsSuccessOnce() {
        ActivityScenario.launchActivityForResult<AddDishDiaryActivity>(intent()).use { scenario ->
            val model = model(scenario)
            ready(model) { it.food != null }
            submit()
            scenario.recreate()
            assertSame(model, model(scenario))
            compose.onNodeWithTag(PortionTags.INPUT).scrollIfNeeded().assertTextContains("150").assertIsNotEnabled()
            compose.onNodeWithTag(PortionTags.DATE).scrollIfNeeded().assertTextContains("18.12.2026", substring = true)
            compose.onNodeWithTag(PortionTags.SAVE).assertIsNotEnabled()
            val writes = requests.filter { it.method == "POST" }
            assertEquals(1, writes.size)
            assertEquals("A", writes.single().tag(SessionScope::class.java)?.id)
            val buffer = okio.Buffer(); writes.single().body!!.writeTo(buffer)
            val json = com.google.gson.JsonParser.parseString(buffer.readUtf8()).asJsonObject
            assertEquals("2026-12-18", json.get("date").asString)
            assertEquals("dinner", json.get("type").asString)
            FormToastAssertions.shown(R.string.portion_added) { gate.countDown() }
            assertEquals(Activity.RESULT_OK, scenario.result.resultCode)
        }
    }
    @Test fun retriesReadAndWriteThenRejectsAccountChangeDuringWrite() {
        readFails = true; writeFails = true
        ActivityScenario.launch<AddDishDiaryActivity>(intent()).use { scenario ->
            val model = model(scenario)
            ready(model) { it.loadError != null }
            compose.onNodeWithTag(PortionTags.INPUT).scrollIfNeeded().performTextReplacement("150")
            readFails = false
            compose.onNodeWithTag(PortionTags.RETRY).scrollIfNeeded().performClick()
            ready(model) { it.canSave }
            submit()
            preferences.edit().putString("auth_token", "B-token").putString("health_session_id", "B").commit()
            ready(model) { !it.sessionValid }
            assertEquals("", model.state.value.input)
            gate.countDown()
            assertNotEquals(PortionViewModel.Submission.SUCCEEDED, model.state.value.submission)
        }
    }
    @Test fun numericFilterTotalsAndDraftSurviveRecreationWithoutExtraGet() {
        ActivityScenario.launch<AddDishDiaryActivity>(intent()).use { scenario ->
            val model = model(scenario)
            ready(model) { it.food != null }
            val input = compose.onNodeWithTag(PortionTags.INPUT)
            input.scrollIfNeeded().performTextReplacement("2147483647")
            for (invalid in listOf("2147483648", "9999999999", "1.5", "-1", "abc")) {
                input.performTextReplacement(invalid)
                assertEquals("2147483647", model.state.value.input)
                input.assertTextContains("2147483647")
            }
            input.performTextClearance()
            compose.onNodeWithTag(PortionTags.SAVE).assertIsNotEnabled()
            input.performTextReplacement("0")
            compose.onNodeWithTag(PortionTags.SAVE).assertIsNotEnabled()
            input.performTextReplacement("150")
            compose.onNodeWithTag(PortionTags.TOTALS).scrollIfNeeded().assertTextContains("185 ккал", substring = true)
            val reads = requests.count { it.method == "GET" }
            scenario.recreate()
            compose.onNodeWithTag(PortionTags.INPUT).scrollIfNeeded().assertTextContains("150")
            assertEquals(reads, requests.count { it.method == "GET" })
            assertEquals(184.5, model.state.value.nutrition!!.calories, 0.0)
            assertTrue(requests.none { it.method == "POST" })
        }
    }
    @Test fun failedWriteKeepsDraftAndRequiresExplicitRetry() {
        writeFails = true
        ActivityScenario.launchActivityForResult<AddDishDiaryActivity>(intent()).use { scenario ->
            val model = model(scenario)
            ready(model) { it.food != null }
            submit()
            gate.countDown()
            ready(model) { it.submission == PortionViewModel.Submission.FAILED }
            compose.onNodeWithTag(PortionTags.STATUS).scrollIfNeeded().assertIsDisplayed()
            compose.onNodeWithTag(PortionTags.INPUT).scrollIfNeeded().assertTextContains("150")
            scenario.recreate()
            compose.onNodeWithTag(PortionTags.SAVE).assertIsEnabled()
            assertEquals(1, requests.count { it.method == "POST" })
            writeFails = false
            compose.onNodeWithTag(PortionTags.SAVE).scrollIfNeeded().performClick()
            assertEquals(Activity.RESULT_OK, scenario.result.resultCode)
            assertEquals(2, requests.count { it.method == "POST" })
        }
    }
    @Test fun logoutBeforeSaveCannotSendRequest() {
        ActivityScenario.launchActivityForResult<AddDishDiaryActivity>(intent()).use { scenario ->
            val model = model(scenario)
            ready(model) { it.food != null }
            compose.onNodeWithTag(PortionTags.INPUT).scrollIfNeeded().performTextReplacement("150")
            preferences.edit().remove("auth_token").remove("health_session_id").commit()
            assertEquals(Activity.RESULT_CANCELED, scenario.result.resultCode)
            assertTrue(requests.none { it.method == "POST" })
        }
    }
    @Test fun imeDoneHidesActualKeyboardWithoutSubmitting() {
        fun shell(command: String) = instrumentation.uiAutomation.executeShellCommand(command).use {
            android.os.ParcelFileDescriptor.AutoCloseInputStream(it).bufferedReader().readText().trim()
        }
        val original = shell("settings get secure show_ime_with_hard_keyboard")
        shell("settings put secure show_ime_with_hard_keyboard 1")
        try {
            ActivityScenario.launch<AddDishDiaryActivity>(intent()).use { scenario ->
                val model = model(scenario)
                ready(model) { it.food != null }
                compose.onNodeWithTag(PortionTags.INPUT).scrollIfNeeded().performClick()
                fun imeVisible(): Boolean {
                    var visible = false
                    scenario.onActivity { visible = androidx.core.view.ViewCompat.getRootWindowInsets(it.window.decorView)!!.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime()) }
                    return visible
                }
                compose.waitUntil(5000) { imeVisible() }
                compose.onNodeWithTag(PortionTags.SAVE).scrollIfNeeded().assertIsDisplayed()
                compose.onNodeWithTag(PortionTags.INPUT).performTextReplacement("150")
                compose.onNodeWithTag(PortionTags.INPUT).performImeAction()
                compose.waitUntil(5000) { !imeVisible() }
                compose.onNodeWithTag(PortionTags.SAVE).scrollIfNeeded().assertIsDisplayed().assertIsEnabled()
                assertEquals("150", model.state.value.input)
                assertTrue(requests.none { it.method == "POST" })
            }
        } finally {
            shell(if (original == "null") "settings delete secure show_ime_with_hard_keyboard" else "settings put secure show_ime_with_hard_keyboard $original")
        }
    }
    @Test fun invalidDateCancelsWithoutRequests() {
        ActivityScenario.launchActivityForResult<AddDishDiaryActivity>(intent("bad-date")).use { scenario ->
            assertEquals(Activity.RESULT_CANCELED, scenario.result.resultCode)
            assertTrue(requests.isEmpty())
        }
    }
}
