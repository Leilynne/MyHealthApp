package com.example.myhealth

import android.app.Activity
import android.app.Instrumentation
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.view.View
import android.widget.EditText
import androidx.core.view.doOnNextLayout
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myhealth.network.ApiClient
import com.example.myhealth.network.ApiService
import com.example.myhealth.network.SessionScope
import com.example.myhealth.ui.notification.AddLsDiaryActivity
import com.example.myhealth.ui.notification.AddLsListActivity
import com.example.myhealth.ui.notification.MedicineCatalogViewModel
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
class MedicineCatalogLifecycleTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private lateinit var preferences: SharedPreferences
    private lateinit var original: Map<String, *>
    private var oldApi: Any? = null
    private val field = ApiClient::class.java.getDeclaredField("apiService").apply { isAccessible = true }
    private lateinit var client: OkHttpClient
    private val requests = CopyOnWriteArrayList<okhttp3.Request>()
    private val selections = CopyOnWriteArrayList<Intent>()
    private val blocked = CompletableDeferred<Unit>()
    private val replied = CompletableDeferred<Unit>()
    private val gate = CountDownLatch(1)
    @Volatile private var hold = false
    @Volatile private var fail = false
    @Volatile private var emptyLast = false
    @Volatile private var noDescription = false
    private lateinit var monitor: Instrumentation.ActivityMonitor
    @Before fun setup() {
        preferences = context.getSharedPreferences("MyHealthPrefs", Context.MODE_PRIVATE); original = preferences.all
        preferences.edit().putString("auth_token", "fixture").putString("health_session_id", "A").commit()
        oldApi = field.get(null)
        client = OkHttpClient.Builder().addInterceptor {
            val r = it.request(); requests += r
            assertEquals("/api/medicine", r.url.encodedPath); assertEquals("GET", r.method)
            assertEquals("30", r.url.queryParameter("itemsPerPage"))
            val owner = r.tag(SessionScope::class.java)?.id
            try {
                if (hold && owner == "A") { blocked.complete(Unit); check(gate.await(20, TimeUnit.SECONDS)) }
                val page = r.url.queryParameter("page")!!.toInt()
                val id = if (page == 1) 1 else 31
                val query = r.url.queryParameter("name").orEmpty()
                val rows = if (page > 1 && emptyLast) "" else """{"id":$id,"name":"$owner:$query:$page","description":${if (noDescription) "null" else "\"Details $id\""}}"""
                val json = """{"totalItems":${if (emptyLast) 30 else 31},"page":$page,"itemsPerPage":30,"member":[$rows]}"""
                Response.Builder().request(r).protocol(Protocol.HTTP_1_1).code(if (fail) 503 else 200).message("fixture").body(json.toResponseBody()).build()
            } finally { if (hold && owner == "A") replied.complete(Unit) }
        }.build()
        field.set(null, Retrofit.Builder().baseUrl("https://fixture.invalid/").client(client)
            .addConverterFactory(GsonConverterFactory.create()).build().create(ApiService::class.java))
        monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (intent.component?.className == AddLsDiaryActivity::class.java.name) {
                    selections += Intent(intent); return Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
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
    private fun launch(slot: String = "evening") = ActivityScenario.launch<AddLsListActivity>(Intent(context, AddLsListActivity::class.java).putExtra("time_of_day", slot))
    private fun model(scenario: ActivityScenario<AddLsListActivity>): MedicineCatalogViewModel {
        lateinit var model: MedicineCatalogViewModel; scenario.onActivity { model = ViewModelProvider(it)[MedicineCatalogViewModel::class.java] }; return model
    }
    private fun ready(model: MedicineCatalogViewModel, predicate: (MedicineCatalogViewModel.UiState) -> Boolean = { it.items.isNotEmpty() }) {
        runBlocking { withTimeout(10000) { model.state.first { !it.loading && predicate(it) } } }; instrumentation.waitForIdleSync()
    }
    private fun click(scenario: ActivityScenario<AddLsListActivity>, id: Int) = MedicationComposeActions.click(compose,id)
    @Test fun queryPageAndSlotSurviveRotationWithoutDuplicateRequest() {
        launch("dinner").use { scenario ->
            val model = model(scenario); ready(model)
            MedicationComposeActions.input(compose,"  Fixture & one  ")
            ready(model) { it.query == "  Fixture & one  " && it.items.isNotEmpty() }
            click(scenario, R.id.pageNext); ready(model) { it.page == 2 && it.items.isNotEmpty() }
            val count = requests.size; scenario.recreate(); assertSame(model, model(scenario)); ready(model)
            assertEquals("  Fixture & one  ",MedicationComposeActions.text(compose,R.id.etSearchLs))
            compose.onNodeWithTag(com.example.myhealth.ui.notification.MedicineCatalogTags.medicine(31)).assertExists()
            assertEquals(count, requests.size); assertEquals("dinner", model.state.value.slot)
            assertEquals("Fixture & one", requests.last().url.queryParameter("name"))
        }
    }
    @Test fun retryAndEmptyLastPageKeepQueryAndReturnToExistingPage() {
        fail = true
        launch().use { scenario ->
            val model = model(scenario); ready(model) { it.error != null }
            fail = false; click(scenario, R.id.pageRetry); ready(model)
            emptyLast = true; click(scenario, R.id.pageNext); ready(model) { it.page == 1 && it.total == 30 && it.items.isNotEmpty() }
            assertEquals(listOf("1", "1", "2", "1"), requests.map { it.url.queryParameter("page") })
        }
    }
    @Test fun selectionKeepsAllSlotAliasesAndPayloadWithoutChangingLegacyMedicine() {
        preferences.edit().putString("dinner_medicine_name", "Legacy stays").putString("dinner_medicine_description", "Legacy details").commit()
        val reminders = context.getSharedPreferences("notification_prefs", 0).all
        for (slot in listOf("morning", "noon", "evening", "lunch", "dinner")) {
            noDescription = slot == "dinner"
            launch(slot).use { scenario ->
                ready(model(scenario)); MedicationComposeActions.select(compose,1)
                val selected = selections.last()
                assertEquals(slot, selected.getStringExtra("time_of_day")); assertEquals(1, selected.getIntExtra("medicine_id", 0))
                assertEquals("A::1", selected.getStringExtra("medicine_name"))
                assertEquals(if (noDescription) null else "Details 1", selected.getStringExtra("medicine_description"))
                assertEquals("A", selected.getStringExtra(AddLsListActivity.EXTRA_OWNER))
            }
        }
        assertEquals(5, selections.size); assertEquals("Legacy stays", preferences.getString("dinner_medicine_name", null))
        assertEquals(reminders, context.getSharedPreferences("notification_prefs", 0).all)
    }
    @Test fun lateReadCannotReplaceNewAccountRows() {
        hold = true
        launch().use { scenario ->
            val model = model(scenario); runBlocking { withTimeout(5000) { blocked.await() } }
            preferences.edit().putString("auth_token", "fixture-B").putString("health_session_id", "B").commit()
            ready(model) { it.sessionId == "B" && it.items.isNotEmpty() }
            gate.countDown(); runBlocking { withTimeout(5000) { replied.await() } }; instrumentation.waitForIdleSync()
            assertTrue(model.state.value.items.single().name.startsWith("B:")); assertEquals("", model.state.value.query)
            assertEquals(listOf("A", "B"), requests.map { it.tag(SessionScope::class.java)?.id })
        }
    }
    @Test fun oldRowClickDuringAccountChangeDoesNotOpenCardForNewOwner() {
        launch().use { scenario ->
            val model = model(scenario); ready(model); val old = MedicationComposeActions.rowAction(compose,1)
            scenario.onActivity {
                preferences.edit().putString("auth_token", "fixture-B").putString("health_session_id", "B").commit()
                old()
            }
            ready(model) { it.sessionId == "B" && it.items.isNotEmpty() }; assertTrue(selections.isEmpty())
            MedicationComposeActions.select(compose,1)
            assertEquals("B", selections.single().getStringExtra(AddLsListActivity.EXTRA_OWNER))
        }
    }
    @Test fun logoutClearsRowsAndDisablesSearchAndPageActions() {
        launch().use { scenario ->
            val model = model(scenario); ready(model); val old = MedicationComposeActions.rowAction(compose,1)
            scenario.onActivity { preferences.edit().remove("auth_token").remove("health_session_id").commit(); old() }
            ready(model) { it.sessionId == null }
            assertTrue(model.state.value.items.isEmpty())
            assertFalse(MedicationComposeActions.enabled(compose,R.id.etSearchLs))
            assertFalse(MedicationComposeActions.enabled(compose,R.id.pageNext))
            scenario.onActivity {model.setQuery("ignored")}
            assertEquals(1, requests.size); assertTrue(selections.isEmpty())
        }
    }
    @Test fun loginAfterLogoutReenablesRetryForNewAccount() {
        launch().use { scenario ->
            val model = model(scenario); ready(model)
            preferences.edit().remove("auth_token").remove("health_session_id").commit()
            ready(model) { it.sessionId == null }
            fail = true
            preferences.edit().putString("auth_token", "fixture-B").putString("health_session_id", "B").commit()
            ready(model) { it.sessionId == "B" && it.error != null }
            assertTrue(MedicationComposeActions.enabled(compose,R.id.pageRetry))
            fail = false; click(scenario, R.id.pageRetry)
            ready(model) { it.sessionId == "B" && it.items.isNotEmpty() }
            assertEquals(3, requests.size)
        }
    }
    @Test fun rapidSearchOnlySendsFinalQueryAndTokenRefreshDoesNotRestartIt() {
        launch().use { scenario ->
            val model = model(scenario); ready(model)
            val input = MedicationComposeActions.setQueryAction(compose)
            scenario.onActivity {input(androidx.compose.ui.text.AnnotatedString("obsolete"));input(androidx.compose.ui.text.AnnotatedString("latest"))}
            ready(model) { it.query == "latest" && it.items.isNotEmpty() }
            preferences.edit().putString("auth_token", "rotated-fixture").commit(); instrumentation.waitForIdleSync()
            assertEquals(listOf(null, "latest"), requests.map { it.url.queryParameter("name") })
            assertTrue(model.state.value.items.single().name.contains("latest"))
        }
    }
}
