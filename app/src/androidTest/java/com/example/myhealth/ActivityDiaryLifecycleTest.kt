package com.example.myhealth

import android.app.Activity
import android.app.Instrumentation
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Bundle
import android.os.Parcel
import android.os.ParcelFileDescriptor
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.util.Pair
import androidx.lifecycle.Observer
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myhealth.network.ApiClient
import com.example.myhealth.network.ApiService
import com.example.myhealth.network.SessionScope
import com.example.myhealth.testing.DiaryTestHostActivity
import com.example.myhealth.ui.activity.ActivityDiaryFragment
import com.example.myhealth.ui.activity.ActivityDiaryViewModel
import com.example.myhealth.ui.diary.DiaryDates
import com.example.myhealth.ui.export.DiaryPdfExportModel
import com.example.myhealth.ui.export.DiaryNavigation
import com.google.android.material.datepicker.MaterialDatePicker
import java.io.File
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
class ActivityDiaryLifecycleTest {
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
    @Volatile private var holdGet = false
    @Volatile private var holdDelete = false
    @Volatile private var holdExport = false
    @Volatile private var failExport = false
    @Volatile private var getStatus = 200
    @Volatile private var deleteStatus = 204
    @Volatile private var lastDeleted = false
    @Volatile private var watchDeleted = false
    private var monitor: Instrumentation.ActivityMonitor? = null
    private lateinit var target: File
    private val from = LocalDate.of(2024, 2, 29)
    private val to = LocalDate.of(2024, 3, 1)

    @Before fun setup() {
        preferences = instrumentation.targetContext.getSharedPreferences("MyHealthPrefs", Context.MODE_PRIVATE)
        oldToken = preferences.getString("auth_token", null); oldSession = preferences.getString("health_session_id", null)
        preferences.edit().putString("auth_token", "fixture").putString("health_session_id", "A").commit()
        oldApi = field.get(null)
        client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request(); requests += request
            val owner = request.tag(SessionScope::class.java)?.id
            val export = request.url.queryParameter("itemsPerPage") == "100"
            val page = request.url.queryParameter("page")?.toInt() ?: 1
            if (owner == "A" && (holdGet && request.method == "GET" && !export || holdDelete && request.method == "DELETE" || holdExport && export && page == 2)) {
                blocked.complete(Unit); check(gate.await(20, TimeUnit.SECONDS))
            }
            val code: Int
            val json: String
            if (request.method == "DELETE") {
                code = deleteStatus
                if (code in 200..299 || code == 404) {
                    if (request.url.encodedPath.endsWith("/31")) lastDeleted = true else watchDeleted = true
                }
                json = ""
            } else {
                code = if (export && failExport && page == 3) 503 else getStatus
                val start = LocalDate.parse(request.url.queryParameter("dateFrom")).atStartOfDay(ZoneId.of(request.url.queryParameter("timeZone"))).toInstant().toEpochMilli()
                val rows = if (export) ((page - 1) * 100 + 1..minOf(page * 100, 205)).joinToString(",") { item(it, "manual", "Entry$it", start) }
                    else if (page == 2) { if (lastDeleted) "" else item(31, "manual", "$owner last", start) }
                    else listOfNotNull(item(1, "manual", "$owner manual", start), if (watchDeleted) null else item(1, "watch", "$owner watch", start)).joinToString(",")
                val total = if (export) 205 else if (lastDeleted || watchDeleted) 30 else 31
                json = """{"member":[$rows],"totalItems":$total,"page":$page,"itemsPerPage":${if (export) 100 else 30}}"""
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(code).message("fixture").body(json.toResponseBody()).build()
        }.build()
        field.set(null, Retrofit.Builder().baseUrl("https://fixture.invalid/").client(client)
            .addConverterFactory(GsonConverterFactory.create()).build().create(ApiService::class.java))
        target = File.createTempFile("activity-lifecycle-", ".pdf", instrumentation.targetContext.externalCacheDir)
    }
    private fun item(id: Int, source: String, name: String, start: Long) =
        """{"id":$id,"source":"$source","name":"$name","startMs":$start,"endMs":${start+3600000},"durationSeconds":3600,"calories":${if (source == "watch") "null" else "120.5"}}"""
    @After fun cleanup() {
        gate.countDown(); monitor?.let { instrumentation.removeMonitor(it) }; field.set(null, oldApi)
        preferences.edit().apply {
            if (oldToken == null) remove("auth_token") else putString("auth_token", oldToken)
            if (oldSession == null) remove("health_session_id") else putString("health_session_id", oldSession)
        }.commit()
        client.dispatcher.executorService.shutdown(); client.connectionPool.evictAll(); target.delete()
    }
    private fun launch() = ActivityScenario.launch(DiaryTestHostActivity::class.java).also { scenario ->
        scenario.onActivity {
            val fragment = ActivityDiaryFragment().apply { arguments = Bundle().apply {
                putBundle(DiaryNavigation.RANGE, Bundle().apply { putString("from", from.toString()); putString("to", to.toString()) })
            } }
            it.supportFragmentManager.beginTransaction().replace(R.id.diaryTestContainer, fragment, "activity-diary").commitNow()
        }
    }
    private fun fragment(activity: DiaryTestHostActivity) = activity.supportFragmentManager.findFragmentByTag("activity-diary") as ActivityDiaryFragment
    private fun model(scenario: ActivityScenario<DiaryTestHostActivity>): ActivityDiaryViewModel {
        lateinit var model: ActivityDiaryViewModel
        scenario.onActivity { model = ViewModelProvider(fragment(it))[ActivityDiaryViewModel::class.java] }
        return model
    }
    private fun ready(model: ActivityDiaryViewModel, predicate: (ActivityDiaryViewModel.UiState) -> Boolean = { it.items.isNotEmpty() }) {
        runBlocking { withTimeout(10000) { model.state.first { !it.loading && predicate(it) } } }
        instrumentation.waitForIdleSync()
    }
    private fun click(scenario: ActivityScenario<DiaryTestHostActivity>, id: Int) = ActivityComposeActions.click(compose, id)
    private fun confirmDelete(scenario: ActivityScenario<DiaryTestHostActivity>, row: Int = 0): View {
        lateinit var positive: View
        val item = model(scenario).state.value.items[row]
        val id = "${item.key.source}_${item.key.id}"
        ActivityComposeActions.delete(compose, "activity", id)
        scenario.onActivity {
            val dialog = (fragment(it).javaClass.getDeclaredField("dialog").apply { isAccessible = true }.get(fragment(it)) as AlertDialog)
            positive = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
        }
        return positive
    }
    @Test fun rangePageAndPickerSurviveRecreationWithoutDuplicateGet() {
        launch().use { scenario ->
            val model = model(scenario); ready(model)
            click(scenario, R.id.activityDiaryNext); ready(model) { it.page == 2 && it.items.isNotEmpty() }
            val count = requests.size
            click(scenario, R.id.activityDiaryPeriod)
            scenario.recreate()
            assertSame(model, model(scenario)); ready(model) { it.page == 2 }
            scenario.onActivity {
                assertEquals(from, model.state.value.period.from)
                assertEquals(to, model.state.value.period.to)
                val picker = fragment(it).childFragmentManager.findFragmentByTag("diary-export-period") as MaterialDatePicker<*>
                assertEquals(Pair(DiaryDates.pickerValue(from), DiaryDates.pickerValue(to)), picker.selection)
                picker.dismissNow()
            }
            assertEquals(count, requests.size)
        }
    }
    @Test fun httpErrorsRetryAndWatchDeleteKeepManualWithSameId() {
        getStatus = 404
        launch().use { scenario ->
            val model = model(scenario); ready(model) { it.error != null }
            assertEquals(instrumentation.targetContext.getString(R.string.activity_diary_unavailable), ActivityComposeActions.text(compose, R.id.activityDiaryStatus))
            getStatus = 400; click(scenario, R.id.activityDiaryRetry); ready(model) { it.error != null }
            assertEquals(instrumentation.targetContext.getString(R.string.watch_heart_range), ActivityComposeActions.text(compose, R.id.activityDiaryStatus))
            getStatus = 200; click(scenario, R.id.activityDiaryRetry); ready(model)
            val positive = confirmDelete(scenario, 1)
            scenario.onActivity { positive.performClick() }
            ready(model) { it.total == 30 && it.deleting == null && it.items.size == 1 }
            assertEquals("manual", model.state.value.items.single().key.source)
            assertEquals("/api/activity-diary/watch/1", requests.single { it.method == "DELETE" }.url.encodedPath)
        }
    }
    @Test fun rotationDuringDeleteKeepsOneOperationAndFallsBackFromEmptyLastPage() {
        holdDelete = true
        launch().use { scenario ->
            val model = model(scenario); ready(model)
            click(scenario, R.id.activityDiaryNext); ready(model) { it.page == 2 && it.items.isNotEmpty() }
            val positive = confirmDelete(scenario)
            scenario.onActivity { positive.performClick() }
            runBlocking { withTimeout(5000) { blocked.await() } }
            scenario.recreate(); assertSame(model, model(scenario))
            assertFalse(ActivityComposeActions.enabled(compose, R.id.activityDiaryPeriod))
            gate.countDown(); ready(model) { it.page == 1 && it.deleting == null && it.items.isNotEmpty() }
            assertEquals(1, requests.count { it.method == "DELETE" })
        }
    }
    @Test fun staleConfirmationIsDismissedAndCannotDeleteFromNewAccount() {
        launch().use { scenario ->
            val model = model(scenario); ready(model)
            val positive = confirmDelete(scenario)
            preferences.edit().putString("auth_token", "fixture-B").putString("health_session_id", "B").commit()
            ready(model) { it.sessionId == "B" && it.items.isNotEmpty() }
            scenario.onActivity { positive.performClick() }
            assertFalse(requests.any { it.method == "DELETE" })
            assertTrue(model.state.value.items.all { it.name!!.startsWith("B") })
            assertEquals(LocalDate.now(model.state.value.period.zone), model.state.value.period.from)
        }
    }
    @Test fun accountChangeDuringGetAndLogoutClearRowsAndDisableActions() {
        holdGet = true
        launch().use { scenario ->
            val model = model(scenario)
            runBlocking { withTimeout(5000) { blocked.await() } }
            preferences.edit().putString("auth_token", "fixture-B").putString("health_session_id", "B").commit()
            ready(model) { it.sessionId == "B" && it.items.isNotEmpty() }
            gate.countDown()
            assertTrue(model.state.value.items.all { it.name!!.startsWith("B") })
            preferences.edit().remove("auth_token").remove("health_session_id").commit()
            ready(model) { it.sessionId == null }
            assertEquals(0, ActivityComposeActions.rows(compose, "activity"))
            assertFalse(ActivityComposeActions.enabled(compose, R.id.activityDiaryPeriod))
            assertFalse(ActivityComposeActions.enabled(compose, R.id.exportActivityPdf))
        }
    }
    @Test fun deleteFromOldAccountCannotRefreshOrBlockNewAccount() {
        holdDelete = true
        launch().use { scenario ->
            val model = model(scenario); ready(model)
            val positive = confirmDelete(scenario)
            scenario.onActivity { positive.performClick() }
            runBlocking { withTimeout(5000) { blocked.await() } }
            preferences.edit().putString("auth_token", "fixture-B").putString("health_session_id", "B").commit()
            ready(model) { it.sessionId == "B" && it.items.isNotEmpty() }
            gate.countDown()
            assertNull(model.state.value.deleting)
            assertEquals(1, requests.count { it.tag(SessionScope::class.java)?.id == "B" })
            assertEquals("A", requests.single { it.method == "DELETE" }.tag(SessionScope::class.java)?.id)
        }
    }
    private fun documentMonitor() {
        monitor = instrumentation.addMonitor(IntentFilter(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE); addDataType("application/pdf")
        }, Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(Uri.fromFile(target))), true)
    }
    private fun finishedPdf(scenario: ActivityScenario<DiaryTestHostActivity>, count: Int = 3) {
        val done = CompletableDeferred<Unit>()
        lateinit var pdf: DiaryPdfExportModel
        val observer = Observer<DiaryPdfExportModel.State> { if (!it.busy && requests.count { r -> r.url.queryParameter("itemsPerPage") == "100" } >= count) done.complete(Unit) }
        scenario.onActivity { pdf = ViewModelProvider(fragment(it))[DiaryPdfExportModel::class.java]; pdf.state().observeForever(observer) }
        try { runBlocking { withTimeout(15000) { done.await() } } } finally { scenario.onActivity { pdf.state().removeObserver(observer) } }
        instrumentation.waitForIdleSync()
    }
    @Test fun pdfReadsEveryPageAndKeepsSnapshotAndJobAcrossRotation() {
        holdExport = true; documentMonitor()
        launch().use { scenario ->
            val model = model(scenario); ready(model)
            click(scenario, R.id.exportActivityPdf)
            runBlocking { withTimeout(5000) { blocked.await() } }
            scenario.onActivity {
                val saved = Bundle(); fragment(it).onSaveInstanceState(saved)
                val parcel = Parcel.obtain()
                try { parcel.writeBundle(saved); assertTrue(parcel.dataSize() < 8192) } finally { parcel.recycle() }
            }
            scenario.recreate(); assertSame(model, model(scenario))
            scenario.onActivity { model.selectRange(from.minusDays(3), from, "A") }
            gate.countDown(); finishedPdf(scenario)
            val exports = requests.filter { it.url.queryParameter("itemsPerPage") == "100" }
            assertEquals(listOf("1", "2", "3"), exports.map { it.url.queryParameter("page") })
            assertTrue(exports.all { it.url.queryParameter("dateFrom") == from.toString() && it.url.queryParameter("dateTo") == to.toString() && it.tag(SessionScope::class.java)?.id == "A" })
            ParcelFileDescriptor.open(target, ParcelFileDescriptor.MODE_READ_ONLY).use { file ->
                PdfRenderer(file).use { renderer ->
                    assertEquals(13, renderer.pageCount)
                    renderer.openPage(renderer.pageCount - 1).use { page ->
                        if (android.os.Build.VERSION.SDK_INT >= 35) assertTrue(page.textContents.joinToString { it.text }.replace(" ", "").contains("Entry205"))
                    }
                }
            }
        }
    }
    @Test fun failedExportPageDoesNotReplaceExistingDocument() {
        failExport = true; documentMonitor(); target.writeText("unchanged")
        launch().use { scenario ->
            ready(model(scenario)); click(scenario, R.id.exportActivityPdf); finishedPdf(scenario)
            assertEquals("unchanged", target.readText())
        }
    }
    @Test fun accountChangeDuringExportCannotSwitchRemainingPagesToNewOwner() {
        holdExport = true; documentMonitor(); target.writeText("unchanged")
        launch().use { scenario ->
            val model = model(scenario); ready(model); click(scenario, R.id.exportActivityPdf)
            runBlocking { withTimeout(5000) { blocked.await() } }
            preferences.edit().putString("auth_token", "fixture-B").putString("health_session_id", "B").commit()
            ready(model) { it.sessionId == "B" && it.items.isNotEmpty() }
            gate.countDown(); finishedPdf(scenario, 2)
            assertEquals("unchanged", target.readText())
            assertTrue(requests.filter { it.url.queryParameter("itemsPerPage") == "100" }.all { it.tag(SessionScope::class.java)?.id == "A" })
        }
    }
}
