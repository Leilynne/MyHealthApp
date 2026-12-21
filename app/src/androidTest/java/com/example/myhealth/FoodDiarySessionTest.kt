package com.example.myhealth

import android.content.Context
import android.content.SharedPreferences
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import com.example.myhealth.ui.diary.FoodDiaryTags
import org.junit.Rule
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myhealth.network.ApiClient
import com.example.myhealth.network.ApiService
import com.example.myhealth.network.SessionScope
import com.example.myhealth.ui.diary.DiaryFragment
import com.example.myhealth.ui.diary.DiaryViewModel
import com.example.myhealth.testing.DiaryTestHostActivity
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
import org.junit.Test
import org.junit.runner.RunWith
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

@RunWith(AndroidJUnit4::class)
class FoodDiarySessionTest {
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
    @Volatile private var hold = false
    @Volatile private var failReads = false
    @Before fun setup() {
        preferences = instrumentation.targetContext.getSharedPreferences("MyHealthPrefs", Context.MODE_PRIVATE)
        oldToken = preferences.getString("auth_token", null); oldSession = preferences.getString("health_session_id", null)
        preferences.edit().putString("auth_token", "fixture-A").putString("health_session_id", "A").commit()
        oldApi = field.get(null)
        client = OkHttpClient.Builder().addInterceptor { chain ->
            val req = chain.request(); requests += req
            val account = req.tag(SessionScope::class.java)?.id
            val path = req.url.encodedPath
            if (path == "/api/food-intake" && account == "A" && hold) {
                blocked.complete(Unit); check(gate.await(15, TimeUnit.SECONDS))
            }
            val json = when (path) {
                "/api/food-intake" -> """{"totalItems":1,"member":[{"id":501,"foodId":42,"foodName":"$account","type":"breakfast","amount":100,"date":"${req.url.queryParameter("date")}"}]}"""
                "/api/food/42" -> """{"id":42,"name":"Rice","calories":100}"""
                "/api/food-intake/nutrients" -> """{"totalCalories":${if (account == "A") 100 else 200},"totalProteins":1}"""
                else -> error("Unexpected request $req")
            }
            Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(if (failReads) 503 else 200).message("fixture").body(json.toResponseBody()).build()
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
    private fun launch(): ActivityScenario<DiaryTestHostActivity> = ActivityScenario.launch(DiaryTestHostActivity::class.java).also { scenario ->
        scenario.onActivity {
            (it.findViewById<View>(R.id.diaryTestContainer) as ViewGroup).removeAllViews()
            it.supportFragmentManager.beginTransaction().replace(R.id.diaryTestContainer, DiaryFragment(), "diary").commitNow()
        }
    }
    private fun model(scenario: ActivityScenario<DiaryTestHostActivity>): DiaryViewModel {
        lateinit var model: DiaryViewModel
        scenario.onActivity { model = ViewModelProvider(it.supportFragmentManager.findFragmentByTag("diary")!!)[DiaryViewModel::class.java] }
        return model
    }
    private fun ready(model: DiaryViewModel, predicate: (DiaryViewModel.UiState) -> Boolean) {
        runBlocking { withTimeout(10000) { model.state.first(predicate) } }; instrumentation.waitForIdleSync()
    }
    @Test fun accountSwitchAndLogoutClearRowsChartAndRejectLateResponse() {
        launch().use { scenario ->
            val model = model(scenario)
            ready(model) { it.entries.isNotEmpty() && it.nutrients != null }
            FoodComposeActions.diaryClick(compose, FoodDiaryTags.delete(501))
            hold = true
            scenario.onActivity { model.refresh() }
            runBlocking { withTimeout(5000) { blocked.await() } }
            preferences.edit().putString("auth_token", "fixture-B").putString("health_session_id", "B").commit()
            ready(model) { it.sessionId == "B" && it.entries.isNotEmpty() && it.nutrients != null }
            gate.countDown()
            androidx.test.espresso.Espresso.onView(androidx.test.espresso.matcher.ViewMatchers.withText(R.string.diary_delete_entry_title))
                .check(androidx.test.espresso.assertion.ViewAssertions.doesNotExist())
            assertEquals("B", model.state.value.entries.single().name)
            assertEquals(200, model.state.value.nutrients!!.calories)
            scenario.onActivity { model.delete(501, "A") }
            assertFalse(requests.any { it.method == "DELETE" })
            preferences.edit().remove("auth_token").remove("health_session_id").commit()
            ready(model) { it.sessionId == null }
            compose.onNodeWithTag(FoodDiaryTags.entry(501)).assertDoesNotExist()
            compose.onNodeWithTag(FoodDiaryTags.LIST).performScrollToNode(hasTestTag(FoodDiaryTags.add("breakfast")))
            compose.onNodeWithTag(FoodDiaryTags.add("breakfast")).assertIsNotEnabled()
            compose.onNodeWithTag(FoodDiaryTags.LIST).performScrollToNode(hasTestTag(FoodDiaryTags.CHART))
            androidx.test.espresso.Espresso.onView(androidx.test.espresso.matcher.ViewMatchers.isAssignableFrom(com.github.mikephil.charting.charts.PieChart::class.java))
                .check { view, _ -> assertNull((view as com.github.mikephil.charting.charts.PieChart).data) }

        }
    }
    @Test fun independentEntryAndNutrientRetriesRecoverWithoutLosingDate() {
        failReads = true
        launch().use { scenario ->
            val model = model(scenario)
            ready(model) { it.error != null && it.nutrientsError != null }
            failReads = false
            FoodComposeActions.diaryClick(compose, FoodDiaryTags.RETRY)
            ready(model) { it.entries.isNotEmpty() && !it.mealsLoading }
            assertNotNull(model.state.value.nutrientsError)
            FoodComposeActions.diaryClick(compose, FoodDiaryTags.NUTRIENTS_RETRY)
            ready(model) { it.nutrients != null }
            assertEquals(LocalDate.now(), model.state.value.date)
            assertEquals("A", model.state.value.entries.single().name)
            compose.onNodeWithTag(FoodDiaryTags.NUTRIENTS_RETRY).assertDoesNotExist()
        }
    }
    @Test fun recreationDuringLoadKeepsViewModelAndDoesNotDuplicateRequests() {
        hold = true
        launch().use { scenario ->
            val model = model(scenario)
            runBlocking { withTimeout(5000) { blocked.await() } }
            scenario.recreate()
            assertSame(model, model(scenario))
            gate.countDown()
            ready(model) { it.entries.isNotEmpty() && !it.mealsLoading }
            assertEquals(1, requests.count { it.url.encodedPath == "/api/food-intake" })
            assertEquals(LocalDate.now(), model.state.value.date)
        }
    }
}
