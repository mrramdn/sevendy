package io.github.mrramdn.sevendy.remind

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import io.github.mrramdn.sevendy.main.MainActivity
import java.time.LocalDateTime
import java.time.ZoneId

/** The one alarm of the app, always for the next reminder. */
object Alarms {

    /** Replaces the alarm that was set before. With null there is no alarm any more. */
    fun set(context: Context, at: LocalDateTime?) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val fire = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, ReminderReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        if (at == null) {
            alarms.cancel(fire)
            return
        }
        val millis = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        try {
            if (stopsApps(Build.MANUFACTURER)) {
                // Seen on a Xiaomi with HyperOS 4: an exact alarm waits there until somebody opens the frozen app, and
                // the kind that an alarm clock sets comes in time.
                alarms.setAlarmClock(AlarmManager.AlarmClockInfo(millis, agenda(context)), fire)
            } else {
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, fire)
            }
        } catch (e: SecurityException) {
            // On Android 12 the user can forbid exact alarms. A reminder some minutes late is better than none.
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, fire)
        }
    }

    /** The phone shows an alarm of an alarm clock as its next one, and a tap on that leads here. */
    private fun agenda(context: Context): PendingIntent =
        PendingIntent.getActivity(context, 0, MainActivity.intent(context), PendingIntent.FLAG_IMMUTABLE)
}
