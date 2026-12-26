package io.github.mrramdn.sevendy.remind

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings

/** What stands in the way of reminders. */
enum class ReminderStatus {
    /** None can be shown: notifications are not allowed, or both channels are switched off. */
    NOTIFICATIONS_OFF,

    /** One of the two channels is switched off. */
    CHANNEL_OFF,

    /** Only on Android 12 and 12L: the user does not allow exact alarms, so reminders can be some minutes late. */
    INEXACT;

    /** All reminders are kept back, or one kind of them. One that comes some minutes late is still a reminder. */
    val isOff: Boolean get() = this != INEXACT

    /** The page of the phone's settings where the user can change it. */
    @SuppressLint("InlinedApi") // INEXACT only happens on Android 12, which has the page for it.
    fun settings(context: Context): Intent = when (this) {
        NOTIFICATIONS_OFF -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        CHANNEL_OFF -> Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            .putExtra(Settings.EXTRA_CHANNEL_ID, channelsThatAreOff(context).firstOrNull())
        INEXACT -> Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))
    }

    companion object {

        /** The most serious one, or null when reminders work. */
        fun of(context: Context): ReminderStatus? = when {
            channelsThatAreOff(context).size == Notifications.CHANNELS.size -> NOTIFICATIONS_OFF
            channelsThatAreOff(context).isNotEmpty() -> CHANNEL_OFF
            !canBeExact(context) -> INEXACT
            else -> null
        }

        /** All of them when notifications are not allowed. */
        private fun channelsThatAreOff(context: Context): List<String> =
            Notifications.CHANNELS.filterNot { Notifications.isOn(context, it) }

        /** Before Android 12 nobody has to ask, and from 13 on an agenda is always allowed to. */
        private fun canBeExact(context: Context): Boolean =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
    }
}
