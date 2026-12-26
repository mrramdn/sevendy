package io.github.mrramdn.sevendy.widget

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.mrramdn.sevendy.SevendyApp
import io.github.mrramdn.sevendy.remind.Notifications
import io.github.mrramdn.sevendy.remind.refreshReminders

private const val DONE = "io.github.mrramdn.sevendy.DONE"
private const val OPEN_AGAIN = "io.github.mrramdn.sevendy.OPEN_AGAIN"

/** The check of a task in the widget "Tugas". It also works while the app is not running. */
class CheckReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(Notifications.EXTRA_EVENT_ID, 0)
        val widgets = (context.applicationContext as SevendyApp).widgets
        refreshReminders(context) {
            widgets.check(id, isDone = intent.action == DONE)
            // Not after the reminders: looking for the phone can take them seconds.
            widgets.redraw()
        }
    }

    companion object {

        /** The two actions are two intents for Android, so a widget that is older still asks for what it shows. */
        fun intent(context: Context, eventId: Long, isDone: Boolean): PendingIntent = PendingIntent.getBroadcast(
            context,
            eventId.toInt(),
            Intent(context, CheckReceiver::class.java)
                .setAction(if (isDone) DONE else OPEN_AGAIN)
                .putExtra(Notifications.EXTRA_EVENT_ID, eventId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
