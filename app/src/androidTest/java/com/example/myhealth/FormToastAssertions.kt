package com.example.myhealth

import android.view.accessibility.AccessibilityEvent
import androidx.test.platform.app.InstrumentationRegistry

/** Observe the actual system Toast, including confirmations shown as an Activity finishes. */
object FormToastAssertions {
    @JvmStatic
    fun shown(message: Int, action: Runnable) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val expected = instrumentation.targetContext.getString(message)
        instrumentation.uiAutomation.executeAndWaitForEvent(action, { event ->
            event.eventType == AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED &&
                event.className?.toString() == "android.widget.Toast" &&
                event.text.any { it.toString() == expected }
        }, 5000)
    }
}
