package com.example.myhealth.ui.notification;

import android.Manifest;
import android.app.TimePickerDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.net.Uri;
import android.app.NotificationManager;
import androidx.core.app.NotificationManagerCompat;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.example.myhealth.R;
import com.example.myhealth.databinding.FragmentNotificationBinding;
import com.example.myhealth.databinding.ViewMedicationSlotBinding;
import com.example.myhealth.network.ApiClient;
import com.example.myhealth.ui.login.LoginActivity;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class NotificationFragment extends Fragment {
    private FragmentNotificationBinding binding;
    private final Map<MedicationTimeSlot, ViewMedicationSlotBinding> cards = new EnumMap<>(MedicationTimeSlot.class);
    private final List<MedicationScheduleResponse> entries = new ArrayList<>();
    private final Set<Integer> deleting = new HashSet<>();
    private final List<Call<?>> deleteCalls = new ArrayList<>();
    private Call<MedicationScheduleCollection> loadCall;
    private SharedPreferences legacyPreferences;
    private boolean loaded;
    private int loadGeneration;

    private final ActivityResultLauncher<String> notificationPermission = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> {
                if (!isAdded() || binding == null) return;
                updateReminderStatus();
                if (granted) offerExactPermission();
                else Toast.makeText(requireContext(), R.string.medication_permissions, Toast.LENGTH_LONG).show();
            });

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        binding = FragmentNotificationBinding.inflate(inflater, container, false);
        legacyPreferences = requireContext().getSharedPreferences("MyHealthPrefs", Context.MODE_PRIVATE);
        cards.put(MedicationTimeSlot.MORNING, binding.morningCard);
        cards.put(MedicationTimeSlot.NOON, binding.lunchCard);
        cards.put(MedicationTimeSlot.EVENING, binding.dinnerCard);
        for (MedicationTimeSlot slot : MedicationTimeSlot.values()) {
            ViewMedicationSlotBinding card = cards.get(slot);
            card.slotTitle.setText(slot.title);
            card.slotIcon.setImageResource(slot.icon);
            card.addMedicine.setContentDescription(getString(R.string.medication_add) + ": " + getString(slot.title));
            card.addMedicine.setOnClickListener(v -> {
                Intent intent = new Intent(requireContext(), AddLsListActivity.class);
                intent.putExtra("time_of_day", slot.apiValue);
                startActivity(intent);
            });
            card.reminderTime.setOnClickListener(v -> showTimePicker(slot));
            card.clearReminder.setContentDescription(getString(R.string.medication_clear_reminder) + ": " + getString(slot.title));
            card.clearReminder.setOnClickListener(v -> {
                MedicationReminders.clear(requireContext(), slot);
                updateReminder(slot);
            });
            updateReminder(slot);
            MedicationReminders.schedule(requireContext(), slot);
        }
        binding.reminderSettings.setOnClickListener(v -> openReminderSettings());
        binding.retryMedicines.setOnClickListener(v -> loadMedicines());
        renderMedicines();
        return binding.getRoot();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (binding != null) {
            MedicationReminders.createChannel(requireContext());
            updateReminderStatus();
            for (MedicationTimeSlot slot : MedicationTimeSlot.values()) {
                updateReminder(slot);
                MedicationReminders.schedule(requireContext(), slot);
            }
            loadMedicines();
        }
    }

    private void loadMedicines() {
        int generation = ++loadGeneration;
        if (loadCall != null) loadCall.cancel();
        binding.medicineProgress.setVisibility(View.VISIBLE);
        binding.medicineStatus.setVisibility(View.GONE);
        binding.retryMedicines.setVisibility(View.GONE);
        loadCall = ApiClient.getApiService().getMedicationSchedules();
        loadCall.enqueue(new Callback<MedicationScheduleCollection>() {
            @Override public void onResponse(Call<MedicationScheduleCollection> call, Response<MedicationScheduleCollection> response) {
                if (binding == null || generation != loadGeneration) return;
                binding.medicineProgress.setVisibility(View.GONE);
                if (!response.isSuccessful() || response.body() == null) {
                    loadFailed();
                    return;
                }
                entries.clear();
                entries.addAll(response.body().getMember());
                loaded = true;
                renderMedicines();
            }
            @Override public void onFailure(Call<MedicationScheduleCollection> call, Throwable error) {
                if (binding == null || generation != loadGeneration || call.isCanceled()) return;
                loadFailed();
            }
        });
    }

    private void loadFailed() {
        binding.medicineProgress.setVisibility(View.GONE);
        binding.medicineStatus.setText(R.string.medication_load_failed);
        binding.medicineStatus.setVisibility(View.VISIBLE);
        binding.retryMedicines.setVisibility(View.VISIBLE);
        renderMedicines();
    }

    private void renderMedicines() {
        if (binding == null) return;
        for (MedicationTimeSlot slot : MedicationTimeSlot.values()) {
            ViewMedicationSlotBinding card = cards.get(slot);
            card.medicineEntries.removeAllViews();
            for (MedicationScheduleResponse entry : entries) {
                if (slot.apiValue.equals(entry.getTimeOfDay())) addRow(slot, entry, null);
            }
            String legacyName = legacyPreferences.getString(slot.legacyKey + "_medicine_name", "");
            if (legacyName != null && !legacyName.trim().isEmpty()) addRow(slot, null, legacyName);
            card.emptyMedicines.setVisibility(loaded && card.medicineEntries.getChildCount() == 0 ? View.VISIBLE : View.GONE);
        }
    }

    private void addRow(MedicationTimeSlot slot, @Nullable MedicationScheduleResponse entry, @Nullable String legacyName) {
        ViewMedicationSlotBinding card = cards.get(slot);
        View row = getLayoutInflater().inflate(R.layout.item_medication_schedule, card.medicineEntries, false);
        String name = entry == null ? legacyName : entry.getMedicineName();
        ((TextView) row.findViewById(R.id.medicineName)).setText(name);
        row.findViewById(R.id.legacyMedicineNote).setVisibility(entry == null ? View.VISIBLE : View.GONE);
        row.findViewById(R.id.medicineDetails).setOnClickListener(v -> {
            Intent intent = new Intent(requireContext(), LsDetailActivity.class);
            intent.putExtra("medicine_name", name);
            intent.putExtra("medicine_description", entry == null
                    ? legacyPreferences.getString(slot.legacyKey + "_medicine_description", "") : entry.getMedicineDescription());
            startActivity(intent);
        });
        ImageButton delete = row.findViewById(R.id.deleteMedicine);
        delete.setContentDescription(getString(R.string.medication_remove_named, name));
        delete.setEnabled(entry == null || !deleting.contains(entry.getMedicationScheduleId()));
        delete.setOnClickListener(v -> new MaterialAlertDialogBuilder(requireContext())
                .setMessage(getString(R.string.medication_remove_confirm, name))
                .setNegativeButton(R.string.diary_cancel, null)
                .setPositiveButton(R.string.diary_delete, (dialog, which) -> {
                    if (entry == null) {
                        legacyPreferences.edit().remove(slot.legacyKey + "_medicine_name")
                                .remove(slot.legacyKey + "_medicine_description").apply();
                        renderMedicines();
                    } else deleteMedicine(entry);
                }).show());
        card.medicineEntries.addView(row);
    }

    private void deleteMedicine(MedicationScheduleResponse entry) {
        int id = entry.getMedicationScheduleId();
        if (!deleting.add(id)) return;
        renderMedicines();
        // A GET begun before this deletion must not restore the deleted row afterwards.
        ++loadGeneration;
        if (loadCall != null) loadCall.cancel();
        binding.medicineProgress.setVisibility(View.GONE);
        Call<Void> call = ApiClient.getApiService().deleteMedicationSchedule(id);
        deleteCalls.add(call);
        call.enqueue(new Callback<Void>() {
            @Override public void onResponse(Call<Void> call, Response<Void> response) {
                deleteCalls.remove(call);
                deleting.remove(id);
                if (binding == null) return;
                if (response.isSuccessful() || response.code() == 404) {
                    entries.removeIf(item -> item.getMedicationScheduleId() == id);
                    renderMedicines();
                } else deleteFailed();
            }
            @Override public void onFailure(Call<Void> call, Throwable error) {
                deleteCalls.remove(call);
                deleting.remove(id);
                if (binding == null || call.isCanceled()) return;
                deleteFailed();
            }
        });
    }

    private void deleteFailed() {
        Toast.makeText(requireContext(), R.string.medication_delete_failed, Toast.LENGTH_LONG).show();
        renderMedicines();
    }

    private void showTimePicker(MedicationTimeSlot slot) {
        int hour = MedicationReminders.hour(requireContext(), slot);
        int minute = MedicationReminders.minute(requireContext(), slot);
        Calendar now = Calendar.getInstance();
        TimePickerDialog picker = new TimePickerDialog(requireContext(), (view, h, m) -> {
            if (binding == null) return;
            MedicationReminders.save(requireContext(), slot, h, m);
            updateReminder(slot);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                    && ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS);
            } else offerExactPermission();
            updateReminderStatus();
        }, hour >= 0 ? hour : now.get(Calendar.HOUR_OF_DAY), minute >= 0 ? minute : now.get(Calendar.MINUTE), true);
        picker.setTitle(slot.title);
        picker.show();
    }

    private void updateReminderStatus() {
        if (binding == null) return;
        boolean notificationsAllowed = MedicationReminders.notificationsEnabled(requireContext());
        boolean exactAllowed = MedicationReminders.isExactAllowed(requireContext());
        boolean needsSetup = !notificationsAllowed || !exactAllowed;
        binding.reminderStatus.setVisibility(needsSetup ? View.VISIBLE : View.GONE);
        binding.reminderSettings.setVisibility(needsSetup ? View.VISIBLE : View.GONE);
        if (!notificationsAllowed) {
            binding.reminderStatus.setText(R.string.medication_status_blocked);
            binding.reminderSettings.setText(R.string.medication_notification_settings);
        } else if (!exactAllowed) {
            binding.reminderStatus.setText(R.string.medication_status_approximate);
            binding.reminderSettings.setText(R.string.medication_exact_settings);
        }
    }

    private void offerExactPermission() {
        if (binding == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S
                || MedicationReminders.isExactAllowed(requireContext())) return;
        new MaterialAlertDialogBuilder(requireContext())
                .setMessage(R.string.medication_exact_prompt)
                .setNegativeButton(R.string.medication_later, null)
                .setPositiveButton(R.string.medication_exact_settings, (dialog, which) -> openExactSettings())
                .show();
    }

    private void openExactSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                    Uri.parse("package:" + requireContext().getPackageName())));
        }
    }

    private void openReminderSettings() {
        if (!NotificationManagerCompat.from(requireContext()).areNotificationsEnabled()) {
            startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, requireContext().getPackageName()));
            return;
        }
        NotificationManager manager = requireContext().getSystemService(NotificationManager.class);
        android.app.NotificationChannel channel = manager == null ? null
                : manager.getNotificationChannel(MedicationReminders.CHANNEL_ID);
        if ((channel == null || channel.getImportance() != NotificationManager.IMPORTANCE_NONE)
                && !MedicationReminders.isExactAllowed(requireContext())) {
            openExactSettings();
            return;
        }
        startActivity(new Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, requireContext().getPackageName())
                .putExtra(Settings.EXTRA_CHANNEL_ID, MedicationReminders.CHANNEL_ID));
    }

    private void updateReminder(MedicationTimeSlot slot) {
        ViewMedicationSlotBinding card = cards.get(slot);
        int hour = MedicationReminders.hour(requireContext(), slot), minute = MedicationReminders.minute(requireContext(), slot);
        boolean configured = hour >= 0 && minute >= 0;
        if (configured) {
            String time = String.format(Locale.getDefault(), "%02d:%02d", hour, minute);
            card.reminderTime.setText(getString(R.string.medication_time, time));
            card.reminderTime.setContentDescription(getString(R.string.medication_time_accessibility, getString(slot.title), time));
        } else {
            card.reminderTime.setText(R.string.medication_set_time);
            card.reminderTime.setContentDescription(getString(slot.title) + ": " + getString(R.string.medication_set_time));
        }
        card.clearReminder.setVisibility(configured ? View.VISIBLE : View.GONE);
    }

    @Override
    public void onDestroyView() {
        ++loadGeneration;
        if (loadCall != null) loadCall.cancel();
        for (Call<?> call : new ArrayList<>(deleteCalls)) call.cancel();
        deleteCalls.clear();
        deleting.clear();
        cards.clear();
        binding = null;
        super.onDestroyView();
    }
}
