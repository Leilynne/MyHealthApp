package com.example.myhealth.ui.activity

import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import android.widget.TextView
import android.widget.Spinner
import android.widget.ArrayAdapter
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.semantics.SemanticsActions
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myhealth.ActivityComposeActions
import com.example.myhealth.R
import com.example.myhealth.scrollIfNeeded
import com.example.myhealth.testing.DiaryTestHostActivity
import com.example.myhealth.ui.compose.MyHealthComposeTheme
import com.example.myhealth.ui.paging.PagingBar
import com.example.myhealth.ui.diary.DiaryDates
import com.github.mikephil.charting.charts.BarChart
import com.github.mikephil.charting.charts.LineChart
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Same fixture data for Compose and optional XML references; no HTTP, account data or document writes. */
class ActivityLayoutTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val from = LocalDate.of(2026, 12, 18)
    private val to = from.plusDays(2)
    private val period = ActivityDiaryViewModel.Period(from, to, ZoneId.of("Asia/Yekaterinburg"))
    private fun chart(weight: Boolean) = ActivityOverviewSource.Chart(weight, (0..2).map {
        ActivityOverviewSource.Point("${18 + it}.12", if (weight) "${from.plusDays(it.toLong())}T08:00:00Z" else from.plusDays(it.toLong()).toString(),
            100.0 + it * 20, 200.0 + it * 10, 72.5 + it / 10.0, true, false)
    })
    private fun overview() = ActivityOverviewViewModel.UiState("fixture", period, to, input = "100",
        profile = ActivityOverviewSource.Profile(200, 75.5), energy = ActivityOverviewSource.Energy(340.0, false), chart = chart(false))
    private fun activityState() = ActivityDiaryViewModel.UiState(period, "fixture", total = 60, items = (1..30).map {
        ActivityDiarySource.Item(ActivityDiarySource.Key(if (it % 2 == 0) "watch" else "manual", it),
            "Упражнение $it с длинным названием и уточнением нагрузки", null, null,
            from.atStartOfDay(period.zone).toInstant().toEpochMilli() + it * 60_000L,
            from.atStartOfDay(period.zone).toInstant().toEpochMilli() + it * 60_000L + 1_800_000L, 1800L, 150.0)
    })
    private fun weightState() = WeightDiaryViewModel.UiState(period, "fixture", total = 60, items = (1..30).map {
        WeightDiarySource.Item(it, 70 + it / 10.0, "${from}T08:00:00Z")
    })
    @Test fun controlsFitCurrentWindowAndTheme() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val args = InstrumentationRegistry.getArguments()
        val screen = args.getString("screen") ?: "activity-overview"
        val xml = args.getString("activityXml") == "true"
        val label = args.getString("catalogCase") ?: "default"
        val oldMode = AppCompatDelegate.getDefaultNightMode()
        instrumentation.runOnMainSync { AppCompatDelegate.setDefaultNightMode(if (args.getString("catalogDark") == "true") AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO) }
        try {
            ActivityScenario.launch(DiaryTestHostActivity::class.java).use { scenario ->
                lateinit var root: View
                var saved = false
                var exported = false
                var deleted = false
                var next = false
                var openedPeriod = false
                scenario.onActivity { activity ->
                    activity.supportActionBar?.hide()
                    if (xml) {
                        root = activity.layoutInflater.inflate(when (screen) {
                            "activity-overview" -> R.layout.fragment_activity
                            "activity-diary" -> R.layout.fragment_activity_diary
                            else -> R.layout.fragment_weight_diary
                        }, null)
                        fun text(id: Int, value: String) { root.findViewById<TextView>(id).text = value }
                        val periodLabel = activity.getString(R.string.diary_period_dates, DiaryDates.display(from), DiaryDates.display(to))
                        if (screen == "activity-overview") {
                            text(R.id.myWeightEdit, "100"); text(R.id.viewTargetWeight, "75.5 кг"); text(R.id.myIMT, "25.0")
                            text(R.id.bmiCategory, activity.getString(R.string.bmi_overweight)); root.findViewById<View>(R.id.bmiCategory).visibility = View.VISIBLE
                            text(R.id.ViewTotalCalory, "340"); text(R.id.activityDateRange, periodLabel)
                            for ((id, labels) in listOf(R.id.activityParameterEnum to listOf(R.string.activity_chart_mode, R.string.activity_chart_weight),
                                R.id.timeForGraphic to listOf(R.string.diary_day, R.string.diary_week, R.string.diary_month, R.string.diary_custom_period))) {
                                root.findViewById<Spinner>(id).adapter = ArrayAdapter(activity, android.R.layout.simple_spinner_item, labels.map { activity.getString(it) })
                            }
                            root.findViewById<Spinner>(R.id.timeForGraphic).setSelection(3)
                            val details = root.findViewById<TextView>(R.id.activityChartDetails)
                            ActivityChartRenderer(activity, root.findViewById(R.id.barChart), root.findViewById(R.id.weightLineChart)) {
                                details.visibility = if (it == null) View.GONE else View.VISIBLE; details.text = it
                            }.render(chart(false), 0, period.range(), false, false)
                        } else {
                            val isWeight = screen == "weight-diary"
                            text(if (isWeight) R.id.diaryDateRange else R.id.activityDiaryPeriod, periodLabel)
                            root.findViewById<View>(if (isWeight) R.id.exportWeightPdf else R.id.exportActivityPdf).isEnabled = true
                            val list = root.findViewById<RecyclerView>(if (isWeight) R.id.weightDiaryRecyclerView else R.id.activityDiaryList)
                            list.layoutManager = LinearLayoutManager(activity)
                            list.adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
                                override fun getItemCount() = 30
                                override fun onCreateViewHolder(parent: android.view.ViewGroup, type: Int) = object : RecyclerView.ViewHolder(activity.layoutInflater.inflate(if (isWeight) R.layout.item_weight_diary else R.layout.item_activity_diary, parent, false)) {}
                                override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
                                    fun value(id: Int, text: String) { holder.itemView.findViewById<TextView>(id).text = text }
                                    if (isWeight) {
                                        value(R.id.weightDiaryTime, "13:00"); value(R.id.weightDiaryDate, "18.12.2026")
                                        value(R.id.weightDiaryValue, com.example.myhealth.validation.DecimalInput.format(70 + (position + 1) / 10.0))
                                    } else {
                                        value(R.id.activityEntryName, "Упражнение ${position + 1} с длинным названием и уточнением нагрузки")
                                        value(R.id.activityEntryTime, "18.12.2026 00:${"%02d".format(position + 1)}")
                                        value(R.id.activityEntryDuration, activity.getString(R.string.activity_diary_duration, "30"))
                                        value(R.id.activityEntryCalories, activity.getString(R.string.activity_diary_kcal, "150"))
                                        value(R.id.activityEntrySource, activity.getString(if (position % 2 == 0) R.string.activity_diary_manual else R.string.activity_diary_watch))
                                    }
                                }
                            }
                            if (isWeight) PagingBar.below(list).render(1, 60, false, false)
                            else text(R.id.activityDiaryStatus, activity.getString(R.string.page_position, 1, 2, 60))
                        }
                        activity.setContentView(root)
                    } else {
                        activity.setContent {
                            MyHealthComposeTheme {
                                when (screen) {
                                    "activity-overview" -> {
                                        var state by remember { mutableStateOf(overview()) }
                                        ActivityOverviewScreen(state, remember { ActivityOverviewPickers() }, { state = state.copy(input = it) }, { saved = true }, {}, {}, {},
                                            { state = state.copy(mode = it, chart = chart(it == 1)) }, {}, { openedPeriod = true }, {}, {}, {})
                                    }
                                    "activity-diary" -> ActivityDiaryScreen(activityState(), false, 0, 0, {}, { next = true }, {}, { openedPeriod = true }, { exported = true }, { deleted = true })
                                    else -> WeightDiaryScreen(weightState(), false, 0, 0, {}, { next = true }, {}, { openedPeriod = true }, { exported = true }, { deleted = true })
                                }
                            }
                        }
                        root = activity.findViewById(android.R.id.content)
                    }
                }
                instrumentation.waitForIdleSync()
                if (!xml) {
                    if (screen == "activity-overview") {
                        compose.onNodeWithTag(ActivityOverviewTags.INPUT).performScrollTo().assertIsDisplayed()
                        compose.onNodeWithTag(ActivityOverviewTags.SAVE).performScrollTo().performClick()
                        compose.onNodeWithTag(ActivityOverviewTags.RANGE).performScrollTo().performClick()
                        compose.onNodeWithTag(ActivityOverviewTags.CHART).performScrollTo().assertIsDisplayed()
                        scenario.onActivity {
                            val bar = it.findViewById<BarChart>(R.id.barChart)
                            assertEquals(2, bar.data.dataSetCount)
                            bar.highlightValue(bar.data.getDataSetByIndex(0).getEntryForIndex(0).x, 0, true)
                        }
                        compose.onNodeWithTag(ActivityOverviewTags.CHART_DETAILS).assertTextContains("100", substring = true)
                        ActivityComposeActions.selectSpinner(compose, scenario, R.id.activityParameterEnum, 1)
                        ActivityComposeActions.scrollChart(compose)
                        compose.waitForIdle()
                        scenario.onActivity { assertEquals(3, it.findViewById<LineChart>(R.id.weightLineChart).data.getDataSetByIndex(0).entryCount) }
                        capture(scenario, root, screen, "$label-weight-chart")
                        ActivityComposeActions.selectSpinner(compose, scenario, R.id.activityParameterEnum, 0)
                        ActivityComposeActions.scrollChart(compose)
                        compose.waitForIdle()
                        compose.runOnIdle { assertTrue(saved); assertTrue(openedPeriod) }
                        compose.onNodeWithTag(ActivityOverviewTags.CONTENT).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, -1_000_000f) }
                    } else {
                        val kind = if (screen == "weight-diary") "weight" else "activity"
                        compose.onNodeWithTag(MeasurementDiaryTags.period(kind)).scrollIfNeeded().assertIsDisplayed().performClick()
                        compose.onNodeWithTag(MeasurementDiaryTags.export(kind)).scrollIfNeeded().assertIsDisplayed().performClick()
                        val delete = MeasurementDiaryTags.delete(kind, if (kind == "weight") "30" else "watch_30")
                        compose.onNodeWithTag(MeasurementDiaryTags.list(kind)).performScrollToNode(hasTestTag(delete))
                        compose.onNodeWithTag(delete).assertIsDisplayed().performClick()
                        val pinned = compose.onAllNodes(hasTestTag(MeasurementDiaryTags.next(kind)) and !hasAnyAncestor(hasTestTag(MeasurementDiaryTags.list(kind)))).fetchSemanticsNodes().isNotEmpty()
                        if (!pinned) compose.onNodeWithTag(MeasurementDiaryTags.list(kind)).performScrollToNode(hasTestTag(MeasurementDiaryTags.next(kind)))
                        compose.onNodeWithTag(MeasurementDiaryTags.next(kind)).assertIsDisplayed().performClick()
                        compose.runOnIdle { assertTrue(exported); assertTrue(deleted); assertTrue(next); assertTrue(openedPeriod) }
                        compose.onNodeWithTag(MeasurementDiaryTags.list(kind)).performScrollToIndex(0)
                    }
                    compose.waitForIdle()
                }
                capture(scenario, root, screen, "${if (xml) "xml-" else ""}$label")
            }
        } finally { instrumentation.runOnMainSync { AppCompatDelegate.setDefaultNightMode(oldMode) } }
    }
    private fun capture(scenario: ActivityScenario<DiaryTestHostActivity>, root: View, screen: String, label: String) {
        val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        val copied = CompletableFuture<Int>()
        scenario.onActivity {
            val offset = IntArray(2); root.getLocationInWindow(offset)
            PixelCopy.request(it.window, Rect(offset[0], offset[1], offset[0] + root.width, offset[1] + root.height), bitmap, { result -> copied.complete(result) }, Handler(Looper.getMainLooper()))
        }
        assertEquals(PixelCopy.SUCCESS, copied.get(10, TimeUnit.SECONDS).toInt())
        val dir = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "compose-$screen-review").apply { mkdirs() }
        File(dir, "$label.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }; bitmap.recycle()
    }
}
