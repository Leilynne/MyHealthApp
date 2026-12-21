package com.example.myhealth.ui.activity

import android.widget.Toast
import android.os.Bundle
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.myhealth.ui.compose.MyHealthComposeTheme
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.core.util.Pair
import androidx.navigation.fragment.NavHostFragment
import com.example.myhealth.R
import com.example.myhealth.time.DayChangeObserver
import com.example.myhealth.ui.diary.DiaryDates
import com.example.myhealth.ui.diary.PreferencesCatalogSession
import com.example.myhealth.ui.export.DiaryNavigation
import com.google.android.material.datepicker.MaterialDatePicker
import kotlinx.coroutines.launch

class ActivityFragment : Fragment() {
    private lateinit var model: ActivityOverviewViewModel
    private val pickers = ActivityOverviewPickers()
    private var hadView = false
    private var resumed = false
    private var refreshedOnReturn = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        model = ViewModelProvider(this, object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
                @Suppress("UNCHECKED_CAST")
                return ActivityOverviewViewModel(extras.createSavedStateHandle(),
                    PreferencesCatalogSession(requireContext().getSharedPreferences("MyHealthPrefs", 0)), ActivityOverviewRepository()) as T
            }
        })[ActivityOverviewViewModel::class.java]
    }
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                MyHealthComposeTheme {
                    val state = model.state.collectAsStateWithLifecycle().value
                    ActivityOverviewScreen(state, pickers, model::edit, model::saveWeight,
                        model::retryProfile, model::retryEnergy, model::retryChart,
                        onMode = { if (model.navigation(state.sessionId) != null) model.setMode(it) },
                        onPreset = {
                            if (model.navigation(state.sessionId) != null) {
                                if (it == 3) showPicker(state.sessionId) else model.selectPreset(it)
                            }
                        }, onRange = { showPicker(state.sessionId) },
                        onWeightDiary = { navigate(R.id.fragment_weight_diary, true, state.sessionId) },
                        onActivityDiary = { navigate(R.id.fragment_activity_diary, true, state.sessionId) },
                        onAddExercise = { navigate(R.id.addExerciseDiaryFragment, false, state.sessionId) })
                }
            }
        }
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        if (hadView) { model.refresh(); refreshedOnReturn = true }
        hadView = true
        DayChangeObserver.bind(this) { model.calendarChanged() }
        @Suppress("UNCHECKED_CAST")
        (childFragmentManager.findFragmentByTag(PICKER) as? MaterialDatePicker<Pair<Long, Long>>)?.let(::attachPicker)
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.checkSession()
                model.state.collect(::observeState)
            }
        }
    }
    private fun navigate(id: Int, dates: Boolean, account: String?) {
        val period = model.navigation(account) ?: return
        val args = Bundle()
        if (dates) args.putBundle(DiaryNavigation.RANGE, periodBundle(period))
        NavHostFragment.findNavController(this).navigate(id, args)
    }
    private fun periodBundle(period: ActivityDiaryViewModel.Period) = Bundle().apply {
        putString("from", period.from.toString()); putString("to", period.to.toString()); putString("zone", period.zone.id)
        putInt("preset", period.preset); putBoolean("followToday", period.followsToday)
    }
    private fun showPicker(account: String?) {
        if (model.navigation(account) == null || childFragmentManager.findFragmentByTag(PICKER) != null) return
        val range = model.state.value.period
        val picker = MaterialDatePicker.Builder.dateRangePicker().setTitleText(R.string.chart_choose_period)
            .setSelection(Pair(DiaryDates.pickerValue(range.from), DiaryDates.pickerValue(range.to))).build()
        picker.arguments?.putString("overviewSession", account)
        attachPicker(picker); picker.show(childFragmentManager, PICKER)
    }
    private fun attachPicker(picker: MaterialDatePicker<Pair<Long, Long>>) {
        val owner = picker.arguments?.getString("overviewSession")
        picker.clearOnPositiveButtonClickListeners(); picker.clearOnDismissListeners()
        picker.addOnPositiveButtonClickListener { value ->
            val from = value.first; val to = value.second
            if (from != null && to != null) model.selectRange(DiaryDates.fromPicker(from), DiaryDates.fromPicker(to), owner)
        }
        picker.addOnDismissListener { pickers.resetPeriod(model.state.value.period.preset) }
    }
    private fun observeState(state: ActivityOverviewViewModel.UiState) {
        if (model.takeSuccessNotice()) Toast.makeText(requireContext(), R.string.weight_saved, Toast.LENGTH_SHORT).show()
        val picker = childFragmentManager.findFragmentByTag(PICKER) as? MaterialDatePicker<*>
        if (picker != null && picker.arguments?.getString("overviewSession") != state.sessionId) picker.dismiss()
    }
    override fun onResume() {
        super.onResume()
        if (resumed && !refreshedOnReturn) model.refresh()
        resumed = true; refreshedOnReturn = false
    }
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("chart_mode", model.state.value.mode)
        outState.putBundle("chart_range", periodBundle(model.state.value.period))
    }
    override fun onDestroyView() {
        pickers.release()
        super.onDestroyView()
    }
    companion object { private const val PICKER = "chart-date-range" }
}
