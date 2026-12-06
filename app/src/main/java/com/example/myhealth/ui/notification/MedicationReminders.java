package com.example.myhealth.ui.notification;

import android.annotation.SuppressLint;
import android.app.AlarmManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.media.AudioAttributes;
import android.media.RingtoneManager;
import androidx.core.app.NotificationManagerCompat;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

import com.example.myhealth.R;

import java.util.Calendar;

public final class MedicationReminders {
    public static final String CHANNEL_ID = "reminder_channel";
    public static final String PREFS_NAME = "notification_prefs";

    private MedicationReminders() {}

    public static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static int hour(Context context, MedicationTimeSlot slot) {
        return preferences(context).getInt(slot.legacyKey + "_time_hour", -1);
    }

    public static int minute(Context context, MedicationTimeSlot slot) {
        return preferences(context).getInt(slot.legacyKey + "_time_minute", -1);
    }

    public static void save(Context context, MedicationTimeSlot slot, int hour, int minute) {
        preferences(context).edit().putInt(slot.legacyKey + "_time_hour", hour)
                .putInt(slot.legacyKey + "_time_minute", minute).apply();
        schedule(context, slot);
    }

    public static void clear(Context context, MedicationTimeSlot slot) {
        preferences(context).edit().remove(slot.legacyKey + "_time_hour")
                .remove(slot.legacyKey + "_time_minute").apply();
        AlarmManager manager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (manager != null) manager.cancel(pendingIntent(context, slot));
    }

    public static boolean isExactAllowed(Context context) {
        AlarmManager manager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        return manager != null && (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || manager.canScheduleExactAlarms());
    }

    public static void createChannel(Context context) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager == null || manager.getNotificationChannel(CHANNEL_ID) != null) return;
        NotificationChannel channel = new NotificationChannel(CHANNEL_ID,
                context.getString(R.string.medication_channel), NotificationManager.IMPORTANCE_HIGH);
        channel.setDescription(context.getString(R.string.medication_channel_description));
        channel.enableVibration(true);
        channel.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
                new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
        manager.createNotificationChannel(channel);
    }

    public static boolean notificationsEnabled(Context context) {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false;
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        NotificationChannel channel = manager == null ? null : manager.getNotificationChannel(CHANNEL_ID);
        return channel == null || channel.getImportance() != NotificationManager.IMPORTANCE_NONE;
    }

    public static void restore(Context context) {
        for (MedicationTimeSlot slot : MedicationTimeSlot.values()) schedule(context, slot);
    }

    @SuppressLint("ScheduleExactAlarm")
    public static void schedule(Context context, MedicationTimeSlot slot) {
        int hour = hour(context, slot), minute = minute(context, slot);
        if (hour < 0 || hour > 23 || minute < 0 || minute > 59) return;
        createChannel(context);
        AlarmManager manager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (manager == null) return;
        Calendar next = Calendar.getInstance();
        next.set(Calendar.HOUR_OF_DAY, hour);
        next.set(Calendar.MINUTE, minute);
        next.set(Calendar.SECOND, 0);
        next.set(Calendar.MILLISECOND, 0);
        if (!next.after(Calendar.getInstance())) next.add(Calendar.DAY_OF_MONTH, 1);
        PendingIntent pending = pendingIntent(context, slot);
        if (isExactAllowed(context)) {
            try {
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.getTimeInMillis(), pending);
                return;
            } catch (SecurityException ignored) {
                // Permission may be revoked between checking it and scheduling.
            }
        }
        manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.getTimeInMillis(), pending);
    }

    private static PendingIntent pendingIntent(Context context, MedicationTimeSlot slot) {
        Intent intent = new Intent(context, NotificationReceiver.class);
        intent.putExtra("requestCode", slot.requestCode);
        return PendingIntent.getBroadcast(context, slot.requestCode, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
