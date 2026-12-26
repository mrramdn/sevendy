package io.github.mrramdn.sevendy.remind

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.database.SQLException
import io.github.mrramdn.sevendy.core.State
import io.github.mrramdn.sevendy.data.EventStore

/** "Tandai selesai" on the reminder of a deadline. */
class DoneReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(Notifications.EXTRA_EVENT_ID, 0)
        // The refresh after it takes the reminder off the screen.
        refreshReminders(context) { store -> markDone(store, id) }
    }

    private suspend fun markDone(store: EventStore, id: Long) {
        val agenda = store.agenda()
        val event = agenda.events.find { it.id == id } ?: return
        if (event.state != State.ACTIVE) return
        try {
            store.apply(agenda.finishing(event))
        } catch (e: SQLException) {
            // The phone is full. The reminder stays on the screen with its button, so nobody thinks that it was saved.
        }
    }

    companion object {

        fun intent(context: Context, eventId: Long): PendingIntent = PendingIntent.getBroadcast(
            context,
            eventId.toInt(),
            Intent(context, DoneReceiver::class.java).putExtra(Notifications.EXTRA_EVENT_ID, eventId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
