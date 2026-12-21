package com.example.myhealth

import android.content.Context
import android.content.SharedPreferences
import android.os.Bundle
import android.view.View
import android.widget.Spinner
import android.widget.TextView
import androidx.core.util.Pair
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myhealth.network.ApiClient
import com.example.myhealth.network.ApiService
import com.example.myhealth.network.SessionScope
import com.example.myhealth.testing.DiaryTestHostActivity
import com.example.myhealth.ui.heart.HeartFragment
import com.example.myhealth.ui.heart.HeartOverviewSource
import com.example.myhealth.ui.heart.HeartViewModel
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
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import com.example.myhealth.ui.heart.HeartTags
import org.junit.Test
import org.junit.runner.RunWith
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

@RunWith(AndroidJUnit4::class)
class HeartOverviewLifecycleTest {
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
    @Volatile private var holdRead = false
    @Volatile private var holdPost = false
    @Volatile private var postStatus = 201
    @Volatile private var outsideRow = false
    @Volatile private var watchStatus = 200
    @Volatile private var watchEmpty = true

    @Before fun setup() {
        preferences = instrumentation.targetContext.getSharedPreferences("MyHealthPrefs", Context.MODE_PRIVATE)
        oldToken = preferences.getString("auth_token", null); oldSession = preferences.getString("health_session_id", null)
        preferences.edit().putString("auth_token", "fixture").putString("health_session_id", "A").commit()
        oldApi = field.get(null)
        client = OkHttpClient.Builder().addInterceptor { chain ->
            val r = chain.request(); requests += r
            val owner = r.tag(SessionScope::class.java)?.id
            if (owner == "A" && (holdRead && r.method == "GET" || holdPost && r.method == "POST")) {
                blocked.complete(Unit); check(gate.await(20, TimeUnit.SECONDS))
            }
            val json: String
            val code: Int
            if (r.method == "POST") {
                code = postStatus
                val buffer = okio.Buffer(); r.body!!.writeTo(buffer); json = buffer.readUtf8()
            } else if (r.url.encodedPath == "/api/watch-heart/summary") {
                code = watchStatus
                val from = r.url.queryParameter("fromMs")!!.toLong(); val to = r.url.queryParameter("toMs")!!.toLong()
                val points = if (watchEmpty) "" else listOf(0, 1, 3).joinToString(",") { index ->
                    val start = from + index * 60000L
                    """{"startMs":$start,"endMs":${start+60000},"minimum":60,"maximum":90,"average":${72+index},"count":2,"firstSampleMs":${start+1000},"lastSampleMs":${start+59000}}"""
                }
                json = """{"fromMs":$from,"toMs":$to,"bucketMs":60000,"sourcePackage":"com.fitbit.FitbitMobile","totalSamples":${if (watchEmpty) 0 else 6},"lastSampleMs":${if (watchEmpty) "null" else from+239000},"points":[$points]}"""
            } else {
                check(r.url.encodedPath == "/api/heart-parameters")
                code = 200
                val date = r.url.queryParameter("datetimeFrom")!!
                val pulse = if (owner == "B") 82 else 72
                val row = """{"id":1,"arm":"left","heartbeat":$pulse,"systola":120,"diastola":80,"datetime":"$date"}"""
                val rows = if (outsideRow) row + "," + row.replace("\"id\":1", "\"id\":2").replace(date, r.url.queryParameter("datetimeTo")!!) else row
                json = """{"totalItems":${if (outsideRow) 2 else 1},"member":[$rows]}"""
            }
            Response.Builder().request(r).protocol(Protocol.HTTP_1_1).code(code).message("fixture").body(json.toResponseBody()).build()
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
        scenario.onActivity { it.supportFragmentManager.beginTransaction().replace(R.id.diaryTestContainer, HeartFragment(), "heart-overview").commitNow() }
    }
    private fun fragment(activity: DiaryTestHostActivity) = activity.supportFragmentManager.findFragmentByTag("heart-overview") as HeartFragment
    private fun model(scenario: ActivityScenario<DiaryTestHostActivity>): HeartViewModel {
        lateinit var model: HeartViewModel
        scenario.onActivity { model = ViewModelProvider(fragment(it))[HeartViewModel::class.java] }
        return model
    }
    private fun ready(model: HeartViewModel, predicate: (HeartViewModel.UiState) -> Boolean = { it.chart != null }) {
        runBlocking { withTimeout(10000) { model.state.first { !it.chartLoading && predicate(it) } } }
        instrumentation.waitForIdleSync()
    }
    private fun submitted(model: HeartViewModel, status: HeartViewModel.Submission) {
        runBlocking { withTimeout(10000) { model.state.first { it.submission == status } } }
        instrumentation.waitForIdleSync()
    }
    private fun click(scenario: ActivityScenario<DiaryTestHostActivity>, id: Int) = HeartComposeActions.click(compose, id)
    private fun fill(scenario: ActivityScenario<DiaryTestHostActivity>) {
        HeartComposeActions.input(compose, R.id.hearbeat, "91")
        HeartComposeActions.input(compose, R.id.systola, "131")
        HeartComposeActions.input(compose, R.id.dyastola, "49")
        HeartComposeActions.spinner(compose, scenario, R.id.armEnum, 1)
    }
    @Test fun integerPasteKeepsBoundsAndDoesNotOverwriteOtherFields() {
        launch().use { scenario ->
            val model = model(scenario); ready(model)
            fill(scenario)
            assertEquals("91", model.state.value.pulse); assertEquals("131", model.state.value.systolic); assertEquals("49", model.state.value.diastolic)
            HeartComposeActions.input(compose, R.id.hearbeat, "2147483647")
            for (invalid in listOf("2147483648", "9999999999", "1.5", "-1", "1e3")) {
                HeartComposeActions.input(compose, R.id.hearbeat, invalid)
                assertEquals("2147483647", model.state.value.pulse)
            }
            HeartComposeActions.input(compose, R.id.hearbeat, "")
            assertEquals("", model.state.value.pulse); assertEquals("131", model.state.value.systolic)
            assertFalse(requests.any { it.method == "POST" })
        }
    }
    @Test fun manualSelectionSurvivesDraftEditAndMetricSwitchUsesTheSameMeasurements() {
        launch().use { scenario ->
            val model = model(scenario); ready(model)
            HeartComposeActions.scrollChart(compose)
            scenario.onActivity {
                val chart = it.findViewById<com.github.mikephil.charting.charts.BarChart>(R.id.heartChart)
                chart.highlightValue(chart.data.getDataSetByIndex(0).getEntryForIndex(0).x, 0, true)
            }
            val selected = HeartComposeActions.text(compose, R.id.heartChartDetails)
            assertTrue(selected.contains("120/80"))
            HeartComposeActions.input(compose, R.id.hearbeat, "73")
            assertEquals(selected, HeartComposeActions.text(compose, R.id.heartChartDetails))
            val count = requests.size
            HeartComposeActions.spinner(compose, scenario, R.id.heartParameterEnum, 1)
            HeartComposeActions.scrollChart(compose)
            scenario.onActivity {
                val chart = it.findViewById<com.github.mikephil.charting.charts.BarChart>(R.id.heartChart)
                assertEquals(1, chart.data.dataSetCount)
                chart.highlightValue(chart.data.getDataSetByIndex(0).getEntryForIndex(0).x, 0, true)
            }
            assertTrue(HeartComposeActions.text(compose, R.id.heartChartDetails).contains("72"))
            assertEquals(count, requests.size)
        }
    }
    @Test fun watchSeriesKeepGapsSelectionAndSourceAcrossRecreation() {
        watchEmpty = false
        launch().use { scenario ->
            val model = model(scenario); ready(model)
            HeartComposeActions.spinner(compose, scenario, R.id.heartChartMode, 1)
            ready(model) { it.watch && it.chart is HeartOverviewSource.Chart.Watch }
            HeartComposeActions.scrollChart(compose)
            scenario.onActivity {
                val chart = it.findViewById<com.github.mikephil.charting.charts.LineChart>(R.id.watchHeartChart)
                assertEquals(2, chart.data.dataSetCount)
                chart.highlightValue(chart.data.getDataSetByIndex(0).getEntryForIndex(0).x, 0, true)
            }
            val selected = HeartComposeActions.text(compose, R.id.heartChartDetails)
            assertTrue(selected.contains("72"))
            assertFalse(HeartComposeActions.exists(compose, R.id.heartParameterEnum))
            val count = requests.size
            HeartComposeActions.input(compose, R.id.hearbeat, "73")
            assertEquals(selected, HeartComposeActions.text(compose, R.id.heartChartDetails))
            scenario.recreate(); assertSame(model, model(scenario)); ready(model) { it.watch && it.chart is HeartOverviewSource.Chart.Watch }
            assertEquals(count, requests.size)
        }
    }
    @Test fun unavailableWatchSourceCanBeRetriedAndEmptySummaryKeepsPlaceholder() {
        watchStatus = 404
        launch().use { scenario ->
            val model = model(scenario); ready(model)
            HeartComposeActions.spinner(compose, scenario, R.id.heartChartMode, 1)
            ready(model) { it.watch && it.chartError != null }
            HeartComposeActions.scrollChart(compose)
            assertEquals(instrumentation.targetContext.getString(R.string.watch_heart_unavailable), HeartComposeActions.text(compose, R.id.watchHeartPlaceholder))
            watchStatus = 200
            HeartComposeActions.click(compose, R.id.retryHeartChart)
            ready(model) { it.chart is HeartOverviewSource.Chart.Watch }
            assertEquals(instrumentation.targetContext.getString(R.string.watch_heart_empty), HeartComposeActions.text(compose, R.id.watchHeartPlaceholder))
            assertFalse(HeartComposeActions.exists(compose, R.id.heartChartDetails))
        }
    }
    @Test fun recreationKeepsDraftArmMetricAndRangeWithoutAnotherGet() {
        launch().use { scenario ->
            val model = model(scenario); ready(model); fill(scenario)
            HeartComposeActions.spinner(compose, scenario, R.id.heartParameterEnum, 1)
            scenario.onActivity { model.selectPreset(1) }
            ready(model) { it.period.preset == 1 && it.metric == 1 && it.chart != null }
            click(scenario, R.id.heartDateRange)
            val count = requests.size
            scenario.recreate(); assertSame(model, model(scenario)); ready(model)
            assertEquals("91", HeartComposeActions.text(compose, R.id.hearbeat))
            scenario.onActivity {
                assertEquals(1, it.findViewById<Spinner>(R.id.armEnum).selectedItemPosition)
                assertEquals(1, it.findViewById<Spinner>(R.id.heartParameterEnum).selectedItemPosition)
                val picker = fragment(it).childFragmentManager.findFragmentByTag("chart-date-range") as MaterialDatePicker<*>
                val period = model.state.value.period
                assertEquals(Pair(com.example.myhealth.ui.diary.DiaryDates.pickerValue(period.from), com.example.myhealth.ui.diary.DiaryDates.pickerValue(period.to)), picker.selection)
                picker.dismissNow()
            }
            assertEquals(count, requests.size)
        }
    }
    @Test fun rotationDuringPostRetainsSingleRequestAndSuccessBlocksDuplicates() {
        holdPost = true
        launch().use { scenario ->
            val model = model(scenario); ready(model); fill(scenario); click(scenario, R.id.buttonAddHeart)
            runBlocking { withTimeout(5000) { blocked.await() } }
            scenario.recreate(); assertSame(model, model(scenario))
            assertFalse(HeartComposeActions.enabled(compose, R.id.buttonAddHeart))
            assertFalse(HeartComposeActions.enabled(compose, R.id.hearbeat))
            FormToastAssertions.shown(R.string.heart_saved) { gate.countDown() }
            submitted(model, HeartViewModel.Submission.SUCCEEDED); ready(model)
            click(scenario, R.id.buttonAddHeart)
            assertEquals(1, requests.count { it.method == "POST" })
            compose.onNodeWithTag(com.example.myhealth.ui.heart.HeartTags.STATUS).assertDoesNotExist()
            scenario.onActivity { assertFalse(model.takeSuccessNotice()) }
        }
    }
    @Test fun invalidFormDoesNotPostAndFailuresKeepDraftWithExplicitRetry() {
        launch().use { scenario ->
            val model = model(scenario); ready(model); click(scenario, R.id.buttonAddHeart)
            assertFalse(requests.any { it.method == "POST" })
            fill(scenario); postStatus = 400; click(scenario, R.id.buttonAddHeart); submitted(model, HeartViewModel.Submission.FAILED)
            postStatus = 503; click(scenario, R.id.buttonAddHeart); submitted(model, HeartViewModel.Submission.UNCERTAIN)
            assertEquals("91", HeartComposeActions.text(compose, R.id.hearbeat))
            assertEquals(instrumentation.targetContext.getString(R.string.heart_save_uncertain), HeartComposeActions.text(compose, R.id.heartSaveStatus))
            postStatus = 201; click(scenario, R.id.buttonAddHeart); submitted(model, HeartViewModel.Submission.SUCCEEDED)
        }
    }
    @Test fun oldPostCannotRefreshNewAccountOrRestoreItsDraft() {
        holdPost = true
        launch().use { scenario ->
            val model = model(scenario); ready(model); fill(scenario); click(scenario, R.id.buttonAddHeart)
            runBlocking { withTimeout(5000) { blocked.await() } }
            preferences.edit().putString("auth_token", "fixture-B").putString("health_session_id", "B").commit()
            ready(model) { it.sessionId == "B" && it.chart != null }; gate.countDown()
            assertEquals("", model.state.value.pulse); assertEquals(HeartViewModel.Submission.IDLE, model.state.value.submission)
            assertEquals(1, requests.count { it.tag(SessionScope::class.java)?.id == "B" })
            assertEquals("A", requests.single { it.method == "POST" }.tag(SessionScope::class.java)?.id)
        }
    }
    @Test fun accountChangeDuringGetAndLogoutClearChartAndDisableInputs() {
        holdRead = true
        launch().use { scenario ->
            val model = model(scenario)
            runBlocking { withTimeout(5000) { blocked.await() } }
            preferences.edit().putString("auth_token", "fixture-B").putString("health_session_id", "B").commit()
            ready(model) { it.sessionId == "B" && it.chart != null }; gate.countDown()
            assertEquals(82, (model.state.value.chart as HeartOverviewSource.Chart.Manual).items.single().heartbeat)
            preferences.edit().remove("auth_token").remove("health_session_id").commit()
            ready(model) { it.sessionId == null }
            assertFalse(HeartComposeActions.enabled(compose, R.id.buttonAddHeart))
            assertFalse(HeartComposeActions.enabled(compose, R.id.toHeartDiary))
            HeartComposeActions.scrollChart(compose)
            scenario.onActivity {
                assertNull(it.findViewById<com.github.mikephil.charting.charts.BarChart>(R.id.heartChart).data)
            }
        }
    }
    @Test fun historicalRangeFiltersExclusiveEndAndKeepsUnboundedDates() {
        outsideRow = true
        launch().use { scenario ->
            val model = model(scenario); ready(model)
            val old = LocalDate.now().minusYears(2)
            scenario.onActivity { model.selectRange(old, old, "A") }
            ready(model) { it.period.from == old && it.chart != null }
            assertEquals(1, (model.state.value.chart as HeartOverviewSource.Chart.Manual).items.size)
            assertTrue(requests.all { it.url.queryParameter("period") == null })
            scenario.recreate(); ready(model)
            assertEquals(old, model.state.value.period.from)
        }
    }
    @Test fun pickerFromPreviousAccountIsDismissedAndCannotChangeNewRange() {
        launch().use { scenario ->
            val model = model(scenario); ready(model); click(scenario, R.id.heartDateRange)
            scenario.recreate(); ready(model)
            preferences.edit().putString("auth_token", "fixture-B").putString("health_session_id", "B").commit()
            ready(model) { it.sessionId == "B" && it.chart != null }
            scenario.onActivity { assertNull(fragment(it).childFragmentManager.findFragmentByTag("chart-date-range")) }
            assertEquals(LocalDate.now(model.state.value.period.zone), model.state.value.period.from)
        }
    }
}
