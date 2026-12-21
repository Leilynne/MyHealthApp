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

import java.time.Instant;
import java.time.ZoneId;

public final class MedicationReminders {
    public static final String CHANNEL_ID = "reminder_channel";
    public static final String PREFS_NAME = "notification_prefs";
    static final String EXTRA_HOUR = "reminder_hour";
    static final String EXTRA_MINUTE = "reminder_minute";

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
        // Persist before installing an alarm that can outlive this process.
        preferences(context).edit().putInt(slot.legacyKey + "_time_hour", hour)
                .putInt(slot.legacyKey + "_time_minute", minute).commit();
        schedule(context, slot);
    }

    public static void clear(Context context, MedicationTimeSlot slot) {
        preferences(context).edit().remove(slot.legacyKey + "_time_hour")
                .remove(slot.legacyKey + "_time_minute").commit();
        cancel(context, slot);
    }

    private static void cancel(Context context, MedicationTimeSlot slot) {
        AlarmManager manager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        PendingIntent pending = PendingIntent.getBroadcast(context, slot.requestCode,
                new Intent(context, NotificationReceiver.class),
                PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
        if (pending != null) {
            if (manager != null) manager.cancel(pending);
            pending.cancel();
        }
        NotificationManager notifications = context.getSystemService(NotificationManager.class);
        if (notifications != null) notifications.cancel(slot.requestCode);
    }

    public static boolean isConfigured(Context context, MedicationTimeSlot slot) {
        return MedicationReminderTime.valid(hour(context, slot), minute(context, slot));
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
        if (!MedicationReminderTime.valid(hour, minute)) { cancel(context, slot); return; }
        createChannel(context);
        AlarmManager manager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (manager == null) return;
        long next = MedicationReminderTime.next(Instant.now(), ZoneId.systemDefault(), hour, minute).toEpochMilli();
        PendingIntent pending = pendingIntent(context, slot);
        if (isExactAllowed(context)) {
            try {
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, pending);
                return;
            } catch (SecurityException ignored) {
                // Permission may be revoked between checking it and scheduling.
            }
        }
        manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, pending);
    }

    private static PendingIntent pendingIntent(Context context, MedicationTimeSlot slot) {
        Intent intent = new Intent(context, NotificationReceiver.class);
        intent.putExtra("requestCode", slot.requestCode);
        intent.putExtra(EXTRA_HOUR, hour(context, slot));
        intent.putExtra(EXTRA_MINUTE, minute(context, slot));
        return PendingIntent.getBroadcast(context, slot.requestCode, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
