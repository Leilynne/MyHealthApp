package com.example.myhealth

import android.content.Context
import android.content.SharedPreferences
import android.widget.EditText
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.NavGraph
import androidx.navigation.fragment.NavHostFragment
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myhealth.network.ApiClient
import com.example.myhealth.network.ApiService
import com.example.myhealth.network.SessionScope
import com.example.myhealth.testing.DiaryTestHostActivity
import com.example.myhealth.ui.activity.AddExerciseDiaryFragment
import com.example.myhealth.ui.activity.ExerciseCatalogViewModel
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
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import com.example.myhealth.ui.activity.*
import org.junit.Test
import org.junit.runner.RunWith
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

@RunWith(AndroidJUnit4::class)
class ExerciseCatalogLifecycleTest {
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
    private val blocked = CompletableDeferred<Unit>()
    @Volatile private var fail = false
    @Volatile private var hold = false

    @Before fun setup() {
        preferences = instrumentation.targetContext.getSharedPreferences("MyHealthPrefs", Context.MODE_PRIVATE)
        oldToken = preferences.getString("auth_token", null); oldSession = preferences.getString("health_session_id", null)
        preferences.edit().putString("auth_token", "fixture").putString("health_session_id", "A").commit()
        oldApi = field.get(null)
        client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request(); requests += request
            val account = request.tag(SessionScope::class.java)?.id
            val catalog = request.url.encodedPath == "/api/exercise"
            if (catalog && account == "A" && hold) { blocked.complete(Unit); check(gate.await(15, TimeUnit.SECONDS)) }
            val page = request.url.queryParameter("page") ?: "1"
            val json = if (catalog) """{"totalItems":31,"member":[{"id":${if (page == "1") 42 else 43},"name":"$account page$page","description":"Details"}]}"""
                else """{"id":42,"name":"Exercise 42","description":"Details","kcalPerHour":100}"""
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(if (catalog && fail) 503 else 200)
                .message("fixture").body(json.toResponseBody()).build()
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
    private fun click(tag: String) { compose.onNodeWithTag(tag).scrollIfNeeded().performClick() }
    private fun input(tag: String, value: String) { compose.onNodeWithTag(tag).scrollIfNeeded().performTextReplacement(value) }
    private fun text(tag: String) = FoodComposeActions.text(compose, tag)
    private fun enabled(tag: String) = FoodComposeActions.enabled(compose, tag)
    private fun error(tag: String) = FoodComposeActions.hasError(compose, tag)
    private fun configure(host: NavHostFragment) {
        if (host.navController.currentDestination != null) return
        val graph = host.navController.navInflater.inflate(R.navigation.mobile_navigation)
        (graph.findNode(R.id.navigation_activity) as NavGraph).setStartDestination(R.id.addExerciseDiaryFragment)
        graph.setStartDestination(R.id.navigation_activity)
        host.navController.graph = graph
        host.childFragmentManager.executePendingTransactions()
    }
    private fun host(activity: DiaryTestHostActivity): NavHostFragment =
        (activity.supportFragmentManager.findFragmentByTag("exercise-nav") as NavHostFragment).also(::configure)
    private fun launch() = ActivityScenario.launch(DiaryTestHostActivity::class.java).also { scenario ->
        scenario.onActivity {
            val nav = NavHostFragment()
            it.supportFragmentManager.beginTransaction().replace(R.id.diaryTestContainer, nav, "exercise-nav")
                .setPrimaryNavigationFragment(nav).commitNow()
            configure(nav)
        }
    }
    private fun model(scenario: ActivityScenario<DiaryTestHostActivity>): ExerciseCatalogViewModel {
        lateinit var model: ExerciseCatalogViewModel
        scenario.onActivity {
            val fragment = host(it).childFragmentManager.fragments.filterIsInstance<AddExerciseDiaryFragment>().single()
            model = ViewModelProvider(fragment)[ExerciseCatalogViewModel::class.java]
        }
        return model
    }
    private fun ready(model: ExerciseCatalogViewModel, predicate: (ExerciseCatalogViewModel.UiState) -> Boolean) {
        runBlocking { withTimeout(10000) { model.state.first { !it.loading && predicate(it) } } }
        instrumentation.waitForIdleSync()
    }
    @Test fun queryAndPageSurviveRecreationWithoutDuplicateRequest() {
        launch().use { scenario ->
            val model = model(scenario)
            ready(model) { it.items.isNotEmpty() }
            input("exerciseSearch", "run")
            ready(model) { it.query == "run" && it.items.isNotEmpty() }
            click("exerciseNext")
            ready(model) { it.page == 2 }
            val count = requests.size
            scenario.recreate()
            assertSame(model, model(scenario))
            ready(model) { it.page == 2 }
            run {
                assertEquals("run", text("exerciseSearch"))
                compose.onNodeWithTag(ExerciseCatalogTags.item(43)).assertExists()
            }
            assertEquals(count, requests.size)
            assertEquals("A", requests.last().tag(SessionScope::class.java)?.id)
        }
    }
    @Test fun retryAndLogoutClearRowsAndDisableActions() {
        fail = true
        launch().use { scenario ->
            val model = model(scenario)
            ready(model) { it.error != null }
            fail = false
            click("exerciseRetry")
            ready(model) { it.items.isNotEmpty() }
            preferences.edit().remove("auth_token").remove("health_session_id").commit()
            ready(model) { it.sessionId == null }
            run {
                compose.onNodeWithTag(ExerciseCatalogTags.item(42)).assertDoesNotExist()
                assertFalse(enabled("exerciseCreate"))
                assertFalse(enabled("exerciseSearch"))
            }
        }
    }
    @Test fun accountChangeDuringLoadDiscardsOldSearchAndResults() {
        hold = true
        launch().use { scenario ->
            val model = model(scenario)
            runBlocking { withTimeout(5000) { blocked.await() } }
            preferences.edit().putString("auth_token", "fixture-B").putString("health_session_id", "B").commit()
            ready(model) { it.sessionId == "B" && it.items.isNotEmpty() }
            gate.countDown()
            assertEquals("B page1", model.state.value.items.single().name)
            assertEquals("", model.state.value.query)
            assertFalse(model.canOpenItem(42, "A"))
        }
    }
    @Test fun navigationKeepsExerciseIdAndRefreshesSearchOnBack() {
        launch().use { scenario ->
            val model = model(scenario)
            ready(model) { it.items.isNotEmpty() }
            input("exerciseSearch", "run")
            ready(model) { it.query == "run" && it.items.isNotEmpty() }
            click(ExerciseCatalogTags.item(42))
            scenario.onActivity {
                assertEquals(R.id.exerciseDetailFragment, host(it).navController.currentDestination!!.id)
                assertEquals(42, host(it).navController.currentBackStackEntry!!.arguments!!.getInt("exerciseId"))
            }
            val count = requests.count { it.url.encodedPath == "/api/exercise" }
            scenario.onActivity { host(it).navController.popBackStack() }
            ready(model) { it.query == "run" && it.items.isNotEmpty() && requests.count { r -> r.url.encodedPath == "/api/exercise" } > count }
            click(ExerciseCatalogTags.CREATE)
            scenario.onActivity { assertEquals(R.id.newCustomExerciseFragment, host(it).navController.currentDestination!!.id) }
            assertFalse(requests.any { it.method == "POST" })
        }
    }
}
