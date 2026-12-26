package io.github.mrramdn.sevendy.remind

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Sets the alarm again after the phone restarts, the app is updated, or the clock or time zone changes. Android forgets
 * alarms in the first case, and in the last one the alarm would go off at the wrong hour.
 */
class SystemReceiver : BroadcastReceiver() {

    @SuppressLint("UnsafeProtectedBroadcastReceiver") // Not exported, so nobody else can send it anything.
    override fun onReceive(context: Context, intent: Intent) {
        refreshReminders(context)
    }
}
