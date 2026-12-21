package com.example.myhealth

import android.app.Activity
import android.app.Instrumentation
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myhealth.network.ApiClient
import com.example.myhealth.network.ApiService
import com.example.myhealth.network.SessionScope
import com.example.myhealth.testing.DiaryTestHostActivity
import com.example.myhealth.ui.notification.*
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
class MedicationScheduleLifecycleTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private lateinit var preferences: SharedPreferences
    private lateinit var reminders: SharedPreferences
    private lateinit var original: Map<String, *>
    private lateinit var originalReminders: Map<String, *>
    private val field = ApiClient::class.java.getDeclaredField("apiService").apply { isAccessible = true }
    private var oldApi: Any? = null
    private lateinit var client: OkHttpClient
    private val requests = CopyOnWriteArrayList<okhttp3.Request>()
    private val details = CopyOnWriteArrayList<Intent>()
    private val gate = CountDownLatch(1)
    private val started = CompletableDeferred<Unit>(); private val replied = CompletableDeferred<Unit>()
    @Volatile private var holdRead = false
    @Volatile private var holdDelete = false
    @Volatile private var failSecond = false
    @Volatile private var loseDelete = false
    @Volatile private var deleted = false
    private lateinit var monitor: Instrumentation.ActivityMonitor
    @Before fun setup() {
        preferences = context.getSharedPreferences("MyHealthPrefs", Context.MODE_PRIVATE)
        reminders = context.getSharedPreferences("notification_prefs", Context.MODE_PRIVATE)
        original = preferences.all; originalReminders = reminders.all
        preferences.edit().clear().putString("auth_token", "fixture").putString("health_session_id", "A")
            .putString("morning_medicine_name", "Legacy").putString("morning_medicine_description", "Private").commit()
        reminders.edit().clear().putInt("morning_time_hour", 8).putInt("morning_time_minute", 15).commit()
        oldApi = field.get(null)
        client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request(); requests += request
            val owner = request.tag(SessionScope::class.java)?.id
            assertTrue(owner == "A" || owner == "B")
            val held = owner == "A" && (holdRead && request.method == "GET" || holdDelete && request.method == "DELETE")
            if (held) { started.complete(Unit); check(gate.await(20, TimeUnit.SECONDS)) }
            try {
                var status = 200
                val body = if (request.method == "DELETE") {
                    assertEquals("/api/medication-schedule/1", request.url.encodedPath)
                    deleted = true; status = if (loseDelete) 503 else 204; ""
                } else {
                    assertEquals("GET", request.method); assertEquals("/api/medication-schedule", request.url.encodedPath)
                    assertEquals("30", request.url.queryParameter("itemsPerPage"))
                    val page = request.url.queryParameter("page")!!.toInt()
                    if (failSecond && page == 2) { status = 503; "{}" } else {
                        val ids = (1..31).filter { !(deleted && it == 1) }.drop((page - 1) * 30).take(30)
                        val rows = ids.joinToString(",") { id ->
                            """{"medicationScheduleId":$id,"medicineId":12,"timeOfDay":"${if (id == 31) "evening" else "morning"}","medicineName":"$owner:$id","medicineDescription":null}"""
                        }
                        """{"totalItems":${if (deleted) 30 else 31},"member":[$rows]}"""
                    }
                }
                Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(status).message("fixture").body(body.toResponseBody()).build()
            } finally { if (held) replied.complete(Unit) }
        }.build()
        field.set(null, Retrofit.Builder().baseUrl("https://fixture.invalid/").client(client)
            .addConverterFactory(GsonConverterFactory.create()).build().create(ApiService::class.java))
        monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (intent.component?.className == LsDetailActivity::class.java.name) {
                    details += Intent(intent); return Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
                }
                if (intent.component?.className == AddLsListActivity::class.java.name) return Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
                return null
            }
        }
        instrumentation.addMonitor(monitor)
    }
    private fun restore(preferences: SharedPreferences, values: Map<String, *>) {
        preferences.edit().clear().apply { values.forEach { (key, value) -> when (value) {
            is String -> putString(key, value)
            is Int -> putInt(key, value)
            is Long -> putLong(key, value)
            is Boolean -> putBoolean(key, value)
            is Float -> putFloat(key, value)
        } } }.commit()
    }
    @After fun cleanup() {
        gate.countDown(); instrumentation.removeMonitor(monitor); field.set(null, oldApi)
        restore(preferences, original); restore(reminders, originalReminders)
        client.dispatcher.executorService.shutdown(); client.connectionPool.evictAll()
    }
    private fun launch() = ActivityScenario.launch(DiaryTestHostActivity::class.java).also { scenario -> scenario.onActivity {
        it.supportFragmentManager.beginTransaction().replace(R.id.diaryTestContainer, NotificationFragment(), "schedule").commitNow()
    } }
    private fun model(scenario: ActivityScenario<DiaryTestHostActivity>): MedicationScheduleViewModel {
        lateinit var result: MedicationScheduleViewModel
        scenario.onActivity { result = ViewModelProvider(it.supportFragmentManager.findFragmentByTag("schedule")!!)[MedicationScheduleViewModel::class.java] }; return result
    }
    private fun ready(model: MedicationScheduleViewModel, condition: (MedicationScheduleViewModel.UiState) -> Boolean = { it.loaded }) {
        runBlocking { withTimeout(5000) { model.state.first(condition) } }; instrumentation.waitForIdleSync()
    }
    private fun askDelete(scenario: ActivityScenario<DiaryTestHostActivity>, local: Boolean = false) {
        val key = if(local) com.example.myhealth.ui.notification.MedicationScheduleViewModel.Key(legacySlot=MedicationTimeSlot.MORNING) else com.example.myhealth.ui.notification.MedicationScheduleViewModel.Key(id=1)
        MedicationComposeActions.clickTag(compose,MedicationTags.delete(key))
    }
    private fun confirm(scenario: ActivityScenario<DiaryTestHostActivity>) = MedicationComposeActions.confirm(scenario)
    private fun gets() = requests.count { it.method == "GET" }

    @Test fun allPagesAndLegacySurviveRecreationWithoutExtraRead() {
        launch().use { scenario ->
            val vm = model(scenario); ready(vm)
            assertEquals(listOf("1", "2"), requests.map { it.url.queryParameter("page") })
            assertEquals(31,MedicationComposeActions.rowCount(compose,R.id.morningCard));assertEquals(1,MedicationComposeActions.rowCount(compose,R.id.dinnerCard))
            scenario.recreate(); assertSame(vm, model(scenario)); ready(vm); assertEquals(2, gets())
            assertEquals("A", preferences.getString(PreferencesLegacyMedicineStore.OWNER, null))
            assertEquals(8, reminders.getInt("morning_time_hour", -1))
        }
    }
    @Test fun deleteContinuesAcrossRotationAndReloadsWithoutDuplicateDelete() {
        holdDelete = true
        launch().use { scenario ->
            val vm = model(scenario); ready(vm); askDelete(scenario); confirm(scenario)
            runBlocking { withTimeout(5000) { started.await() } }
            scenario.recreate(); assertSame(vm, model(scenario))
            assertFalse(MedicationComposeActions.deleteEnabled(compose,R.id.morningCard,0))
            gate.countDown();ready(vm) { it.loaded && it.deleting == null && it.rows.none { row -> row.key.id == 1 } }
            assertEquals(1, requests.count { it.method == "DELETE" }); assertEquals(3, gets())
            assertEquals("Legacy", preferences.getString("morning_medicine_name", null)); assertEquals(8, reminders.getInt("morning_time_hour", -1))
        }
    }
    @Test fun failedLaterPageShowsNoPartialServerRowsAndRetryStartsAtFirstPage() {
        failSecond = true
        launch().use { scenario ->
            val vm = model(scenario); ready(vm) { it.error != null }
            assertEquals(listOf("Legacy"), vm.state.value.rows.map { it.name })
            assertEquals(1,MedicationComposeActions.rowCount(compose,R.id.morningCard));assertTrue(MedicationComposeActions.exists(compose,R.id.retryMedicines))
            failSecond = false; MedicationComposeActions.click(compose,R.id.retryMedicines); ready(vm)
            assertEquals(listOf("1", "2", "1", "2"), requests.map { it.url.queryParameter("page") })
        }
    }
    @Test fun ambiguousDeleteReconcilesCommittedChangeWithoutAnotherDelete() {
        loseDelete = true
        launch().use { scenario ->
            val vm = model(scenario); ready(vm); askDelete(scenario); confirm(scenario)
            ready(vm) { it.loaded && it.notice == MedicationScheduleViewModel.Notice.DELETE_UNCERTAIN }
            assertTrue(vm.state.value.rows.none { it.key.id == 1 }); assertEquals(1, requests.count { it.method == "DELETE" })
            assertEquals(context.getString(R.string.medication_delete_uncertain),MedicationComposeActions.text(compose,R.id.medicineStatus))
        }
    }
    @Test fun legacyRemovalOnlyRemovesItsOwnPreferenceKeys() {
        launch().use { scenario ->
            val vm = model(scenario); ready(vm); val before = gets(); askDelete(scenario, true); confirm(scenario); ready(vm) { it.rows.none { row -> row.key.legacySlot != null } }
            assertEquals(before, gets()); assertTrue(requests.none { it.method == "DELETE" })
            assertFalse(preferences.contains("morning_medicine_name")); assertFalse(preferences.contains("morning_medicine_description"))
            assertEquals(31, vm.state.value.rows.size); assertEquals(8, reminders.getInt("morning_time_hour", -1))
        }
    }
    @Test fun staleConfirmationCannotDeleteForAnotherAccountAndLegacyIsNotAdopted() {
        launch().use { scenario ->
            val vm = model(scenario); ready(vm); askDelete(scenario)
            preferences.edit().putString("health_session_id", "B").commit(); ready(vm) { it.loaded && it.owner == "B" }; confirm(scenario)
            assertTrue(requests.none { it.method == "DELETE" }); assertTrue(vm.state.value.rows.none { it.key.legacySlot != null })
            assertEquals("Legacy", preferences.getString("morning_medicine_name", null))
            preferences.edit().putString("health_session_id", "A").commit(); ready(vm) { it.loaded && it.owner == "A" }
            assertEquals("Legacy", vm.state.value.rows.last().name)
        }
    }
    @Test fun lateOldReadDoesNotReplaceNewAccountOrRequestItsNextPage() {
        holdRead = true
        launch().use { scenario ->
            val vm = model(scenario); runBlocking { withTimeout(5000) { started.await() } }
            preferences.edit().putString("health_session_id", "B").commit(); ready(vm) { it.loaded && it.owner == "B" }
            gate.countDown(); runBlocking { withTimeout(5000) { replied.await() } }; instrumentation.waitForIdleSync()
            assertTrue(vm.state.value.rows.all { it.name.startsWith("B:") })
            assertEquals(1, requests.count { it.tag(SessionScope::class.java)?.id == "A" })
        }
    }
    @Test fun logoutDuringDeleteClearsRowsAndDoesNotRefreshForOldOwner() {
        holdDelete = true
        launch().use { scenario ->
            val vm = model(scenario); ready(vm); askDelete(scenario); confirm(scenario)
            runBlocking { withTimeout(5000) { started.await() } }
            preferences.edit().remove("auth_token").commit(); ready(vm) { it.owner == null }
            assertTrue(vm.state.value.rows.isEmpty())
            assertFalse(MedicationComposeActions.slotEnabled(compose,R.id.morningCard,R.id.addMedicine))
            gate.countDown(); runBlocking { withTimeout(5000) { replied.await() } }; instrumentation.waitForIdleSync()
            assertEquals(2, gets()); assertNull(vm.state.value.owner)
        }
    }
    @Test fun changedLegacySnapshotCannotRemoveReplacementAndDetailsUseCurrentPayload() {
        launch().use { scenario ->
            val vm = model(scenario); ready(vm); askDelete(scenario, true)
            preferences.edit().putString("morning_medicine_name", "Replacement").putString("morning_medicine_description", "New").commit()
            ready(vm) { it.rows.any { row -> row.name == "Replacement" } }; confirm(scenario)
            assertEquals("Replacement", preferences.getString("morning_medicine_name", null))
            MedicationComposeActions.clickTag(compose,MedicationTags.details(MedicationScheduleViewModel.Key(legacySlot=MedicationTimeSlot.MORNING)))
            assertEquals("Replacement", details.single().getStringExtra("medicine_name")); assertEquals("New", details.single().getStringExtra("medicine_description"))
        }
    }
    @Test fun staleRowClickBeforeSessionObserverCannotOpenOldDetails() {
        launch().use { scenario ->
            val vm = model(scenario); ready(vm)
            val old = MedicationComposeActions.action(compose,MedicationTags.details(MedicationScheduleViewModel.Key(id=1)))
            scenario.onActivity {preferences.edit().putString("health_session_id","B").commit();old()}
            ready(vm) { it.loaded && it.owner == "B" }; assertTrue(details.isEmpty())
        }
    }
    @Test fun returningFromCatalogRefreshesWhileTokenRefreshDoesNot() {
        launch().use { scenario ->
            val vm = model(scenario); ready(vm)
            preferences.edit().putString("auth_token", "rotated").commit(); instrumentation.waitForIdleSync(); assertEquals(2, gets())
            MedicationComposeActions.slotClick(compose,R.id.morningCard,R.id.addMedicine)
            ready(vm) { it.loaded && gets() == 4 }; assertEquals(4, gets())
        }
    }
    @Test fun timePickerSavesAllSlotsAndClearOnlyRemovesSelectedReminder() {
        launch().use { scenario ->
            val vm=model(scenario);ready(vm)
            val before=vm.state.value.rows
            for((index,slot) in MedicationTimeSlot.values().withIndex()) {
                MedicationComposeActions.clickTag(compose,MedicationTags.time(slot))
                scenario.onActivity {activity ->
                    val fragment=activity.supportFragmentManager.findFragmentByTag("schedule")!!
                    val dialogs=fragment.javaClass.getDeclaredField("dialogs").apply {isAccessible=true}.get(fragment) as List<*>
                    val picker=dialogs.filterIsInstance<android.app.TimePickerDialog>().single()
                    picker.updateTime(8+index,15+index)
                    picker.getButton(android.content.DialogInterface.BUTTON_POSITIVE).performClick()
                }
                instrumentation.waitForIdleSync()
                if(!MedicationReminders.isExactAllowed(context)) onView(withText(R.string.medication_later)).inRoot(isDialog()).perform(click())
                compose.onNodeWithTag(MedicationTags.time(slot)).assertTextContains(String.format(java.util.Locale.getDefault(),"%02d:%02d",8+index,15+index),substring=true)
                assertEquals(8+index,MedicationReminders.hour(context,slot))
                assertEquals(15+index,MedicationReminders.minute(context,slot))
            }
            MedicationComposeActions.clickTag(compose,MedicationTags.clear(MedicationTimeSlot.NOON));confirm(scenario)
            compose.onNodeWithTag(MedicationTags.clear(MedicationTimeSlot.NOON)).assertDoesNotExist()
            assertEquals(-1,MedicationReminders.hour(context,MedicationTimeSlot.NOON))
            assertEquals(8,MedicationReminders.hour(context,MedicationTimeSlot.MORNING))
            assertEquals(10,MedicationReminders.hour(context,MedicationTimeSlot.EVENING))
            assertEquals(before,vm.state.value.rows);assertEquals(2,gets());assertTrue(requests.none {it.method=="DELETE"})
        }
    }
    @Test fun oldReminderConfirmationCannotClearSettingsAfterAccountChange() {
        launch().use { scenario ->
            val vm = model(scenario); ready(vm)
            MedicationComposeActions.slotClick(compose,R.id.morningCard,R.id.clearReminder)
            preferences.edit().putString("health_session_id", "B").commit(); ready(vm) { it.loaded && it.owner == "B" }; confirm(scenario)
            assertEquals(8, reminders.getInt("morning_time_hour", -1)); assertEquals(15, reminders.getInt("morning_time_minute", -1))
        }
    }
}
