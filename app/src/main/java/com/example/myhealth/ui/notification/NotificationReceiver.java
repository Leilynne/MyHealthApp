package com.example.myhealth.ui.notification;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.app.PendingIntent;
import com.example.myhealth.ui.login.LoginActivity;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import com.example.myhealth.R;

public class NotificationReceiver extends BroadcastReceiver {
    @SuppressLint("MissingPermission")
    @Override
    public void onReceive(Context context, Intent intent) {
        MedicationTimeSlot slot = MedicationTimeSlot.fromRequestCode(intent.getIntExtra("requestCode", -1));
        if (slot == null || MedicationReminders.hour(context, slot) < 0) return;
        // Always schedule the next occurrence, even while notification permission is denied.
        MedicationReminders.schedule(context, slot);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return;
        MedicationReminders.createChannel(context);
        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, MedicationReminders.CHANNEL_ID)
                .setSmallIcon(R.drawable.free_icon_font_pills_9856824)
                .setContentTitle(context.getString(R.string.medication_channel))
                .setContentText(context.getString(R.string.medication_reminder_text, context.getString(slot.title)))
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setContentIntent(PendingIntent.getActivity(context, slot.requestCode,
                        new Intent(context, LoginActivity.class).putExtra("open_screen", "notification")
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP),
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true);
        NotificationManagerCompat.from(context).notify(slot.requestCode, builder.build());
    }
}
