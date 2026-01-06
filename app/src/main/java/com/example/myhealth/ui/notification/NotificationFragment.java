package com.example.myhealth.ui.notification;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlarmManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.TimePickerDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.example.myhealth.R;
import com.example.myhealth.databinding.FragmentNotificationBinding;
import com.example.myhealth.ui.login.LoginActivity;
import com.example.myhealth.ui.profile.MyProfileActivity;

import java.util.Calendar;

public class NotificationFragment extends Fragment {

    private FragmentNotificationBinding binding;
    private SharedPreferences prefs;
    private static final String CHANNEL_ID = "reminder_channel";
    private static final String PREFS_NAME = "notification_prefs";

    private static final int REQUEST_CODE_MORNING = 100;
    private static final int REQUEST_CODE_LUNCH = 101;
    private static final int REQUEST_CODE_DINNER = 102;



    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             ViewGroup container, Bundle savedInstanceState) {

        new ViewModelProvider(this).get(NotificationViewModel.class);
        View view = inflater.inflate(R.layout.fragment_notification, container, false);

        binding = FragmentNotificationBinding.inflate(inflater, container, false);
        View root = binding.getRoot();

        prefs = requireContext().getSharedPreferences("MyHealthPrefs", Context.MODE_PRIVATE);
        String morningMedicine = prefs.getString("morning_medicine_name", "");
        String lunchMedicine = prefs.getString("lunch_medicine_name", "");
        String dinnerMedicine = prefs.getString("dinner_medicine_name", "");

        updateMedicineViews();
        createNotificationChannel();
        requestNotificationPermission();
        loadSavedTimes();


        binding.btnAddMorningNotification.setOnClickListener(v ->
                showTimePicker(binding.tvDescriptionMorningNotification,
                        "Доброе утро! Пора принимать ваши лекарства!",
                        REQUEST_CODE_MORNING, "morning_time"));

        binding.btnAddLunchNotification.setOnClickListener(v ->
                showTimePicker(binding.tvDescriptionLunchNotification,
                        "Время обеда! Пора принимать ваши лекарства!",
                        REQUEST_CODE_LUNCH, "lunch_time"));

        binding.btnAddDinnerNotification.setOnClickListener(v ->
                showTimePicker(binding.tvDescriptionDinnerNotification,
                        "Добрый вечер! Пора принимать ваши лекарства!",
                        REQUEST_CODE_DINNER, "dinner_time"));

        binding.btnDeleteMorningNotification.setOnClickListener(v ->
                cancelNotification(REQUEST_CODE_MORNING, "morning_time", binding.tvDescriptionMorningNotification));

        binding.btnDeleteLunchNotification.setOnClickListener(v ->
                cancelNotification(REQUEST_CODE_LUNCH, "lunch_time", binding.tvDescriptionLunchNotification));

        binding.btnDeleteDinnerNotification.setOnClickListener(v ->
                cancelNotification(REQUEST_CODE_DINNER, "dinner_time", binding.tvDescriptionDinnerNotification));

        binding.ToProfile.setOnClickListener(v ->
                startActivity(new Intent(getContext(), ProfileActivity.class)));

        binding.btnAddMorningLs.setOnClickListener(v -> {
            Intent intent = new Intent(getContext(), AddLsListActivity.class);
            intent.putExtra("time_of_day", "morning");
            startActivity(intent);
        });

        binding.btnAddLunchLs.setOnClickListener(v -> {
            Intent intent = new Intent(getContext(), AddLsListActivity.class);
            intent.putExtra("time_of_day", "lunch");
            startActivity(intent);
        });

        binding.btnAddDinnerLs.setOnClickListener(v -> {
            Intent intent = new Intent(getContext(), AddLsListActivity.class);
            intent.putExtra("time_of_day", "dinner");
            startActivity(intent);
        });


        binding.btnDeleteMorningLs.setOnClickListener(v -> deleteMedicine("morning"));
        binding.btnDeleteLunchLs.setOnClickListener(v -> deleteMedicine("lunch"));
        binding.btnDeleteDinnerLs.setOnClickListener(v -> deleteMedicine("dinner"));


        if (!morningMedicine.isEmpty()) {
            binding.tvDescriptionMorningLs.setText(morningMedicine);
        }

        if (!lunchMedicine.isEmpty()) {
            binding.tvDescriptionLunchLs.setText(lunchMedicine);
        }

        if (!dinnerMedicine.isEmpty()) {
            binding.tvDescriptionDinnerLs.setText(dinnerMedicine);
        }

        binding.Exit.setOnClickListener(v -> {
            requireActivity().getSharedPreferences("MyHealthPrefs", Context.MODE_PRIVATE)
                    .edit()
                    .remove("auth_token")
                    .apply();

            Intent intent = new Intent(getContext(), LoginActivity.class);
            intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
        });

        return root;
    }
    private final ActivityResultLauncher<Intent> addLsLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() == Activity.RESULT_OK) {
                    updateMedicineViews();
                }
            }
    );


    private void openAddLsActivity(String timeOfDay) {
        Intent intent = new Intent(getContext(), AddLsDiaryActivity.class);
        intent.putExtra("time_of_day", timeOfDay);
        addLsLauncher.launch(intent);
    }

    private void deleteMedicine(String timeOfDay) {
        switch (timeOfDay) {
            case "morning":
                binding.tvDescriptionMorningLs.setText("");
                break;
            case "lunch":
                binding.tvDescriptionLunchLs.setText("");
                break;
            case "dinner":
                binding.tvDescriptionDinnerLs.setText("");
                break;
        }
        prefs.edit().remove(timeOfDay + "_medicine_name")
                .remove(timeOfDay + "_medicine_description")
                .apply();
    }

    private void requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(requireContext(),
                    Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
            }
        }
    }


    private void showTimePicker(TextView targetTextView, String message, int requestCode, String prefKey) {
        Calendar now = Calendar.getInstance();
        int hour = now.get(Calendar.HOUR_OF_DAY);
        int minute = now.get(Calendar.MINUTE);

        @SuppressLint("DefaultLocale") TimePickerDialog timePicker = new TimePickerDialog(getContext(), (view, hourOfDay, minute1) -> {
            targetTextView.setText(String.format("%02d:%02d", hourOfDay, minute1));
            saveTime(prefKey, hourOfDay, minute1);
            scheduleDailyNotification(hourOfDay, minute1, message, requestCode);
        }, hour, minute, true);
        timePicker.show();
    }

    private void saveTime(String key, int hour, int minute) {
        SharedPreferences prefs = requireContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putInt(key + "_hour", hour).putInt(key + "_minute", minute).apply();
    }

    @SuppressLint("DefaultLocale")
    private void loadSavedTimes() {
        SharedPreferences prefs = requireContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);

        int morningHour = prefs.getInt("morning_time_hour", -1);
        int morningMinute = prefs.getInt("morning_time_minute", -1);
        if (morningHour != -1 && morningMinute != -1) {
            binding.tvDescriptionMorningNotification.setText(String.format("%02d:%02d", morningHour, morningMinute));
            scheduleDailyNotification(morningHour, morningMinute,
                    "Доброе утро! Пора принимать ваши лекарства!", REQUEST_CODE_MORNING);
        }

        int lunchHour = prefs.getInt("lunch_time_hour", -1);
        int lunchMinute = prefs.getInt("lunch_time_minute", -1);
        if (lunchHour != -1 && lunchMinute != -1) {
            binding.tvDescriptionLunchNotification.setText(String.format("%02d:%02d", lunchHour, lunchMinute));
            scheduleDailyNotification(lunchHour, lunchMinute,
                    "Время обеда! Пора принимать ваши лекарства!", REQUEST_CODE_LUNCH);
        }

        int dinnerHour = prefs.getInt("dinner_time_hour", -1);
        int dinnerMinute = prefs.getInt("dinner_time_minute", -1);
        if (dinnerHour != -1 && dinnerMinute != -1) {
            binding.tvDescriptionDinnerNotification.setText(String.format("%02d:%02d", dinnerHour, dinnerMinute));
            scheduleDailyNotification(dinnerHour, dinnerMinute,
                    "Добрый вечер! Пора принимать ваши лекарства!", REQUEST_CODE_DINNER);
        }
    }

    @SuppressLint("ScheduleExactAlarm")
    private void scheduleDailyNotification(int hour, int minute, String message, int requestCode) {
        AlarmManager alarmManager = (AlarmManager) requireContext().getSystemService(Context.ALARM_SERVICE);
        if (alarmManager == null) return;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (!alarmManager.canScheduleExactAlarms()) {
                // Точное планирование невозможно — уведомление не ставим
                return;
            }
        }

        Calendar calendar = Calendar.getInstance();
        calendar.set(Calendar.HOUR_OF_DAY, hour);
        calendar.set(Calendar.MINUTE, minute);
        calendar.set(Calendar.SECOND, 0);

        if (calendar.before(Calendar.getInstance())) calendar.add(Calendar.DAY_OF_MONTH, 1);

        Intent intent = new Intent(requireContext(), NotificationReceiver.class);
        intent.putExtra("title", "Напоминание");
        intent.putExtra("text", message);
        intent.putExtra("requestCode", requestCode);
        intent.putExtra("hour", hour);
        intent.putExtra("minute", minute);

        PendingIntent pendingIntent = PendingIntent.getBroadcast(
                requireContext(),
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, calendar.getTimeInMillis(), pendingIntent);
        Log.d("NotificationFragment", "Alarm set for: " + calendar.getTime());

    }

    private void updateMedicineViews() {
        SharedPreferences prefs = requireContext().getSharedPreferences("MyHealthPrefs", Context.MODE_PRIVATE);

        binding.tvDescriptionMorningLs.setText(prefs.getString("morning_medicine_name", ""));
        binding.tvDescriptionLunchLs.setText(prefs.getString("lunch_medicine_name", ""));
        binding.tvDescriptionDinnerLs.setText(prefs.getString("dinner_medicine_name", ""));
    }
    @Override
    public void onResume() {
        super.onResume();
        updateMedicineViews(); // считываем SharedPreferences и обновляем TextView
    }



    private void loadSavedMedicines() {
        SharedPreferences prefs = requireContext().getSharedPreferences("MyHealthPrefs", Context.MODE_PRIVATE);

        String morningDesc = prefs.getString("morning_medicine_description", "");
        String lunchDesc = prefs.getString("lunch_medicine_description", "");
        String dinnerDesc = prefs.getString("dinner_medicine_description", "");

        binding.tvDescriptionMorningLs.setText(!morningDesc.isEmpty() ? morningDesc : prefs.getString("morning_medicine_name", ""));
        binding.tvDescriptionLunchLs.setText(!lunchDesc.isEmpty() ? lunchDesc : prefs.getString("lunch_medicine_name", ""));
        binding.tvDescriptionDinnerLs.setText(!dinnerDesc.isEmpty() ? dinnerDesc : prefs.getString("dinner_medicine_name", ""));
    }



    private void cancelNotification(int requestCode, String prefKey, TextView targetTextView) {
        Intent intent = new Intent(requireContext(), NotificationReceiver.class);
        PendingIntent pendingIntent = PendingIntent.getBroadcast(
                requireContext(), requestCode, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        AlarmManager alarmManager = (AlarmManager) requireContext().getSystemService(Context.ALARM_SERVICE);
        alarmManager.cancel(pendingIntent);

        targetTextView.setText("");
        SharedPreferences prefs = requireContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().remove(prefKey + "_hour").remove(prefKey + "_minute").apply();
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "Напоминания о лекарствах",
                    NotificationManager.IMPORTANCE_HIGH
            );
            channel.setDescription("Ежедневные напоминания о приеме лекарств");
            NotificationManager manager = requireContext().getSystemService(NotificationManager.class);
            manager.createNotificationChannel(channel);
        }
    }




    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
