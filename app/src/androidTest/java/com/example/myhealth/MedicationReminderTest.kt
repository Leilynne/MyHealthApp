package com.example.myhealth

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myhealth.testing.ReminderTestListener
import com.example.myhealth.ui.notification.*
import java.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MedicationReminderTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val preferences get() = MedicationReminders.preferences(context)
    private val manager get() = context.getSystemService(NotificationManager::class.java)
    private lateinit var original: Map<String, *>
    private fun shell(command: String) = instrumentation.uiAutomation.executeShellCommand(command).use {
        android.os.ParcelFileDescriptor.AutoCloseInputStream(it).bufferedReader().readText()
    }
    private fun alarms(): List<Long> {
        val dump = shell("dumpsys alarm")
        return Regex("(?m)^\\s+RTC_WAKEUP #\\d+: Alarm\\{[^\\n]*origWhen (\\d+)[^\\n]* com\\.example\\.myhealth\\}")
            .findAll(dump).map { it.groupValues[1].toLong() }.toList()
    }
    private fun cancelAlarmsOnly() {
        val alarm = context.getSystemService(AlarmManager::class.java)
        MedicationTimeSlot.values().forEach { slot ->
            val pending = PendingIntent.getBroadcast(context, slot.requestCode, Intent(context, NotificationReceiver::class.java), PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)
            if (pending != null) alarm.cancel(pending)
        }
    }
    @Before fun setup() {
        original = preferences.all
        MedicationTimeSlot.values().forEach { MedicationReminders.clear(context, it) }
        preferences.edit().clear().commit()
        shell("cmd notification allow_listener com.example.myhealth/com.example.myhealth.testing.ReminderTestListener")
        runBlocking { withTimeout(5000) { ReminderTestListener.connected.first { it } } }
        while (ReminderTestListener.events.tryReceive().isSuccess) { /* Drain prior events. */ }
        assertTrue("Grant POST_NOTIFICATIONS on the disposable emulator", MedicationReminders.notificationsEnabled(context))
    }
    @After fun cleanup() {
        MedicationTimeSlot.values().forEach { MedicationReminders.clear(context, it) }
        preferences.edit().clear().apply { original.forEach { (key, value) -> when (value) {
            is Int -> putInt(key, value)
            is String -> putString(key, value)
            is Boolean -> putBoolean(key, value)
            is Long -> putLong(key, value)
            is Float -> putFloat(key, value)
        } } }.commit()
        MedicationReminders.restore(context)
        shell("cmd notification disallow_listener com.example.myhealth/com.example.myhealth.testing.ReminderTestListener")
        runBlocking { withTimeout(5000) { ReminderTestListener.connected.first { !it } } }
    }
    private fun posted(id: Int, removed: Boolean = false): Notification = runBlocking {
        withTimeout(5000) {
            var event: ReminderTestListener.Event
            do { event = ReminderTestListener.events.receive() } while (event.notification.id != id || event.removed != removed)
            event.notification.notification
        }
    }
    private fun receive(slot: MedicationTimeSlot) = NotificationReceiver().onReceive(context, Intent().putExtra("requestCode", slot.requestCode))
    private fun configure() {
        MedicationTimeSlot.values().forEachIndexed { index, slot -> MedicationReminders.save(context, slot, 8 + index * 4, 15) }
    }
    @Test fun threeDistinctAlarmsReplaceTheirOwnSlotsAndStayInFuture() {
        configure(); assertEquals(3, alarms().size)
        MedicationReminders.save(context, MedicationTimeSlot.MORNING, 9, 35)
        assertEquals(3, alarms().size); assertTrue(alarms().all { it > Instant.now().toEpochMilli() })
        assertEquals(12, MedicationReminders.hour(context, MedicationTimeSlot.NOON))
    }
    @Test fun systemEventsRestoreAllSlotsWithoutChangingPreferences() {
        configure(); val snapshot = preferences.all
        for (action in listOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED, AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED)) {
            cancelAlarmsOnly(); assertTrue(alarms().isEmpty())
            MedicationReminderRestoreReceiver().onReceive(context, Intent(action))
            assertEquals(3, alarms().size); assertEquals(snapshot, preferences.all)
        }
        cancelAlarmsOnly(); MedicationReminderRestoreReceiver().onReceive(context, Intent("fixture.ignored")); assertTrue(alarms().isEmpty())
    }
    @Test fun invalidAndIncompleteConfigurationCancelsLeftoversWithoutNotification() {
        for ((hour, minute) in listOf(8 to -1, 24 to 15, -1 to 15, 8 to 60)) {
            MedicationReminders.save(context, MedicationTimeSlot.MORNING, 8, 15)
            preferences.edit().putInt("morning_time_hour", hour).putInt("morning_time_minute", minute).commit()
            receive(MedicationTimeSlot.MORNING)
            assertTrue(alarms().isEmpty()); assertTrue(manager.activeNotifications.isEmpty())
            assertEquals(hour, preferences.getInt("morning_time_hour", -2))
        }
    }
    @Test fun allSlotsPostGenericImmutableNotificationsAndScheduleNextOccurrence() {
        configure()
        MedicationTimeSlot.values().forEach { slot ->
            receive(slot); val notification = posted(slot.requestCode)
            assertEquals(Notification.CATEGORY_REMINDER, notification.category)
            assertTrue(notification.flags and Notification.FLAG_AUTO_CANCEL != 0)
            assertEquals(context.getString(R.string.medication_reminder_text, context.getString(slot.title)), notification.extras.getString(Notification.EXTRA_TEXT))
            if (Build.VERSION.SDK_INT >= 31) assertTrue(notification.contentIntent.isImmutable)
        }
        assertEquals(3, alarms().size); assertTrue(alarms().all { it > Instant.now().toEpochMilli() })
    }
    @Test fun clearCancelsAlarmAndDisplayedNotificationWithoutChangingOtherSlots() {
        configure(); receive(MedicationTimeSlot.MORNING); posted(100)
        MedicationReminders.clear(context, MedicationTimeSlot.MORNING); posted(100, removed = true)
        assertEquals(2, alarms().size); assertFalse(preferences.contains("morning_time_hour"))
        assertEquals(12, MedicationReminders.hour(context, MedicationTimeSlot.NOON))
        receive(MedicationTimeSlot.MORNING); assertTrue(manager.activeNotifications.none { it.id == 100 })
    }
    @Test fun oldTimeSnapshotDoesNotNotifyAfterRescheduling() {
        MedicationReminders.save(context, MedicationTimeSlot.MORNING, 9, 35)
        NotificationReceiver().onReceive(context, Intent().putExtra("requestCode", 100).putExtra("reminder_hour", 8).putExtra("reminder_minute", 15))
        assertEquals(1, alarms().size); assertTrue(manager.activeNotifications.isEmpty())
        assertEquals(9, preferences.getInt("morning_time_hour", -1))
    }
    @Test fun scheduledPendingIntentCarriesCurrentSnapshot() {
        MedicationReminders.save(context, MedicationTimeSlot.MORNING, 9, 35)
        val pending = PendingIntent.getBroadcast(context, 100, Intent(context, NotificationReceiver::class.java), PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)
        assertNotNull(pending); pending.send(); posted(100)
    }
    @Test fun deniedRuntimePermissionStillSchedulesNextOccurrence() {
        configure()
        val denied = object : ContextWrapper(context) {
            override fun checkSelfPermission(permission: String): Int = if (permission == Manifest.permission.POST_NOTIFICATIONS) PackageManager.PERMISSION_DENIED else super.checkSelfPermission(permission)
        }
        if (Build.VERSION.SDK_INT >= 33) NotificationReceiver().onReceive(denied, Intent().putExtra("requestCode", 100))
        assertEquals(3, alarms().size); assertTrue(manager.activeNotifications.isEmpty())
    }
    @Test fun channelIsCreatedOnceWithoutOverwritingExistingSettings() {
        MedicationReminders.createChannel(context)
        val before = manager.getNotificationChannel(MedicationReminders.CHANNEL_ID)
        MedicationReminders.createChannel(context)
        val after = manager.getNotificationChannel(MedicationReminders.CHANNEL_ID)
        assertEquals(before.importance, after.importance); assertEquals(before.sound, after.sound)
        assertEquals(before.vibrationPattern?.toList(), after.vibrationPattern?.toList())
    }
    @Test fun restoreReceiverIsPrivateAndAllSystemActionsAreRegistered() {
        val component = ComponentName(context, MedicationReminderRestoreReceiver::class.java)
        assertFalse(context.packageManager.getReceiverInfo(component, 0).exported)
        assertFalse(context.packageManager.getReceiverInfo(ComponentName(context, NotificationReceiver::class.java), 0).exported)
        for (action in listOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED, AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED)) {
            assertTrue(context.packageManager.queryBroadcastReceivers(Intent(action).setPackage(context.packageName), 0).any { it.activityInfo.name == component.className })
        }
    }
}
