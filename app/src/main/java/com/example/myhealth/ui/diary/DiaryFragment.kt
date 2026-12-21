package com.example.myhealth.ui.diary

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.util.Pair
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.myhealth.ui.compose.MyHealthComposeTheme
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.CreationExtras
import com.example.myhealth.R
import com.example.myhealth.time.DayChangeObserver
import com.google.android.material.datepicker.MaterialDatePicker
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

class DiaryFragment : Fragment() {
    private lateinit var model: DiaryViewModel
    private var deleteDialog: AlertDialog? = null
    private var renderedSession: String? = null
    private val addMeal = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        model.added(it.resultCode == Activity.RESULT_OK)
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        model = ViewModelProvider(this, object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
                @Suppress("UNCHECKED_CAST")
                return DiaryViewModel(extras.createSavedStateHandle(),
                    PreferencesCatalogSession(requireContext().getSharedPreferences("MyHealthPrefs", 0)), FoodDiaryRepository()) as T
            }
        })[DiaryViewModel::class.java]
    }
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                MyHealthComposeTheme {
                    val state = model.state.collectAsStateWithLifecycle().value
                    FoodDiaryScreen(state,
                        onPrevious = { model.selectDate(model.state.value.date.minusDays(1)) },
                        onNext = { model.selectDate(model.state.value.date.plusDays(1)) },
                        onToday = { model.selectDate(model.state.value.today) },
                        onDate = ::showDayPicker, onPreset = model::selectPreset, onRange = ::showRangePicker,
                        onRetry = model::retryEntries, onNutrientsRetry = model::retryNutrients,
                        onAdd = ::openAddMeal, onDelete = { confirmDelete(it, state.sessionId) })
                }
            }
        }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        DayChangeObserver.bind(this) { model.calendarChanged() }
        @Suppress("UNCHECKED_CAST")
        (childFragmentManager.findFragmentByTag(DAY_PICKER) as? MaterialDatePicker<Long>)?.let(::attachDayPicker)
        @Suppress("UNCHECKED_CAST")
        (childFragmentManager.findFragmentByTag(RANGE_PICKER) as? MaterialDatePicker<Pair<Long, Long>>)?.let(::attachRangePicker)
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.checkSession()
                model.state.collect { observeState(it) }
            }
        }
    }
    private fun showDayPicker() {
        if (!model.checkSession() || childFragmentManager.findFragmentByTag(DAY_PICKER) != null) return
        val picker = MaterialDatePicker.Builder.datePicker().setTitleText(R.string.diary_choose_date)
            .setSelection(DiaryDates.pickerValue(model.state.value.date)).build()
        picker.arguments?.putString("diaryPickerSession", model.state.value.sessionId)
        attachDayPicker(picker); picker.show(childFragmentManager, DAY_PICKER)
    }
    private fun attachDayPicker(picker: MaterialDatePicker<Long>) {
        val account = picker.arguments?.getString("diaryPickerSession") ?: model.state.value.sessionId
        if (account != model.state.value.sessionId) { picker.dismiss(); return }
        picker.clearOnPositiveButtonClickListeners()
        picker.addOnPositiveButtonClickListener {
            if (model.checkSession() && account == model.state.value.sessionId) model.selectDate(DiaryDates.fromPicker(it))
        }
    }
    private fun showRangePicker() {
        if (!model.checkSession() || childFragmentManager.findFragmentByTag(RANGE_PICKER) != null) return
        val state = model.state.value
        val picker = MaterialDatePicker.Builder.dateRangePicker().setTitleText(R.string.diary_choose_period)
            .setSelection(Pair(DiaryDates.pickerValue(state.from), DiaryDates.pickerValue(state.to))).build()
        picker.arguments?.putString("diaryPickerSession", model.state.value.sessionId)
        attachRangePicker(picker); picker.show(childFragmentManager, RANGE_PICKER)
    }
    private fun attachRangePicker(picker: MaterialDatePicker<Pair<Long, Long>>) {
        val account = picker.arguments?.getString("diaryPickerSession") ?: model.state.value.sessionId
        if (account != model.state.value.sessionId) { picker.dismiss(); return }
        picker.clearOnPositiveButtonClickListeners(); picker.clearOnDismissListeners()
        picker.addOnPositiveButtonClickListener {
            val from = it.first; val to = it.second
            if (from != null && to != null && model.checkSession() && account == model.state.value.sessionId) {
                model.selectRange(DiaryDates.fromPicker(from), DiaryDates.fromPicker(to))
            }
        }
    }
    private fun openAddMeal(type: String) {
        val date = model.beginAdd() ?: return
        addMeal.launch(Intent(requireContext(), AddMealActivity::class.java)
            .putExtra("meal_type", type).putExtra(DiaryDates.EXTRA_DATE, date.toString()))
    }
    private fun confirmDelete(entry: FoodDiarySource.Entry, account: String?) {
        if (!model.checkSession() || account != model.state.value.sessionId) return
        deleteDialog?.dismiss()
        val dialog = MaterialAlertDialogBuilder(requireContext()).setTitle(R.string.diary_delete_entry_title)
            .setMessage(getString(R.string.diary_delete_entry_message, entry.name, entry.amount, DiaryDates.display(entry.date)))
            .setNegativeButton(R.string.diary_cancel, null)
            .setPositiveButton(R.string.diary_delete) { _, _ -> model.delete(entry.id, account) }.show()
        deleteDialog = dialog
        dialog.setOnDismissListener { if (deleteDialog === dialog) deleteDialog = null }
    }
    private fun observeState(state: DiaryViewModel.UiState) {
        if (renderedSession != null && renderedSession != state.sessionId) {
            deleteDialog?.dismiss()
        }
        listOf(DAY_PICKER, RANGE_PICKER).forEach { tag ->
            val picker = childFragmentManager.findFragmentByTag(tag) as? MaterialDatePicker<*>
            if (picker != null && picker.arguments?.getString("diaryPickerSession") != state.sessionId) picker.dismiss()
        }
        renderedSession = state.sessionId
        state.notice?.let { notice ->
            Toast.makeText(requireContext(), if (notice == DiaryViewModel.Notice.DELETED) R.string.diary_entry_deleted
                else R.string.diary_delete_failed, Toast.LENGTH_SHORT).show()
            model.consumeNotice()
        }
    }
    override fun onDestroyView() {
        deleteDialog?.dismiss()
        super.onDestroyView()
    }
    companion object { private const val DAY_PICKER = "diary-day"; private const val RANGE_PICKER = "diary-range" }
}
