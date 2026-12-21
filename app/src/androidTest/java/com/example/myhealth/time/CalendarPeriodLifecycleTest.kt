package com.example.myhealth.time

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.Spinner
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.myhealth.ui.charts.ChartPeriodControl
import com.example.myhealth.testing.DiaryTestHostActivity
import com.google.android.material.button.MaterialButton
import java.time.LocalDate
import java.time.ZoneId
import java.util.TimeZone
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CalendarPeriodLifecycleTest {
    class Probe : Fragment() {
        lateinit var control: ChartPeriodControl
        lateinit var spinner: Spinner
        var reloads = 0
        override fun onCreateView(inflater: LayoutInflater, parent: ViewGroup?, state: Bundle?): View {
            val layout = LinearLayout(requireContext())
            spinner = Spinner(requireContext())
            val button = MaterialButton(requireContext())
            layout.addView(spinner); layout.addView(button)
            control = ChartPeriodControl(this, spinner, button, state?.getBundle("range") ?: seed) { reloads++ }
            return layout
        }
        override fun onViewCreated(view: View, state: Bundle?) { control.reconnectPicker() }
        override fun onSaveInstanceState(out: Bundle) { super.onSaveInstanceState(out); out.putBundle("range", control.save()) }
    }
    private fun seed(day: LocalDate, follow: Boolean) {
        seed = Bundle().apply {
            putString("from", day.toString()); putString("to", day.toString())
            putInt("preset", 0); putBoolean("followToday", follow)
        }
    }
    private fun launch(): ActivityScenario<DiaryTestHostActivity> {
        val scenario = ActivityScenario.launch(DiaryTestHostActivity::class.java)
        scenario.onActivity { activity ->
            (activity.findViewById<View>(android.R.id.content) as ViewGroup).removeAllViews()
            activity.supportFragmentManager.beginTransaction().replace(android.R.id.content, Probe()).commitNow()
        }
        return scenario
    }
    @Test fun resumedViewRequeriesChangedZoneAndRestorationPreservesHistoricalDate() {
        val original = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Yekaterinburg"))
            val day = LocalDate.of(2024, 3, 31)
            seed(day, false)
            launch().use { scenario ->
                scenario.onActivity { activity ->
                    val probe = activity.supportFragmentManager.findFragmentById(android.R.id.content) as Probe
                    assertEquals(day, probe.control.range().to)
                    probe.spinner.setSelection(2)
                }
                scenario.moveToState(Lifecycle.State.STARTED)
                TimeZone.setDefault(TimeZone.getTimeZone("America/Los_Angeles"))
                scenario.moveToState(Lifecycle.State.RESUMED)
                scenario.onActivity { activity ->
                    val probe = activity.supportFragmentManager.findFragmentById(android.R.id.content) as Probe
                    assertEquals(day, probe.control.range().to)
                    assertEquals(day.withDayOfMonth(1), probe.control.range().from)
                    assertEquals(ZoneId.of("America/Los_Angeles"), probe.control.range().zone)
                    assertTrue(probe.reloads > 0)
                }
                scenario.recreate()
                scenario.onActivity { activity ->
                    val probe = activity.supportFragmentManager.findFragmentById(android.R.id.content) as Probe
                    assertEquals(day, probe.control.range().to)
                    assertFalse(probe.control.save().getBoolean("followToday"))
                }
            }
        } finally { seed = null; TimeZone.setDefault(original) }
    }
    @Test fun restoredTodayAdvancesToCurrentDate() {
        seed(LocalDate.now().minusDays(1), true)
        try {
            launch().use { scenario ->
                scenario.onActivity { activity ->
                    val probe = activity.supportFragmentManager.findFragmentById(android.R.id.content) as Probe
                    assertEquals(LocalDate.now(), probe.control.range().to)
                    assertTrue(probe.control.save().getBoolean("followToday"))
                }
            }
        } finally { seed = null }
    }
    companion object { private var seed: Bundle? = null }
}
