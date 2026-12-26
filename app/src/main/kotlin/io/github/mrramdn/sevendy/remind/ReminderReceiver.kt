package io.github.mrramdn.sevendy.remind

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Wakes up when the alarm of [Alarms] goes off. */
class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        refreshReminders(context)
    }
}
