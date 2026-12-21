package com.example.myhealth.testing

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow

/** Debug-only event observer; device checks disable it before killing the app process. */
class ReminderTestListener : NotificationListenerService() {
    override fun onListenerConnected() { connected.value = true }
    override fun onListenerDisconnected() { connected.value = false }
    override fun onNotificationPosted(notification: StatusBarNotification) {
        if (notification.packageName == packageName) events.trySend(Event(notification, false))
    }
    override fun onNotificationRemoved(notification: StatusBarNotification) {
        if (notification.packageName == packageName) events.trySend(Event(notification, true))
    }
    data class Event(val notification: StatusBarNotification, val removed: Boolean)
    companion object {
        val connected = MutableStateFlow(false)
        val events = Channel<Event>(Channel.UNLIMITED)
    }
}
