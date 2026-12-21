package com.example.myhealth.ui.heart

import android.widget.Toast
import android.os.Bundle
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.myhealth.ui.compose.MyHealthComposeTheme
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.util.Pair
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.navigation.fragment.NavHostFragment
import com.example.myhealth.R
import com.example.myhealth.time.DayChangeObserver
import com.example.myhealth.ui.activity.ActivityDiaryViewModel.Period
import com.example.myhealth.ui.diary.DiaryDates
import com.example.myhealth.ui.diary.PreferencesCatalogSession
import com.example.myhealth.ui.export.DiaryNavigation
import com.google.android.material.datepicker.MaterialDatePicker
import kotlinx.coroutines.launch

class HeartFragment : Fragment() {
    private lateinit var model: HeartViewModel
    private val pickers = HeartPickers()
    private var hadView = false
    private var resumed = false
    private var refreshedOnReturn = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        model = ViewModelProvider(this, object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
                @Suppress("UNCHECKED_CAST")
                return HeartViewModel(extras.createSavedStateHandle(),
                    PreferencesCatalogSession(requireContext().getSharedPreferences("MyHealthPrefs", 0)), HeartOverviewRepository()) as T
            }
        })[HeartViewModel::class.java]
    }
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                MyHealthComposeTheme {
                    val state = model.state.collectAsStateWithLifecycle().value
                    HeartOverviewScreen(state, pickers,
                        onEdit = { field, value ->
                            if (model.navigation(state.sessionId) != null) {
                                val current = model.state.value
                                model.edit(if (field == HeartInput.PULSE) value else current.pulse,
                                    if (field == HeartInput.SYSTOLIC) value else current.systolic,
                                    if (field == HeartInput.DIASTOLIC) value else current.diastolic, current.arm)
                            }
                        }, onArm = { arm ->
                            if (model.navigation(state.sessionId) != null) {
                                val current = model.state.value
                                model.edit(current.pulse, current.systolic, current.diastolic, arm)
                            }
                        },
                        onSave = { if (model.navigation(state.sessionId) != null) model.save() },
                        onWatch = model::setWatch, onMetric = model::setMetric,
                        onPreset = { if (it == 3) showPicker(state.sessionId) else model.selectPreset(it) },
                        onRange = { showPicker(state.sessionId) }, onRetry = model::retryChart,
                        onDiary = {
                            val period = model.navigation(state.sessionId)
                            if (period != null) NavHostFragment.findNavController(this@HeartFragment).navigate(R.id.fragment_heart_diary,
                                Bundle().apply { putBundle(DiaryNavigation.RANGE, bundle(period)) })
                        }, onConnection = {
                            startActivity(android.content.Intent(requireContext(), com.example.myhealth.health.HealthConnectActivity::class.java))
                        })
                }
            }
        }
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        if (hadView) { model.retryChart(); refreshedOnReturn = true }
        hadView = true
        model.setWidth((resources.displayMetrics.widthPixels / resources.displayMetrics.density).toInt() - 120)
        DayChangeObserver.bind(this) { model.calendarChanged() }
        @Suppress("UNCHECKED_CAST")
        (childFragmentManager.findFragmentByTag(PICKER) as? MaterialDatePicker<Pair<Long, Long>>)?.let(::attachPicker)
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.checkSession()
                model.state.collect { state ->
                    if (model.takeSuccessNotice()) Toast.makeText(requireContext(), R.string.heart_saved, Toast.LENGTH_SHORT).show()
                    val picker = childFragmentManager.findFragmentByTag(PICKER) as? MaterialDatePicker<*>
                    if (picker != null && picker.arguments?.getString("heartSession") != state.sessionId) picker.dismiss()
                }
            }
        }
    }
    private fun bundle(period: Period) = Bundle().apply {
        putString("from", period.from.toString()); putString("to", period.to.toString()); putString("zone", period.zone.id)
        putInt("preset", period.preset); putBoolean("followToday", period.followsToday)
    }
    private fun showPicker(account: String?) {
        if (model.navigation(account) == null || childFragmentManager.findFragmentByTag(PICKER) != null) return
        val range = model.state.value.period
        val picker = MaterialDatePicker.Builder.dateRangePicker().setTitleText(R.string.chart_choose_period)
            .setSelection(Pair(DiaryDates.pickerValue(range.from), DiaryDates.pickerValue(range.to))).build()
        picker.arguments?.putString("heartSession", account)
        attachPicker(picker); picker.show(childFragmentManager, PICKER)
    }
    private fun attachPicker(picker: MaterialDatePicker<Pair<Long, Long>>) {
        val owner = picker.arguments?.getString("heartSession")
        picker.clearOnPositiveButtonClickListeners(); picker.clearOnDismissListeners()
        picker.addOnPositiveButtonClickListener { value ->
            val from = value.first; val to = value.second
            if (from != null && to != null) model.selectRange(DiaryDates.fromPicker(from), DiaryDates.fromPicker(to), owner)
        }
        picker.addOnDismissListener { pickers.resetPeriod(model.state.value.period.preset) }
    }
    override fun onResume() {
        super.onResume()
        if (resumed && !refreshedOnReturn) model.retryChart()
        resumed = true; refreshedOnReturn = false
    }
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBundle("heart_chart_range", bundle(model.state.value.period))
    }
    override fun onDestroyView() {
        pickers.release()
        super.onDestroyView()
    }
    companion object { private const val PICKER = "chart-date-range" }
}
