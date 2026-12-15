package com.example.myhealth.time

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/** Watches only a resumed view: midnight, clock changes, timezone changes and returning to the app. */
class DayChangeObserver private constructor(private val context: Context, private val changed: Runnable) : DefaultLifecycleObserver {
    private val handler = Handler(Looper.getMainLooper())
    private var registered = false
    private val midnight = Runnable { check() }
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) { check() }
    }
    private fun check() {
        changed.run()
        handler.removeCallbacks(midnight)
        val now = Instant.now()
        val zone = ZoneId.systemDefault()
        val next = now.atZone(zone).toLocalDate().plusDays(1).atStartOfDay(zone).toInstant()
        handler.postDelayed(midnight, Duration.between(now, next).toMillis().coerceAtLeast(1))
    }
    override fun onResume(owner: LifecycleOwner) {
        if (!registered) {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
                addAction(Intent.ACTION_DATE_CHANGED)
            }
            ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            registered = true
        }
        check()
    }
    override fun onPause(owner: LifecycleOwner) {
        handler.removeCallbacks(midnight)
        if (registered) { context.unregisterReceiver(receiver); registered = false }
    }
    override fun onDestroy(owner: LifecycleOwner) { onPause(owner) }
    companion object {
        @JvmStatic fun bind(fragment: Fragment, changed: Runnable) {
            val context = fragment.requireContext().applicationContext
            fragment.viewLifecycleOwner.lifecycle.addObserver(DayChangeObserver(context, changed))
        }
    }
}
