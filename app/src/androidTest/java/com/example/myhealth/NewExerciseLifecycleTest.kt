package com.example.myhealth

import android.content.Context
import android.content.SharedPreferences
import android.widget.EditText
import android.widget.TextView
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.NavGraph
import androidx.navigation.fragment.NavHostFragment
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myhealth.network.ApiClient
import com.example.myhealth.network.ApiService
import com.example.myhealth.network.SessionScope
import com.example.myhealth.testing.DiaryTestHostActivity
import com.example.myhealth.ui.activity.NewCustomExerciseFragment
import com.example.myhealth.ui.activity.NewExerciseViewModel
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
class NewExerciseLifecycleTest {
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
    @Volatile private var status = 201
    @Volatile private var hold = false

    @Before fun setup() {
        preferences = instrumentation.targetContext.getSharedPreferences("MyHealthPrefs", Context.MODE_PRIVATE)
        oldToken = preferences.getString("auth_token", null); oldSession = preferences.getString("health_session_id", null)
        preferences.edit().putString("auth_token", "fixture").putString("health_session_id", "A").commit()
        oldApi = field.get(null)
        client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request(); requests += request
            if (request.method == "POST" && hold) { blocked.complete(Unit); check(gate.await(20, TimeUnit.SECONDS)) }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(if (request.method == "POST") status else 200)
                .message("fixture").body("""{"id":42,"name":"Run","description":"Details","kcalPerHour":120}""".toResponseBody()).build()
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
        (graph.findNode(R.id.navigation_activity) as NavGraph).setStartDestination(R.id.newCustomExerciseFragment)
        graph.setStartDestination(R.id.navigation_activity)
        host.navController.graph = graph
        host.childFragmentManager.executePendingTransactions()
    }
    private fun host(activity: DiaryTestHostActivity): NavHostFragment =
        (activity.supportFragmentManager.findFragmentByTag("exercise-form") as NavHostFragment).also(::configure)
    private fun launch() = ActivityScenario.launch(DiaryTestHostActivity::class.java).also { scenario ->
        scenario.onActivity {
            val nav = NavHostFragment()
            it.supportFragmentManager.beginTransaction().replace(R.id.diaryTestContainer, nav, "exercise-form")
                .setPrimaryNavigationFragment(nav).commitNow()
            configure(nav)
        }
    }
    private fun model(scenario: ActivityScenario<DiaryTestHostActivity>): NewExerciseViewModel {
        lateinit var model: NewExerciseViewModel
        scenario.onActivity {
            val fragment = host(it).childFragmentManager.fragments.filterIsInstance<NewCustomExerciseFragment>().single()
            model = ViewModelProvider(fragment)[NewExerciseViewModel::class.java]
        }
        return model
    }
    private fun fill() {
        input("newExercise_NAME", "Run")
        input("newExercise_DESCRIPTION", "Details")
        input("newExercise_KCAL", "120")
    }
    private fun save() {
        click("newExerciseSave")
    }
    private fun ready(model: NewExerciseViewModel, predicate: (NewExerciseViewModel.UiState) -> Boolean) {
        runBlocking { withTimeout(10000) { model.state.first(predicate) } }
        instrumentation.waitForIdleSync()
    }
    @Test fun numericPasteRejectsOverflowFractionsAndPreservesValidValue() {
        launch().use { scenario ->
            val model = model(scenario)
            input(NewExerciseTags.field(NewExerciseViewModel.Field.KCAL), "2147483647")
            for (invalid in listOf("2147483648", "9999999999", "1.5", "-1", "1e3", "abc")) {
                input(NewExerciseTags.field(NewExerciseViewModel.Field.KCAL), invalid)
                compose.onNodeWithTag(NewExerciseTags.field(NewExerciseViewModel.Field.KCAL)).assertTextContains("2147483647")
                assertEquals("2147483647", model.state.value.fields[NewExerciseViewModel.Field.KCAL])
            }
            input(NewExerciseTags.field(NewExerciseViewModel.Field.KCAL), "")
            assertEquals("", model.state.value.fields[NewExerciseViewModel.Field.KCAL])
            input(NewExerciseTags.field(NewExerciseViewModel.Field.NAME), "x".repeat(255))
            input(NewExerciseTags.field(NewExerciseViewModel.Field.NAME), "x".repeat(256))
            assertEquals(255, model.state.value.fields[NewExerciseViewModel.Field.NAME]!!.length)
            compose.onNodeWithTag(NewExerciseTags.field(NewExerciseViewModel.Field.NAME)).performImeAction()
            compose.onNodeWithTag(NewExerciseTags.field(NewExerciseViewModel.Field.DESCRIPTION)).assertIsFocused()
            assertTrue(requests.isEmpty())
        }
    }
    @Test fun draftSurvivesRecreationAndValidationDoesNotPost() {
        launch().use { scenario ->
            val model = model(scenario)
            save()
            assertTrue(error("newExercise_NAME"))
            fill()
            input("newExercise_KCAL", "0")
            save()
            assertTrue(error("newExercise_KCAL"))
            scenario.recreate()
            assertSame(model, model(scenario))
            run {
                assertEquals("Run", text("newExercise_NAME"))
                assertEquals("Details", text("newExercise_DESCRIPTION"))
                assertEquals("0", text("newExercise_KCAL"))
            }
            assertTrue(requests.isEmpty())
        }
    }
    @Test fun savingSurvivesRotationAndNavigatesOnceWithCreatedId() {
        hold = true
        launch().use { scenario ->
            val model = model(scenario)
            fill(); save()
            runBlocking { withTimeout(5000) { blocked.await() } }
            scenario.recreate()
            assertSame(model, model(scenario))
            run {
                assertFalse(enabled("newExerciseSave"))
                assertFalse(enabled("newExercise_NAME"))
            }
            save()
            FormToastAssertions.shown(R.string.exercise_saved) { gate.countDown() }
            ready(model) { it.submission == NewExerciseViewModel.Submission.SUCCEEDED && it.resultId == null }
            scenario.onActivity {
                assertEquals(R.id.exerciseDetailFragment, host(it).navController.currentDestination!!.id)
                assertEquals(42, host(it).navController.currentBackStackEntry!!.arguments!!.getInt("exerciseId"))
                host(it).navController.popBackStack()
            }
            instrumentation.waitForIdleSync()
            scenario.onActivity { assertEquals(R.id.newCustomExerciseFragment, host(it).navController.currentDestination!!.id) }
            assertEquals(1, requests.count { it.method == "POST" })
            assertEquals("A", requests.first().tag(SessionScope::class.java)?.id)
        }
    }
    @Test fun uncertainResponseKeepsDraftAndRetriesOnlyOnClick() {
        status = 503
        launch().use { scenario ->
            val model = model(scenario)
            fill(); save()
            ready(model) { it.submission == NewExerciseViewModel.Submission.UNCERTAIN }
            scenario.recreate()
            run {
                assertEquals("Run", text("newExercise_NAME"))
                assertEquals(instrumentation.targetContext.getString(R.string.product_save_uncertain), text("newExerciseStatus"))
            }
            assertEquals(1, requests.count { it.method == "POST" })
            status = 422
            save()
            ready(model) { it.submission == NewExerciseViewModel.Submission.FAILED }
            assertEquals(2, requests.count { it.method == "POST" })
        }
    }
    @Test fun accountChangeDuringPostClearsFormAndPreventsNavigation() {
        hold = true
        launch().use { scenario ->
            val model = model(scenario)
            fill(); save()
            runBlocking { withTimeout(5000) { blocked.await() } }
            preferences.edit().putString("auth_token", "fixture-B").putString("health_session_id", "B").commit()
            ready(model) { !it.sessionValid }
            gate.countDown()
            assertEquals("", text("newExercise_NAME"))
            assertFalse(enabled("newExerciseSave"))
            scenario.onActivity {
                assertEquals(R.id.newCustomExerciseFragment, host(it).navController.currentDestination!!.id)
            }
            assertNull(model.pendingResult())
            assertEquals(1, requests.count { it.method == "POST" })
        }
    }
}
