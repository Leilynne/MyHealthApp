package com.example.myhealth

import android.app.Activity
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleCallback
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.example.myhealth.testing.DiaryTestHostActivity
import com.example.myhealth.ui.login.LoginActivity
import com.example.myhealth.ui.notification.*
import java.io.File
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import java.time.ZonedDateTime
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Ordered phases run only by scripts/ci/check_medication_reminders.py on a disposable emulator. */
@RunWith(AndroidJUnit4::class)
class MedicationReminderDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val preferences get() = MedicationReminders.preferences(context)
    private val backup get() = File(context.filesDir, "reminder-device-fixture.bin")
    @Before fun explicitOptIn() { assumeTrue(InstrumentationRegistry.getArguments().getString("reminderDeviceChecks") == "true") }
    private fun status(key: String, value: String) { instrumentation.sendStatus(0, Bundle().apply { putString(key, value) }) }
    private fun cancelAlarms() {
        MedicationTimeSlot.values().forEach { slot ->
            val pending = PendingIntent.getBroadcast(context, slot.requestCode, Intent(context, NotificationReceiver::class.java), PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)
            if (pending != null) context.getSystemService(AlarmManager::class.java).cancel(pending)
        }
    }
    @Test fun prepare() {
        check(!backup.exists()) { "A previous fixture needs cleanup first" }
        val names = listOf("notification_prefs", "MyHealthPrefs")
        ObjectOutputStream(backup.outputStream()).use { stream ->
            stream.writeObject(names.associateWith { HashMap(context.getSharedPreferences(it, 0).all) })
        }
        MedicationTimeSlot.values().forEach { MedicationReminders.clear(context, it) }
        context.getSharedPreferences("MyHealthPrefs", 0).edit().clear().commit()
        preferences.edit().clear().putInt("morning_time_hour", 8).putInt("morning_time_minute", 15)
            .putInt("lunch_time_hour", 12).putInt("lunch_time_minute", 30)
            .putInt("dinner_time_hour", 20).putInt("dinner_time_minute", 45).commit()
        MedicationReminders.restore(context)
        status("fixture", "prepared")
    }
    @Test fun assertFixture() {
        assertEquals(mapOf("morning_time_hour" to 8, "morning_time_minute" to 15, "lunch_time_hour" to 12,
            "lunch_time_minute" to 30, "dinner_time_hour" to 20, "dinner_time_minute" to 45), preferences.all)
        status("fixture", "unchanged")
    }
    @Test fun cancelBeforeColdStart() { cancelAlarms(); status("fixture", "alarms_canceled") }
    @Test fun prepareDelivery() {
        MedicationTimeSlot.values().forEach { MedicationReminders.clear(context, it) }
        val next = ZonedDateTime.now().plusMinutes(1).withSecond(0).withNano(0)
        MedicationReminders.save(context, MedicationTimeSlot.MORNING, next.hour, next.minute)
        status("triggerAt", next.toInstant().toEpochMilli().toString())
    }
    @Test fun verifyDeliveredAndLoginRoute() {
        val notification = context.getSystemService(NotificationManager::class.java).activeNotifications.single { it.id == 100 }.notification
        assertEquals(Notification.CATEGORY_REMINDER, notification.category)
        assertEquals(context.getString(R.string.medication_reminder_text, context.getString(R.string.morning)), notification.extras.getString(Notification.EXTRA_TEXT))
        ActivityScenario.launch(DiaryTestHostActivity::class.java).use {
            val opened = CompletableDeferred<LoginActivity>()
            val callback = ActivityLifecycleCallback { activity, stage -> if (activity is LoginActivity && stage == Stage.RESUMED) opened.complete(activity) }
            instrumentation.runOnMainSync { ActivityLifecycleMonitorRegistry.getInstance().addLifecycleCallback(callback) }
            try {
                notification.contentIntent.send()
                val login = runBlocking { withTimeout(5000) { opened.await() } }
                instrumentation.runOnMainSync { assertEquals("notification", login.intent.getStringExtra("open_screen")); login.finish() }
            } finally { instrumentation.runOnMainSync { ActivityLifecycleMonitorRegistry.getInstance().removeLifecycleCallback(callback) } }
        }
    }
    @Test fun deniedNotificationStillRestoresNextAlarm() {
        context.getSystemService(NotificationManager::class.java).cancelAll()
        NotificationReceiver().onReceive(context, Intent().putExtra("requestCode", 100))
        assertTrue(context.getSystemService(NotificationManager::class.java).activeNotifications.isEmpty())
        assertTrue(MedicationReminders.isConfigured(context, MedicationTimeSlot.MORNING))
    }
    @Test fun cleanup() {
        if (!backup.exists()) return
        MedicationTimeSlot.values().forEach { MedicationReminders.clear(context, it) }
        @Suppress("UNCHECKED_CAST")
        val values = ObjectInputStream(backup.inputStream()).use { it.readObject() as Map<String, Map<String, *>> }
        values.forEach { (name, entries) ->
            val editor = context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear()
            entries.forEach { (key, value) -> when (value) {
                is String -> editor.putString(key, value)
                is Int -> editor.putInt(key, value)
                is Long -> editor.putLong(key, value)
                is Float -> editor.putFloat(key, value)
                is Boolean -> editor.putBoolean(key, value)
                is Set<*> -> { @Suppress("UNCHECKED_CAST") editor.putStringSet(key, value as Set<String>) }
            } }
            check(editor.commit())
        }
        check(backup.delete()); MedicationReminders.restore(context)
    }
}
