package com.example.myhealth

import android.content.Context
import android.content.SharedPreferences
import android.os.Bundle
import android.view.View
import android.widget.EditText
import android.widget.Spinner
import android.widget.TextView
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.fragment.NavHostFragment
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myhealth.network.ApiClient
import com.example.myhealth.network.ApiService
import com.example.myhealth.network.SessionScope
import com.example.myhealth.testing.DiaryTestHostActivity
import com.example.myhealth.ui.activity.ActivityFragment
import com.example.myhealth.ui.activity.ActivityOverviewViewModel
import com.example.myhealth.ui.export.DiaryNavigation
import com.google.android.material.datepicker.MaterialDatePicker
import java.time.LocalDate
import java.time.ZoneId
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
class ActivityOverviewLifecycleTest {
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
    @Volatile private var holdReads = false
    @Volatile private var holdSave = false
    @Volatile private var status = 200
    @Volatile private var unknown = false
    @Before fun setup() {
        preferences = instrumentation.targetContext.getSharedPreferences("MyHealthPrefs", Context.MODE_PRIVATE)
        oldToken = preferences.getString("auth_token", null); oldSession = preferences.getString("health_session_id", null)
        preferences.edit().putString("auth_token", "fixture").putString("health_session_id", "A").commit()
        oldApi = field.get(null)
        client = OkHttpClient.Builder().addInterceptor { chain ->
            val req = chain.request(); requests += req
            val owner = req.tag(SessionScope::class.java)?.id
            if (owner == "A" && (holdReads && req.method == "GET" || holdSave && req.method == "POST")) {
                blocked.complete(Unit); check(gate.await(20, TimeUnit.SECONDS))
            }
            val day = req.url.queryParameter("dateFrom") ?: LocalDate.now().toString()
            var code = 200
            val body = when (req.url.encodedPath) {
                "/api/user/current" -> """{"height":200,"targetWeight":${if (owner == "B") 55.5 else 75.5}}"""
                "/api/activity-summary" -> {
                    code = status
                    val from = LocalDate.parse(day); val to = LocalDate.parse(req.url.queryParameter("dateTo"))
                    val days = generateSequence(from) { it.plusDays(1) }.takeWhile { !it.isAfter(to) }.joinToString(",") {
                        """{"date":"$it","manualKcal":0,"watchTotalKcal":${if (unknown) "null" else if (owner == "B") 500 else 300},"totalKcal":${if (unknown) "null" else if (owner == "B") 500 else 300},"hasWatchData":${!unknown},"watchCoveredMs":1000,"dayMs":86400000}"""
                    }
                    """{"timeZone":"${req.url.queryParameter("timeZone")}","days":[$days]}"""
                }
                "/api/food-intake", "/api/exercise-session", "/api/exercise" -> """{"totalItems":0,"member":[]}"""
                "/api/exercise-session/today-total" -> """{"totalTodayKcal":100}"""
                "/api/weight-parameters" -> {
                    val datetime = req.url.queryParameter("datetimeFrom") ?: "${LocalDate.now()}T00:00:00Z"
                    val row = """{"id":1,"weight":72.5,"datetime":"$datetime"}"""
                    if (req.method == "POST") { code = 201; row } else """{"totalItems":1,"member":[$row]}"""
                }
                "/api/activity-diary" -> """{"totalItems":0,"member":[],"page":1,"itemsPerPage":30}"""
                else -> throw java.io.IOException("Unexpected fixture ${req.url}")
            }
            Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(code).message("fixture").body(body.toResponseBody()).build()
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
    private fun launch() = ActivityScenario.launch(DiaryTestHostActivity::class.java).also { scenario ->
        scenario.onActivity {
            val nav = NavHostFragment()
            it.supportFragmentManager.beginTransaction().replace(R.id.diaryTestContainer, nav, "overview-nav").setPrimaryNavigationFragment(nav).commitNow()
            val graph = nav.navController.navInflater.inflate(R.navigation.mobile_navigation)
            graph.setStartDestination(R.id.navigation_activity)
            nav.navController.graph = graph
            nav.childFragmentManager.executePendingTransactions()
        }
    }
    private fun host(activity: DiaryTestHostActivity) = activity.supportFragmentManager.findFragmentByTag("overview-nav") as NavHostFragment
    private fun model(scenario: ActivityScenario<DiaryTestHostActivity>): ActivityOverviewViewModel {
        lateinit var model: ActivityOverviewViewModel
        scenario.onActivity { model = ViewModelProvider(host(it).childFragmentManager.fragments.filterIsInstance<ActivityFragment>().single())[ActivityOverviewViewModel::class.java] }
        return model
    }
    private fun ready(model: ActivityOverviewViewModel, predicate: (ActivityOverviewViewModel.UiState) -> Boolean = { true }) {
        runBlocking { withTimeout(10000) { model.state.first {
            !it.chartLoading && !it.energyLoading && !it.profileLoading &&
                (it.sessionId == null || ((it.profile != null || it.profileError) && (it.energy != null || it.energyError) && (it.chart != null || it.chartError))) && predicate(it)
        } } }
        instrumentation.waitForIdleSync()
    }
    @Test fun decimalPasteAndDeletionKeepTheExistingNumericBounds() {
        launch().use { scenario ->
            val model = model(scenario); ready(model)
            ActivityComposeActions.input(compose, "72,123456")
            for (invalid in listOf("72,1234567", "2147483648", "-1", "1e3", "abc")) {
                ActivityComposeActions.input(compose, invalid)
                assertEquals("72,123456", model.state.value.input)
                compose.onNodeWithTag(ActivityOverviewTags.INPUT).assertTextContains("72,123456")
            }
            ActivityComposeActions.input(compose, "")
            assertEquals("", model.state.value.input)
            assertFalse(requests.any { it.method == "POST" })
        }
    }
    @Test fun inputModePeriodAndOpenPickerSurviveRotationWithoutRepeatingReads() {
        launch().use { scenario ->
            val model = model(scenario); ready(model)
            ActivityComposeActions.input(compose, "100")
            ActivityComposeActions.selectSpinner(compose, scenario, R.id.timeForGraphic, 1)
            ActivityComposeActions.selectSpinner(compose, scenario, R.id.activityParameterEnum, 1)
            ready(model) { it.mode == 1 && it.period.preset == 1 }
            val count = requests.size
            ActivityComposeActions.click(compose, R.id.activityDateRange)
            scenario.recreate(); assertSame(model, model(scenario)); ready(model)
            assertEquals("100", ActivityComposeActions.text(compose, R.id.myWeightEdit))
            scenario.onActivity {
                assertEquals(25.0, model.state.value.bmi!!, 0.0)
                assertEquals(1, it.findViewById<Spinner>(R.id.activityParameterEnum).selectedItemPosition)
                val fragment = host(it).childFragmentManager.fragments.filterIsInstance<ActivityFragment>().single()
                val picker = fragment.childFragmentManager.findFragmentByTag("chart-date-range") as MaterialDatePicker<*>
                picker.dismissNow()
            }
            assertEquals(count, requests.size)
        }
    }
    @Test fun weightPostSurvivesRotationAndRefreshesWeightChartOnce() {
        holdSave = true
        launch().use { scenario ->
            val model = model(scenario); ready(model)
            scenario.onActivity { model.setMode(1) }; ready(model)
            val count = requests.count { it.method == "GET" && it.url.encodedPath == "/api/weight-parameters" }
            ActivityComposeActions.input(compose, "72,5")
            ActivityComposeActions.click(compose, R.id.buttonAddWeight)
            runBlocking { withTimeout(5000) { blocked.await() } }
            scenario.recreate(); assertSame(model, model(scenario))
            assertEquals("Mode must survive recreation during POST", 1, model.state.value.mode)
            assertFalse(ActivityComposeActions.enabled(compose, R.id.myWeightEdit))
            ActivityComposeActions.click(compose, R.id.buttonAddWeight)
            FormToastAssertions.shown(R.string.weight_saved) { gate.countDown() }
            ready(model) { it.submission == ActivityOverviewViewModel.Submission.SUCCEEDED && requests.count { r -> r.method == "GET" && r.url.encodedPath == "/api/weight-parameters" } == count + 1 }
            assertEquals(1, requests.count { it.method == "POST" })
            assertEquals(count + 1, requests.count { it.method == "GET" && it.url.encodedPath == "/api/weight-parameters" })
        }
    }
    @Test fun accountChangeDuringReadsClearsAllPanelsAndLogoutDisablesActions() {
        holdReads = true
        launch().use { scenario ->
            val model = model(scenario)
            runBlocking { withTimeout(5000) { blocked.await() } }
            scenario.onActivity { model.edit("100") }
            preferences.edit().putString("auth_token", "B-token").putString("health_session_id", "B").commit()
            ready(model) { it.sessionId == "B" }
            gate.countDown()
            assertEquals("", model.state.value.input)
            assertEquals(55.5, model.state.value.profile!!.targetWeight!!, 0.0)
            assertEquals(500.0, model.state.value.energy!!.calories!!, 0.0)
            preferences.edit().remove("auth_token").remove("health_session_id").commit()
            ready(model) { it.sessionId == null }
            assertEquals("—", ActivityComposeActions.text(compose, R.id.ViewTotalCalory))
            assertEquals("—", ActivityComposeActions.text(compose, R.id.viewTargetWeight))
            assertFalse(ActivityComposeActions.enabled(compose, R.id.buttonAddWeight))
            assertFalse(ActivityComposeActions.enabled(compose, R.id.buttonAddCalory))
        }
    }
    @Test fun oldWeightResponseCannotShowSuccessForNewAccount() {
        holdSave = true
        launch().use { scenario ->
            val model = model(scenario); ready(model)
            scenario.onActivity { model.edit("72"); model.saveWeight() }
            runBlocking { withTimeout(5000) { blocked.await() } }
            preferences.edit().putString("auth_token", "B-token").putString("health_session_id", "B").commit()
            ready(model) { it.sessionId == "B" }
            gate.countDown()
            assertEquals(ActivityOverviewViewModel.Submission.IDLE, model.state.value.submission)
            assertEquals("", model.state.value.input)
            assertEquals("A", requests.single { it.method == "POST" }.tag(SessionScope::class.java)?.id)
        }
    }
    @Test fun energyRetryFallbackAndUnknownValueKeepCorrectLabels() {
        status = 503
        launch().use { scenario ->
            val model = model(scenario); ready(model) { it.energyError }
            status = 404
            ActivityComposeActions.click(compose, R.id.overviewEnergyRetry)
            ready(model) { it.energy != null }
            assertTrue(model.state.value.energy!!.manualOnly)
            assertEquals(instrumentation.targetContext.getString(R.string.activity_energy_manual), ActivityComposeActions.text(compose, R.id.activityEnergyTitle))
            status = 200; unknown = true
            scenario.onActivity { model.retryEnergy() }; ready(model) { !it.energyError }
            assertEquals("—", ActivityComposeActions.text(compose, R.id.ViewTotalCalory))
        }
    }
    @Test fun diaryNavigationPreservesSelectedRangeAndAddExerciseDestination() {
        launch().use { scenario ->
            val model = model(scenario); ready(model)
            val from = LocalDate.now().minusDays(4); val to = LocalDate.now().minusDays(2)
            scenario.onActivity { model.selectRange(from, to, "A") }; ready(model)
            for ((button, destination) in listOf(R.id.toActivityDiary to R.id.fragment_activity_diary, R.id.toWeightDiary to R.id.fragment_weight_diary)) {
                ActivityComposeActions.click(compose, button)
                scenario.onActivity {
                    assertEquals(destination, host(it).navController.currentDestination!!.id)
                    val dates = host(it).navController.currentBackStackEntry!!.arguments!!.getBundle(DiaryNavigation.RANGE)!!
                    assertEquals(from.toString(), dates.getString("from")); assertEquals(to.toString(), dates.getString("to"))
                }
                instrumentation.waitForIdleSync()
                scenario.onActivity { host(it).navController.popBackStack(); host(it).childFragmentManager.executePendingTransactions() }
                ready(model)
            }
            ActivityComposeActions.click(compose, R.id.buttonAddCalory)
            scenario.onActivity { assertEquals(R.id.addExerciseDiaryFragment, host(it).navController.currentDestination!!.id) }
        }
    }
}
