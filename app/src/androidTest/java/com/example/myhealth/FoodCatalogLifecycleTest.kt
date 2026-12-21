package com.example.myhealth

import android.app.Activity
import android.app.Instrumentation
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.view.View
import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myhealth.network.ApiClient
import com.example.myhealth.network.ApiService
import com.example.myhealth.network.SessionScope
import com.example.myhealth.ui.diary.*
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
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FoodCatalogLifecycleTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private lateinit var preferences: SharedPreferences
    private var oldToken: String? = null
    private var oldSession: String? = null
    private var oldApi: Any? = null
    private val field = ApiClient::class.java.getDeclaredField("apiService").apply { isAccessible = true }
    private val requests = CopyOnWriteArrayList<okhttp3.Request>()
    private val opened = CopyOnWriteArrayList<Intent>()
    private lateinit var client: OkHttpClient
    private lateinit var monitor: Instrumentation.ActivityMonitor
    @Volatile private var fail = false
    @Volatile private var emptyLast = false
    @Volatile private var emptyAll = false
    @Volatile private var hold = false
    @Volatile private var many = false
    private val blocked = CompletableDeferred<Unit>()
    private val gate = CountDownLatch(1)
    @Before fun setup() {
        preferences = instrumentation.targetContext.getSharedPreferences("MyHealthPrefs", Context.MODE_PRIVATE)
        oldToken = preferences.getString("auth_token", null); oldSession = preferences.getString("health_session_id", null)
        preferences.edit().putString("auth_token", "fixture").putString("health_session_id", "A").commit()
        oldApi = field.get(null)
        client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request(); requests += request
            assertEquals("/api/food", request.url.encodedPath); assertEquals("GET", request.method)
            val owner = request.tag(SessionScope::class.java)?.id
            if (hold && owner == "A") { blocked.complete(Unit); check(gate.await(20, TimeUnit.SECONDS)) }
            val page = request.url.queryParameter("page")!!.toInt()
            val ids = if (many && page == 1) (1..30).toList() else listOf(42)
            val rows = if (emptyAll || emptyLast && page == 2) "" else ids.joinToString(",") {
                """{"id":$it,"name":"$owner product $it page $page"}"""
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(if (fail) 503 else 200).message("fixture")
                .body("""{"totalItems":${if (emptyAll) 0 else if (emptyLast) 30 else 61},"member":[$rows]}""".toResponseBody()).build()
        }.build()
        field.set(null, retrofit2.Retrofit.Builder().baseUrl("https://fixture.invalid/").client(client)
            .addConverterFactory(retrofit2.converter.gson.GsonConverterFactory.create()).build().create(ApiService::class.java))
        monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                val target = intent.component?.className ?: return null
                if (target in listOf(AddDishDiaryActivity::class.java.name, NewCustomDishActivity::class.java.name)) {
                    opened += Intent(intent); return Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
                }
                return null
            }
        }
        instrumentation.addMonitor(monitor)
    }
    @After fun cleanup() {
        gate.countDown(); instrumentation.removeMonitor(monitor); field.set(null, oldApi)
        preferences.edit().apply {
            if (oldToken == null) remove("auth_token") else putString("auth_token", oldToken)
            if (oldSession == null) remove("health_session_id") else putString("health_session_id", oldSession)
        }.commit()
        client.dispatcher.executorService.shutdown(); client.connectionPool.evictAll()
    }
    private fun launch() = ActivityScenario.launch<AddMealActivity>(Intent(instrumentation.targetContext, AddMealActivity::class.java)
        .putExtra("meal_type", "breakfast").putExtra(DiaryDates.EXTRA_DATE, "2026-12-18"))
    private fun model(scenario: ActivityScenario<AddMealActivity>): FoodCatalogViewModel {
        lateinit var model: FoodCatalogViewModel
        scenario.onActivity { model = ViewModelProvider(it)[FoodCatalogViewModel::class.java] }; return model
    }
    private fun ready(model: FoodCatalogViewModel, predicate: (FoodCatalogViewModel.UiState) -> Boolean = { true }) {
        runBlocking { withTimeout(10000) { model.state.first { !it.loading && predicate(it) } } }; compose.waitForIdle()
    }
    private fun node(tag: String) = compose.onNodeWithTag(tag)
    @Test fun queryPageAndViewModelSurviveRecreation() {
        launch().use { scenario ->
            val vm = model(scenario); ready(vm) { it.items.isNotEmpty() }
            node(FoodCatalogTags.SEARCH).performTextReplacement("rice"); ready(vm) { it.query == "rice" && it.items.isNotEmpty() }
            node(FoodCatalogTags.NEXT).scrollIfNeeded().performClick(); ready(vm) { it.page == 2 }
            val count = requests.size; scenario.recreate(); assertSame(vm, model(scenario)); ready(vm) { it.page == 2 }
            node(FoodCatalogTags.SEARCH).scrollIfNeeded().assertTextContains("rice")
            node(FoodCatalogTags.food(42)).scrollIfNeeded().assertIsDisplayed()
            assertEquals(count, requests.size); assertEquals("A", requests.last().tag(SessionScope::class.java)?.id)
        }
    }
    @Test fun retryAccountChangeAndLogoutRenderThroughCompose() {
        fail = true
        launch().use { scenario ->
            val vm = model(scenario); ready(vm) { it.error != null }; fail = false
            node(FoodCatalogTags.RETRY).scrollIfNeeded().performClick(); ready(vm) { it.items.isNotEmpty() }
            node(FoodCatalogTags.SEARCH).performTextReplacement("private"); ready(vm) { it.query == "private" && it.items.isNotEmpty() }
            preferences.edit().putString("auth_token", "fixture-B").putString("health_session_id", "B").commit()
            ready(vm) { it.sessionId == "B" && it.items.isNotEmpty() }; assertEquals("", vm.state.value.query)
            assertEquals("B", requests.last().tag(SessionScope::class.java)?.id)
            preferences.edit().remove("auth_token").remove("health_session_id").commit(); ready(vm) { it.sessionId == null }
            node(FoodCatalogTags.food(42)).assertDoesNotExist(); node(FoodCatalogTags.CREATE).assertIsNotEnabled()
            node(FoodCatalogTags.SEARCH).assertIsNotEnabled()
        }
    }
    @Test fun selectionPreservesMealAndDateAndCreateUsesExistingActivity() {
        launch().use { scenario ->
            ready(model(scenario)) { it.items.isNotEmpty() }
            node(FoodCatalogTags.food(42)).scrollIfNeeded().performClick()
            assertEquals(42, opened.single().getIntExtra("food_id", -1))
            assertEquals("breakfast", opened.single().getStringExtra("meal_type")); assertEquals("2026-12-18", opened.single().getStringExtra(DiaryDates.EXTRA_DATE))
            node(FoodCatalogTags.CREATE).performClick(); assertEquals(NewCustomDishActivity::class.java.name, opened.last().component!!.className)
        }
    }
    @Test fun rapidSearchAndClearOnlySendFinalQueries() {
        launch().use { scenario ->
            val vm = model(scenario); ready(vm) { it.items.isNotEmpty() }
            compose.runOnIdle { vm.setQuery("r"); vm.setQuery("ri"); vm.setQuery("rice") }
            ready(vm) { it.query == "rice" && it.items.isNotEmpty() }
            assertEquals(listOf(null, "rice"), requests.map { it.url.queryParameter("name") })
            node(FoodCatalogTags.CLEAR).performClick(); ready(vm) { it.query.isEmpty() && it.items.isNotEmpty() }
            assertNull(requests.last().url.queryParameter("name"))
        }
    }
    @Test fun emptyLastPageFallsBackAndEmptyCatalogHasVisibleStatus() {
        launch().use { scenario ->
            val vm = model(scenario); ready(vm) { it.items.isNotEmpty() }; emptyLast = true
            node(FoodCatalogTags.NEXT).scrollIfNeeded().performClick(); ready(vm) { it.page == 1 && requests.size >= 3 }
            assertEquals(listOf("1", "2", "1"), requests.map { it.url.queryParameter("page") })
            emptyAll = true; compose.runOnIdle { vm.retry() }; ready(vm) { it.total == 0 }
            node(FoodCatalogTags.STATUS).assertTextEquals(instrumentation.targetContext.getString(R.string.page_empty))
            node(FoodCatalogTags.NEXT).assertDoesNotExist(); node(FoodCatalogTags.CREATE).assertIsEnabled()
        }
    }
    @Test fun latePreviousAccountReadCannotReplaceComposeRows() {
        hold = true
        launch().use { scenario ->
            val vm = model(scenario); runBlocking { withTimeout(5000) { blocked.await() } }
            preferences.edit().putString("health_session_id", "B").commit(); ready(vm) { it.sessionId == "B" && it.items.isNotEmpty() }
            gate.countDown(); compose.waitForIdle(); node(FoodCatalogTags.food(42)).assertTextContains("B product", substring = true)
        }
    }
    @Test fun scrollPositionSurvivesRecreationWithoutAnotherRequest() {
        many = true
        launch().use { scenario ->
            val vm = model(scenario); ready(vm) { it.items.size == 30 }
            node(FoodCatalogTags.LIST).performScrollToNode(hasTestTag(FoodCatalogTags.food(25))); node(FoodCatalogTags.food(25)).assertIsDisplayed()
            val count = requests.size; scenario.recreate(); ready(vm)
            node(FoodCatalogTags.food(25)).assertIsDisplayed(); assertEquals(count, requests.size)
        }
    }
    @Test fun imeSearchHidesKeyboardAndKeepsQuery() {
        fun shell(command: String) = instrumentation.uiAutomation.executeShellCommand(command).use {
            android.os.ParcelFileDescriptor.AutoCloseInputStream(it).bufferedReader().readText().trim()
        }
        val original = shell("settings get secure show_ime_with_hard_keyboard")
        shell("settings put secure show_ime_with_hard_keyboard 1")
        try {
            launch().use { scenario ->
                val vm = model(scenario); ready(vm) { it.items.isNotEmpty() }
                node(FoodCatalogTags.SEARCH).performClick()
                compose.waitUntil(5000) {
                    var visible = false
                    scenario.onActivity { visible = androidx.core.view.ViewCompat.getRootWindowInsets(it.window.decorView)!!.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime()) }
                    visible
                }
                node(FoodCatalogTags.CREATE).assertIsDisplayed()
                node(FoodCatalogTags.SEARCH).performTextReplacement("rice"); node(FoodCatalogTags.SEARCH).performImeAction()
                ready(vm) { it.query == "rice" && it.items.isNotEmpty() }
                compose.waitUntil(5000) {
                    var hidden = false
                    scenario.onActivity { hidden = !androidx.core.view.ViewCompat.getRootWindowInsets(it.window.decorView)!!.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime()) }
                    hidden
                }
                node(FoodCatalogTags.CREATE).assertIsDisplayed()
            }
        } finally {
            shell(if (original == "null") "settings delete secure show_ime_with_hard_keyboard" else "settings put secure show_ime_with_hard_keyboard $original")
        }
    }

    @Test fun staleComposeClickBeforeAccountObserverDoesNotOpenPortion() {
        launch().use { scenario ->
            val vm = model(scenario); ready(vm) { it.items.isNotEmpty() }
            val click = node(FoodCatalogTags.food(42)).fetchSemanticsNode().config[SemanticsActions.OnClick].action!!
            scenario.onActivity {
                preferences.edit().putString("health_session_id", "B").commit()
                click.invoke()
            }
            ready(vm) { it.sessionId == "B" && it.items.isNotEmpty() }
            assertTrue(opened.isEmpty())
        }
    }
}
