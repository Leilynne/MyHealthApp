package com.example.myhealth

import android.content.Context
import android.content.SharedPreferences
import android.os.Bundle
import android.widget.EditText
import android.widget.NumberPicker
import android.view.View
import android.view.ViewGroup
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
import com.example.myhealth.ui.activity.ExerciseDetailFragment
import com.example.myhealth.ui.activity.ExerciseDetailViewModel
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
class ExerciseDetailLifecycleTest {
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
    @Volatile private var holdGet = false
    @Volatile private var getStatus = 200

    @Before fun setup() {
        preferences = instrumentation.targetContext.getSharedPreferences("MyHealthPrefs", Context.MODE_PRIVATE)
        oldToken = preferences.getString("auth_token", null); oldSession = preferences.getString("health_session_id", null)
        preferences.edit().putString("auth_token", "fixture").putString("health_session_id", "A").commit()
        oldApi = field.get(null)
        client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request(); requests += request
            if (request.method == "POST" && hold || request.method == "GET" && holdGet) { blocked.complete(Unit); check(gate.await(20, TimeUnit.SECONDS)) }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(if (request.method == "POST") status else getStatus)
                .message("fixture").body("""{"id":42,"name":"Run","description":"Details","kcalPerHour":121}""".toResponseBody()).build()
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
        (graph.findNode(R.id.navigation_activity) as NavGraph).setStartDestination(R.id.exerciseDetailFragment)
        graph.setStartDestination(R.id.navigation_activity)
        host.navController.setGraph(graph, Bundle().apply { putInt("exerciseId", 42) })
        host.childFragmentManager.executePendingTransactions()
    }
    private fun host(activity: DiaryTestHostActivity): NavHostFragment =
        (activity.supportFragmentManager.findFragmentByTag("exercise-detail") as NavHostFragment).also(::configure)
    private fun launch() = ActivityScenario.launch(DiaryTestHostActivity::class.java).also { scenario ->
        scenario.onActivity {
            val nav = NavHostFragment()
            it.supportFragmentManager.beginTransaction().replace(R.id.diaryTestContainer, nav, "exercise-detail")
                .setPrimaryNavigationFragment(nav).commitNow()
            configure(nav)
        }
    }
    private fun model(scenario: ActivityScenario<DiaryTestHostActivity>): ExerciseDetailViewModel {
        lateinit var model: ExerciseDetailViewModel
        scenario.onActivity {
            val fragment = host(it).childFragmentManager.fragments.filterIsInstance<ExerciseDetailFragment>().single()
            model = ViewModelProvider(fragment)[ExerciseDetailViewModel::class.java]
        }
        return model
    }
    private fun ready(model: ExerciseDetailViewModel, predicate: (ExerciseDetailViewModel.UiState) -> Boolean = { it.exercise != null }) {
        runBlocking { withTimeout(10000) { model.state.first { !it.loading && predicate(it) } } }
        instrumentation.waitForIdleSync()
    }
    private fun duration(scenario: ActivityScenario<DiaryTestHostActivity>, hours: Int = 1, minutes: Int = 30) = scenario.onActivity {
        val fragment = host(it).childFragmentManager.fragments.filterIsInstance<ExerciseDetailFragment>().single()
        ViewModelProvider(fragment)[ExerciseDetailViewModel::class.java].setDuration(hours, minutes)
    }
    private fun save() {
        click("exerciseSave")
    }
    @Test fun durationCaloriesAndLoadedCardSurviveRotationWithoutAnotherGet() {
        launch().use { scenario ->
            val model = model(scenario)
            ready(model)
            save()
            assertTrue(model.state.value.durationError)
            duration(scenario, 1, 0)
            scenario.onActivity {
                numberInput(it.findViewById<NumberPicker>(R.id.minutesPicker))!!.apply { requestFocus(); setText("30") }
            }
            scenario.recreate()
            assertSame(model, model(scenario))
            ready(model)
            assertEquals("Run", text("exerciseName"))
            assertEquals(instrumentation.targetContext.getString(R.string.exercise_calories_preview, "181"), text("exerciseCalories"))
            scenario.onActivity {
                assertEquals(1, it.findViewById<NumberPicker>(R.id.hoursPicker).value)
                assertEquals(30, it.findViewById<NumberPicker>(R.id.minutesPicker).value)
                assertEquals(181L, model.state.value.calories)
            }
            assertEquals(1, requests.count { it.method == "GET" })
            assertFalse(requests.any { it.method == "POST" })
        }
    }
    @Test fun rotationDuringGetKeepsOneRequestAndRetryPreservesDuration() {
        holdGet = true
        getStatus = 503
        launch().use { scenario ->
            val model = model(scenario)
            runBlocking { withTimeout(5000) { blocked.await() } }
            duration(scenario, 0, 45)
            scenario.recreate()
            assertSame(model, model(scenario))
            assertFalse(enabled("exerciseSave"))
            gate.countDown()
            ready(model) { it.loadError != null }
            assertEquals(1, requests.count { it.method == "GET" })
            getStatus = 200; holdGet = false
            click("exerciseLoadRetry")
            ready(model)
            assertEquals(45, model.state.value.durationMinutes)
            assertEquals(2, requests.count { it.method == "GET" })
        }
    }
    @Test fun rotationDuringPostPreservesRequestAndSuccessStaysOnCardWithoutResubmission() {
        hold = true
        launch().use { scenario ->
            val model = model(scenario)
            ready(model); duration(scenario); save()
            runBlocking { withTimeout(5000) { blocked.await() } }
            scenario.recreate()
            assertSame(model, model(scenario))
            assertFalse(enabled("exerciseSave"))
            scenario.onActivity {
                assertFalse(it.findViewById<NumberPicker>(R.id.hoursPicker).isEnabled)
            }
            save()
            FormToastAssertions.shown(R.string.exercise_session_saved) { gate.countDown() }
            ready(model) { it.submission == ExerciseDetailViewModel.Submission.SUCCEEDED }
            scenario.recreate()
            assertFalse(enabled("exerciseSave"))
            compose.onNodeWithTag("exerciseDetailStatus").assertDoesNotExist()
            scenario.onActivity { assertFalse(model.takeSuccessNotice()) }
            scenario.onActivity {
                assertEquals(R.id.exerciseDetailFragment, host(it).navController.currentDestination!!.id)
            }
            assertEquals(1, requests.count { it.method == "POST" })
            assertEquals(1, requests.count { it.method == "GET" })
            assertEquals("A", requests.last().tag(SessionScope::class.java)?.id)
        }
    }
    private fun numberInput(view: View): EditText? {
        if (view is EditText) return view
        if (view is ViewGroup) for (i in 0 until view.childCount) numberInput(view.getChildAt(i))?.let { return it }
        return null
    }
    @Test fun saveCommitsKeyboardInputAndUncertainResultWaitsForExplicitRetry() {
        status = 503
        launch().use { scenario ->
            val model = model(scenario)
            ready(model)
            scenario.onActivity {
                val picker = it.findViewById<NumberPicker>(R.id.minutesPicker)
                numberInput(picker)!!.apply { requestFocus(); setText("35") }
            }
            save()
            ready(model) { it.submission == ExerciseDetailViewModel.Submission.UNCERTAIN }
            assertEquals(35, model.state.value.durationMinutes)
            scenario.recreate()
            assertEquals(instrumentation.targetContext.getString(R.string.exercise_session_uncertain), text("exerciseDetailStatus"))
            assertTrue(enabled("exerciseSave"))
            assertEquals(1, requests.count { it.method == "POST" })
            status = 422; save()
            ready(model) { it.submission == ExerciseDetailViewModel.Submission.FAILED }
            assertEquals(2, requests.count { it.method == "POST" })
        }
    }
    @Test fun accountChangeDuringGetClearsCardAndIgnoresOldResponse() {
        holdGet = true
        launch().use { scenario ->
            val model = model(scenario)
            runBlocking { withTimeout(5000) { blocked.await() } }
            duration(scenario)
            preferences.edit().putString("auth_token", "fixture-B").putString("health_session_id", "B").commit()
            ready(model) { !it.sessionValid }
            gate.countDown()
            assertEquals("", text("exerciseName"))
            assertFalse(enabled("exerciseSave"))
            scenario.onActivity {
                assertEquals(0, it.findViewById<NumberPicker>(R.id.hoursPicker).value)
            }
            assertNull(model.state.value.exercise)
            assertFalse(requests.any { it.method == "POST" })
        }
    }
    @Test fun logoutDuringPostClearsCardAndDoesNotReportSuccess() {
        hold = true
        launch().use { scenario ->
            val model = model(scenario)
            ready(model); duration(scenario); save()
            runBlocking { withTimeout(5000) { blocked.await() } }
            preferences.edit().remove("auth_token").remove("health_session_id").commit()
            ready(model) { !it.sessionValid }
            gate.countDown()
            assertEquals("", text("exerciseName"))
            assertFalse(enabled("exerciseSave"))
            scenario.onActivity {
                assertEquals(R.id.exerciseDetailFragment, host(it).navController.currentDestination!!.id)
            }
            assertEquals(ExerciseDetailViewModel.Submission.IDLE, model.state.value.submission)
            assertEquals(1, requests.count { it.method == "POST" })
        }
    }
}
