package com.example.myhealth.ui.activity

import android.net.Uri
import android.os.Bundle
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.myhealth.ui.compose.MyHealthComposeTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.util.Pair
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.CreationExtras
import com.example.myhealth.R
import com.example.myhealth.time.ApiDateTime
import com.example.myhealth.ui.activity.ActivityDiaryViewModel.Period
import com.example.myhealth.time.DayChangeObserver
import com.example.myhealth.ui.diary.DiaryDates
import com.example.myhealth.ui.diary.PreferencesCatalogSession
import com.example.myhealth.ui.export.DiaryPdfExportModel
import com.example.myhealth.ui.export.DiaryNavigation
import com.example.myhealth.validation.DecimalInput
import com.google.android.material.datepicker.MaterialDatePicker
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.launch

class WeightDiaryFragment : Fragment() {
    private lateinit var model: WeightDiaryViewModel
    private var exportState by mutableStateOf<DiaryPdfExportModel.State?>(null)
    private lateinit var pdf: DiaryPdfExportModel
    private var pendingRange: Bundle? = null
    private var dialog: AlertDialog? = null
    private var dialogTarget: WeightDiaryViewModel.DeleteTarget? = null
    private val createPdf = registerForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri -> chosen(uri) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        model = ViewModelProvider(this, object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
                val initial = arguments?.getBundle(DiaryNavigation.RANGE)?.let { dates -> runCatching {
                    Period(LocalDate.parse(dates.getString("from")), LocalDate.parse(dates.getString("to")),
                        ZoneId.systemDefault(), dates.getInt("preset", 3), dates.getBoolean("followToday", false))
                }.getOrNull() }
                @Suppress("UNCHECKED_CAST")
                return WeightDiaryViewModel(extras.createSavedStateHandle(),
                    PreferencesCatalogSession(requireContext().getSharedPreferences("MyHealthPrefs", 0)),
                    WeightDiaryRepository(), initial) as T
            }
        })[WeightDiaryViewModel::class.java]
        pdf = ViewModelProvider(this)[DiaryPdfExportModel::class.java]
        pendingRange = savedInstanceState?.getBundle(PENDING)
        savedInstanceState?.getBundle(JOB)?.let { job ->
            if (model.checkSession() && job.getBundle("range")?.getString("session") == model.state.value.sessionId) pdf.restoreJob(job)
        }
    }
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                MyHealthComposeTheme {
                    val state = model.state.collectAsStateWithLifecycle().value
                    WeightDiaryScreen(state, exportState?.busy == true, exportState?.loaded ?: 0, exportState?.total ?: 0,
                        model::previous, model::next, model::retry,
                        onPeriod = { showPeriod(state.sessionId, state.revision) },
                        onExport = { export(state.sessionId, state.revision) },
                        onDelete = { id -> model.deleteTarget(id, state.sessionId, state.revision)?.let(::confirmDelete) })
                }
            }
        }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        DayChangeObserver.bind(this) { model.calendarChanged() }
        @Suppress("UNCHECKED_CAST")
        (childFragmentManager.findFragmentByTag(PICKER) as? MaterialDatePicker<Pair<Long, Long>>)?.let(::attachPicker)
        pdf.state().observe(viewLifecycleOwner) { state ->
            exportState = state
            if (state.message != 0) {
                Toast.makeText(requireContext(), state.message, Toast.LENGTH_LONG).show()
                pdf.consumeMessage()
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.checkSession()
                model.state.collect(::observeState)
            }
        }
    }
    private fun export(account: String?, revision: Long) {
        if (!pdf.busy()) model.exportSnapshot(account, revision)?.let { snapshot ->
            pendingRange = bundle(snapshot.period).apply { putString("session", snapshot.session) }
            createPdf.launch("WeightDiary-${snapshot.period.from}-${snapshot.period.to}.pdf")
        }
    }
    private fun bundle(period: Period) = Bundle().apply {
        putString("from", period.from.toString()); putString("to", period.to.toString()); putString("zone", period.zone.id)
        putInt("preset", period.preset); putBoolean("followToday", period.followsToday)
        putString("datetimeFrom", period.range().datetimeFrom()); putString("datetimeTo", period.range().datetimeTo())
    }
    private fun chosen(uri: Uri?) {
        val range = pendingRange
        pendingRange = null
        if (uri != null && range != null && model.checkSession() && range.getString("session") == model.state.value.sessionId) {
            pdf.start("weight", uri, range)
        }
    }
    private fun showPeriod(account: String?, revision: Long) {
        if (!model.checkSession() || account != model.state.value.sessionId || revision != model.state.value.revision || !model.state.value.controlsEnabled || pdf.busy() ||
            childFragmentManager.findFragmentByTag(PICKER) != null) return
        val period = model.state.value.period
        val picker = MaterialDatePicker.Builder.dateRangePicker().setTitleText(R.string.diary_choose_period)
            .setSelection(Pair(DiaryDates.pickerValue(period.from), DiaryDates.pickerValue(period.to))).build()
        picker.arguments?.putString("weightPickerSession", account)
        attachPicker(picker); picker.show(childFragmentManager, PICKER)
    }
    private fun attachPicker(picker: MaterialDatePicker<Pair<Long, Long>>) {
        val owner = picker.arguments?.getString("weightPickerSession")
        picker.clearOnPositiveButtonClickListeners()
        picker.addOnPositiveButtonClickListener { value ->
            val from = value.first; val to = value.second
            if (from != null && to != null) model.selectRange(DiaryDates.fromPicker(from), DiaryDates.fromPicker(to), owner)
        }
    }
    private fun confirmDelete(target: WeightDiaryViewModel.DeleteTarget) {
        dialog?.dismiss()
        dialogTarget = target
        val item = model.state.value.items.find { it.id == target.id } ?: return
        val label = ApiDateTime.format(item.datetime, "dd.MM.yyyy HH:mm", model.state.value.period.zone) + " · " + DecimalInput.format(item.weight) + " кг"
        dialog = MaterialAlertDialogBuilder(requireContext()).setTitle(R.string.diary_delete_entry_title)
            .setMessage(getString(R.string.measurement_delete_confirm, label))
            .setNegativeButton(R.string.diary_cancel, null)
            .setPositiveButton(R.string.diary_delete) { _, _ -> model.delete(target) }.show().also { current ->
                current.setOnDismissListener { if (dialog === current) { dialog = null; dialogTarget = null } }
            }
    }
    private fun observeState(state: WeightDiaryViewModel.UiState) {
        dialogTarget?.let { if (it.session != state.sessionId || it.revision != state.revision) dialog?.dismiss() }
        val picker = childFragmentManager.findFragmentByTag(PICKER) as? MaterialDatePicker<*>
        if (picker != null && picker.arguments?.getString("weightPickerSession") != state.sessionId) picker.dismiss()
        if (pendingRange?.getString("session") != state.sessionId) pendingRange = null
    }
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBundle(DiaryNavigation.RANGE, bundle(model.state.value.period))
        pendingRange?.let { outState.putBundle(PENDING, it) }
        pdf.saveJob()?.let { outState.putBundle(JOB, it) }
    }
    override fun onDestroyView() {
        dialog?.dismiss()
        exportState = null
        super.onDestroyView()
    }
    companion object {
        private const val PICKER = "diary-export-period"
        private const val PENDING = "pdf_pending_range"
        private const val JOB = "pdf_export_job"
    }
}
