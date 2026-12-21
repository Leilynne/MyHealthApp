package com.example.myhealth.ui.heart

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
import com.example.myhealth.R
import com.example.myhealth.HeartComposeActions
import com.example.myhealth.scrollIfNeeded
import com.example.myhealth.testing.DiaryTestHostActivity
import com.example.myhealth.ui.activity.ActivityDiaryViewModel.Period
import com.example.myhealth.ui.activity.MeasurementDiaryTags as D
import com.example.myhealth.ui.compose.MyHealthComposeTheme
import com.example.myhealth.ui.paging.PagingBar
import com.example.myhealth.ui.diary.DiaryDates
import com.example.myhealth.health.WatchHeartSummary
import com.example.myhealth.health.WatchHeartPoint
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

/** Fixture-only comparison of the two Compose screens with their original XML. */
class HeartLayoutTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val from = LocalDate.of(2026, 12, 18)
    private val to = from.plusDays(2)
    private val period = Period(from, to, ZoneId.of("Asia/Yekaterinburg"))
    private val measurements get() = (1..3).map { HeartDiarySource.Item(it, if (it == 2) "right" else "left", 72, 120, 80, "${from.plusDays(it-1L)}T08:00:00Z") }
    private fun watch(): HeartOverviewSource.Chart.Watch {
        val start = from.atStartOfDay(period.zone).toInstant().toEpochMilli()
        val end = to.plusDays(1).atStartOfDay(period.zone).toInstant().toEpochMilli()
        val bucket = 43_200_000L
        val points = listOf(0, 1, 3).map { index -> val a = start + index * bucket
            WatchHeartPoint(a, a + bucket, 60, 90, 72.0 + index, 2, a + 3_600_000, a + 39_600_000)
        }
        return HeartOverviewSource.Chart.Watch(WatchHeartSummary(start, end, bucket, "com.fitbit.FitbitMobile", 6, points.last().lastSampleMs, points))
    }
    private fun overview() = HeartViewModel.UiState("fixture", period, pulse = "72", systolic = "120", diastolic = "80", chart = HeartOverviewSource.Chart.Manual(measurements))
    private fun diary() = HeartDiaryViewModel.UiState(period, "fixture", total = 60, items = (1..30).map { HeartDiarySource.Item(it, "left", 72, 120, 80, "${from}T08:00:00Z") })
    @Test fun controlsFitCurrentWindowAndTheme() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val args = InstrumentationRegistry.getArguments()
        val screen = args.getString("screen") ?: "heart-overview"
        val xml = args.getString("heartXml") == "true"
        val label = args.getString("catalogCase") ?: "default"
        val oldMode = AppCompatDelegate.getDefaultNightMode()
        instrumentation.runOnMainSync { AppCompatDelegate.setDefaultNightMode(if (args.getString("catalogDark") == "true") AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO) }
        try {
            ActivityScenario.launch(DiaryTestHostActivity::class.java).use { scenario ->
                lateinit var root: View
                var saved = false; var opened = false; var connected = false; var deleted = false; var next = false; var exported = false
                lateinit var reset: () -> Unit
                scenario.onActivity { activity ->
                    activity.supportActionBar?.hide()
                    if (xml) {
                        root = activity.layoutInflater.inflate(if (screen == "heart-overview") R.layout.fragment_heart else R.layout.fragment_heart_diary, null)
                        fun text(id: Int, value: String) { root.findViewById<TextView>(id).text = value }
                        val periodLabel = activity.getString(R.string.diary_period_dates, DiaryDates.display(from), DiaryDates.display(to))
                        if (screen == "heart-overview") {
                            text(R.id.hearbeat,"72");text(R.id.systola,"120");text(R.id.dyastola,"80");text(R.id.heartDateRange,periodLabel)
                            for ((id, labels) in listOf(R.id.armEnum to listOf(R.string.heart_pdf_left_arm,R.string.heart_pdf_right_arm),
                                R.id.heartChartMode to listOf(R.string.watch_heart_manual,R.string.watch_heart_watch), R.id.heartParameterEnum to listOf(R.string.ui_heart_pressure_metric,R.string.ui_heart_pulse_metric),
                                R.id.dayWeekMonthEnum to listOf(R.string.diary_day,R.string.diary_week,R.string.diary_month,R.string.diary_custom_period))) {
                                root.findViewById<Spinner>(id).adapter = ArrayAdapter(activity,android.R.layout.simple_spinner_item,labels.map { activity.getString(it) })
                            }
                            root.findViewById<Spinner>(R.id.dayWeekMonthEnum).setSelection(3)
                            val details = root.findViewById<TextView>(R.id.heartChartDetails)
                            HeartChartRenderer(activity,root.findViewById(R.id.heartChart)) { details.text=it; details.visibility=if(it==null)View.GONE else View.VISIBLE }
                                .draw(measurements.map { row -> HeartParameterDto().apply { id=row.id;arm=row.arm;heartbeat=row.heartbeat;systola=row.systola;diastola=row.diastola;datetime=row.datetime } },true,period.range())
                        } else {
                            text(R.id.diaryDateRange,periodLabel)
                            val list=root.findViewById<RecyclerView>(R.id.heartDiaryRecyclerView);list.layoutManager=LinearLayoutManager(activity)
                            list.adapter=object:RecyclerView.Adapter<RecyclerView.ViewHolder>() {
                                override fun getItemCount()=30
                                override fun onCreateViewHolder(parent:android.view.ViewGroup,type:Int)=object:RecyclerView.ViewHolder(activity.layoutInflater.inflate(R.layout.item_heart_parameter,parent,false)){}
                                override fun onBindViewHolder(holder:RecyclerView.ViewHolder,position:Int) {
                                    for((id,value)in listOf(R.id.timeText to "13:00",R.id.dateText to "18.12.2026",R.id.systolaText to "120",R.id.dyastolaText to "80",R.id.heartbeatText to "72")) holder.itemView.findViewById<TextView>(id).text=value
                                }
                            }
                            PagingBar.below(list).render(1,60,false,false)
                        }
                        activity.setContentView(root)
                    } else {
                        activity.setContent {
                            MyHealthComposeTheme {
                                if(screen=="heart-overview") {
                                    var state by remember { mutableStateOf(overview()) }
                                    reset={state=overview()}
                                    HeartOverviewScreen(state,remember{HeartPickers()},
                                        onEdit={field,value -> state=when(field){HeartInput.PULSE->state.copy(pulse=value);HeartInput.SYSTOLIC->state.copy(systolic=value);HeartInput.DIASTOLIC->state.copy(diastolic=value)}},
                                        onArm={state=state.copy(arm=it,showWarnings=false)},onSave={saved=true;state=state.copy(showWarnings=true)},
                                        onWatch={state=state.copy(watch=it,chart=if(it)watch()else HeartOverviewSource.Chart.Manual(measurements))},
                                        onMetric={state=state.copy(metric=it)},onPreset={},onRange={opened=true},onRetry={},onDiary={},onConnection={connected=true})
                                } else HeartDiaryScreen(diary(),false,0,0,{}, {next=true}, {}, {opened=true}, {exported=true}, {deleted=true})
                            }
                        }
                        root=activity.findViewById(android.R.id.content)
                    }
                }
                instrumentation.waitForIdleSync()
                if(!xml) {
                    if(screen=="heart-overview") {
                        compose.onNodeWithTag(HeartTags.PULSE).performScrollTo().assertIsDisplayed()
                        compose.onNodeWithTag(HeartTags.SYSTOLIC).performScrollTo().assertIsDisplayed()
                        compose.onNodeWithTag(HeartTags.DIASTOLIC).performScrollTo().assertIsDisplayed()
                        HeartComposeActions.click(compose,R.id.buttonAddHeart)
                        HeartComposeActions.click(compose,R.id.heartDateRange)
                        HeartComposeActions.scrollChart(compose)
                        scenario.onActivity { val chart=it.findViewById<BarChart>(R.id.heartChart);assertEquals(4,chart.data.dataSetCount);chart.highlightValue(chart.data.getDataSetByIndex(0).getEntryForIndex(0).x,0,true) }
                        assertTrue(HeartComposeActions.text(compose,R.id.heartChartDetails).contains("120/80"))
                        HeartComposeActions.spinner(compose,scenario,R.id.heartParameterEnum,1);HeartComposeActions.scrollChart(compose)
                        scenario.onActivity { assertEquals(1,it.findViewById<BarChart>(R.id.heartChart).data.dataSetCount) }
                        capture(scenario,root,screen,"$label-manual-chart")
                        HeartComposeActions.spinner(compose,scenario,R.id.heartChartMode,1);HeartComposeActions.scrollChart(compose)
                        scenario.onActivity { val chart=it.findViewById<LineChart>(R.id.watchHeartChart);assertEquals(2,chart.data.dataSetCount);chart.highlightValue(chart.data.getDataSetByIndex(0).getEntryForIndex(0).x,0,true) }
                        assertTrue(HeartComposeActions.text(compose,R.id.heartChartDetails).contains("72"))
                        capture(scenario,root,screen,"$label-watch-chart")
                        HeartComposeActions.click(compose,R.id.watchHeartConnection)
                        HeartComposeActions.input(compose,R.id.hearbeat,"91");HeartComposeActions.input(compose,R.id.systola,"131");HeartComposeActions.input(compose,R.id.dyastola,"49")
                        HeartComposeActions.click(compose,R.id.buttonAddHeart)
                        assertTrue(HeartComposeActions.error(compose));assertTrue(HeartComposeActions.exists(compose,R.id.pressureWarning))
                        compose.onNodeWithTag(HeartTags.CONTENT).performSemanticsAction(SemanticsActions.ScrollBy){it(0f,-1_000_000f)}
                        compose.waitForIdle();capture(scenario,root,screen,"$label-warnings")
                        compose.runOnIdle { assertTrue(saved);assertTrue(opened);assertTrue(connected);reset() }
                        compose.waitForIdle()
                        compose.onNodeWithTag(HeartTags.CONTENT).performSemanticsAction(SemanticsActions.ScrollBy){it(0f,-1_000_000f)}
                    } else {
                        compose.onNodeWithTag(D.period("heart")).scrollIfNeeded().assertIsDisplayed().performClick()
                        compose.onNodeWithTag(D.export("heart")).scrollIfNeeded().assertIsDisplayed().performClick()
                        HeartComposeActions.delete(compose,30)
                        val pinned=compose.onAllNodes(hasTestTag(D.next("heart")) and !hasAnyAncestor(hasTestTag(D.list("heart")))).fetchSemanticsNodes().isNotEmpty()
                        if(!pinned)compose.onNodeWithTag(D.list("heart")).performScrollToNode(hasTestTag(D.next("heart")))
                        compose.onNodeWithTag(D.next("heart")).assertIsDisplayed().performClick()
                        compose.runOnIdle { assertTrue(opened);assertTrue(exported);assertTrue(deleted);assertTrue(next) }
                        compose.onNodeWithTag(D.list("heart")).performScrollToIndex(0)
                    }
                    compose.waitForIdle()
                }
                capture(scenario,root,screen,"${if(xml)"xml-"else""}$label")
            }
        } finally { instrumentation.runOnMainSync {AppCompatDelegate.setDefaultNightMode(oldMode)} }
    }
    private fun capture(scenario:ActivityScenario<DiaryTestHostActivity>,root:View,screen:String,label:String) {
        val bitmap=Bitmap.createBitmap(root.width,root.height,Bitmap.Config.ARGB_8888);val copied=CompletableFuture<Int>()
        scenario.onActivity { val offset=IntArray(2);root.getLocationInWindow(offset);PixelCopy.request(it.window,Rect(offset[0],offset[1],offset[0]+root.width,offset[1]+root.height),bitmap,{value->copied.complete(value)},Handler(Looper.getMainLooper())) }
        assertEquals(PixelCopy.SUCCESS,copied.get(10,TimeUnit.SECONDS).toInt())
        val dir=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"compose-$screen-review").apply{mkdirs()}
        File(dir,"$label.png").outputStream().use{bitmap.compress(Bitmap.CompressFormat.PNG,100,it)};bitmap.recycle()
    }
}
