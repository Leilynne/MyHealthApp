package com.example.myhealth.ui.notification

import android.Manifest
import android.app.Dialog
import android.app.NotificationManager
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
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
import com.example.myhealth.network.ApiClient
import com.example.myhealth.ui.diary.PreferencesCatalogSession
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.util.Calendar
import java.util.Locale
import kotlinx.coroutines.launch

class NotificationFragment : Fragment() {
    private lateinit var model: MedicationScheduleViewModel
    private var reminders by mutableStateOf(MedicationReminderUi())
    private val dialogs = mutableListOf<Dialog>()
    private val catalog = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (::model.isInitialized) model.refresh()
    }
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (isAdded && view != null) {
            updateReminderStatus()
            if (granted) offerExactPermission()
            else Toast.makeText(requireContext(), R.string.medication_permissions, Toast.LENGTH_LONG).show()
        }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ApiClient.loginSessionId()
        model = ViewModelProvider(this, object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
                val preferences = requireContext().getSharedPreferences("MyHealthPrefs", Context.MODE_PRIVATE)
                val session = PreferencesCatalogSession(preferences)
                @Suppress("UNCHECKED_CAST")
                return MedicationScheduleViewModel(extras.createSavedStateHandle(), session,
                    MedicationScheduleRepository(), PreferencesLegacyMedicineStore(preferences, session::currentId)) as T
            }
        })[MedicationScheduleViewModel::class.java]
    }
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        ComposeView(requireContext()).apply { setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed) }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        (view as ComposeView).setContent {
            MyHealthComposeTheme {
                val state = model.state.collectAsStateWithLifecycle().value
                MedicationScheduleScreen(state, reminders, model::refresh, ::openReminderSettings,
                    onAdd = {slot -> if(model.checkSession()) catalog.launch(Intent(requireContext(), AddLsListActivity::class.java).putExtra("time_of_day",slot.apiValue))},
                    onTime = ::showTimePicker, onClear = ::clearReminder,
                    onDetails = {row -> details(row,state)}, onDelete = {row -> delete(row,state)})
            }
        }
        MedicationTimeSlot.values().forEach(::updateReminder)
        updateReminderStatus()
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) { model.checkSession() }
        }
    }
    private fun clearReminder(slot: MedicationTimeSlot) {
        if(!model.checkSession()) return
        val owner = model.state.value.owner
        show(MaterialAlertDialogBuilder(requireContext()).setTitle(R.string.diary_delete_entry_title)
            .setMessage(getString(R.string.reminder_delete_confirm,getString(slot.title)))
            .setNegativeButton(R.string.diary_cancel,null)
            .setPositiveButton(R.string.diary_delete) {_,_->
                if(active(owner)) {MedicationReminders.clear(requireContext(),slot);updateReminder(slot)}
            }.create())
    }
    private fun details(row: MedicationScheduleViewModel.Row, snapshot: MedicationScheduleViewModel.UiState) {
        val target = model.target(row.key,snapshot.owner,snapshot.revision) ?: return
        startActivity(Intent(requireContext(),LsDetailActivity::class.java)
            .putExtra("medicine_name",target.row.name).putExtra("medicine_description",target.row.description))
    }
    private fun delete(row: MedicationScheduleViewModel.Row, snapshot: MedicationScheduleViewModel.UiState) {
        val target = model.target(row.key,snapshot.owner,snapshot.revision) ?: return
        show(MaterialAlertDialogBuilder(requireContext()).setMessage(getString(R.string.medication_remove_confirm,row.name))
            .setNegativeButton(R.string.diary_cancel,null)
            .setPositiveButton(R.string.diary_delete) {_,_->model.delete(target)}.create())
    }
    override fun onResume() {
        super.onResume()
        if (view == null) return
        model.checkSession()
        MedicationReminders.createChannel(requireContext())
        updateReminderStatus()
        MedicationTimeSlot.values().forEach { slot -> updateReminder(slot); MedicationReminders.schedule(requireContext(), slot) }
    }
    private fun active(owner: String?) = view != null && model.checkSession() && model.state.value.owner == owner
    private fun show(dialog: Dialog) { dialogs += dialog; dialog.setOnDismissListener { dialogs.remove(dialog) }; dialog.show() }
    private fun showTimePicker(slot: MedicationTimeSlot) {
        if (!model.checkSession()) return
        val owner = model.state.value.owner
        val hour = MedicationReminders.hour(requireContext(), slot)
        val minute = MedicationReminders.minute(requireContext(), slot)
        val now = Calendar.getInstance()
        val picker = TimePickerDialog(requireContext(), { _, h, m ->
            if (active(owner)) {
                MedicationReminders.save(requireContext(), slot, h, m)
                updateReminder(slot)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && ContextCompat.checkSelfPermission(requireContext(),
                        Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                else offerExactPermission()
                updateReminderStatus()
            }
        }, if (hour >= 0) hour else now.get(Calendar.HOUR_OF_DAY), if (minute >= 0) minute else now.get(Calendar.MINUTE), true)
        picker.setTitle(slot.title); show(picker)
    }
    private fun updateReminderStatus() {
        if(view == null) return
        reminders = reminders.copy(notifications = MedicationReminders.notificationsEnabled(requireContext()), exact = MedicationReminders.isExactAllowed(requireContext()))
    }
    private fun offerExactPermission() {
        if (view == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S || MedicationReminders.isExactAllowed(requireContext())) return
        show(MaterialAlertDialogBuilder(requireContext()).setMessage(R.string.medication_exact_prompt)
            .setNegativeButton(R.string.medication_later, null)
            .setPositiveButton(R.string.medication_exact_settings) { _, _ -> if (view != null) openExactSettings() }.create())
    }
    private fun openExactSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
            Uri.parse("package:" + requireContext().packageName)))
    }
    private fun openReminderSettings() {
        if (!NotificationManagerCompat.from(requireContext()).areNotificationsEnabled()) {
            startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, requireContext().packageName)); return
        }
        val manager = requireContext().getSystemService(NotificationManager::class.java)
        val channel = manager?.getNotificationChannel(MedicationReminders.CHANNEL_ID)
        if ((channel == null || channel.importance != NotificationManager.IMPORTANCE_NONE) && !MedicationReminders.isExactAllowed(requireContext())) {
            openExactSettings(); return
        }
        startActivity(Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, requireContext().packageName)
            .putExtra(Settings.EXTRA_CHANNEL_ID, MedicationReminders.CHANNEL_ID))
    }
    private fun updateReminder(slot: MedicationTimeSlot) {
        if(view == null) return
        val hour = MedicationReminders.hour(requireContext(),slot); val minute = MedicationReminders.minute(requireContext(),slot)
        val times = reminders.times.toMutableMap()
        if(hour >= 0 && minute >= 0) times[slot] = String.format(Locale.getDefault(),"%02d:%02d",hour,minute) else times.remove(slot)
        reminders = reminders.copy(times = times.toMap())
    }
    override fun onDestroyView() {
        dialogs.toList().forEach { it.dismiss() }; dialogs.clear()
        reminders = MedicationReminderUi()
        super.onDestroyView()
    }
}
