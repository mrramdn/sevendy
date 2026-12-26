package io.github.mrramdn.sevendy.remind

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.core.os.bundleOf
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.DueReminder
import io.github.mrramdn.sevendy.core.Event
import io.github.mrramdn.sevendy.core.Kind
import io.github.mrramdn.sevendy.core.Notice
import io.github.mrramdn.sevendy.core.Wording
import io.github.mrramdn.sevendy.core.endsAt
import io.github.mrramdn.sevendy.main.MainActivity
import io.github.mrramdn.sevendy.ui.hasLargeText
import java.time.Duration
import java.time.LocalDateTime

/** The [stamp] of each entry a reminder on the screen was made for. */
private const val EXTRA_STAMPS = "stamps"

/** So many lines leave room for a long one, and for what to bring, before Android cuts the notification off. */
private const val MOST_ENTRIES = 5
private const val MOST_ENTRIES_LARGE = 2

/** No entry, session of a class or evening has this number. */
private const val TEST_NUMBER = 0

object Notifications {

    /** The id of the event it is about, a Long. */
    const val EXTRA_EVENT_ID = "event_id"

    internal const val EVENING_CHANNEL = "evening"
    internal const val SAME_DAY_CHANNEL = "same_day"
    internal val CHANNELS = listOf(EVENING_CHANNEL, SAME_DAY_CHANNEL)

    /** After the first time only the user can change how loud a channel is. */
    fun createChannels(context: Context) {
        val evening = context.getString(R.string.evening_channel)
        val sameDay = context.getString(R.string.same_day_channel)
        manager(context).createNotificationChannels(
            listOf(
                NotificationChannel(EVENING_CHANNEL, evening, NotificationManager.IMPORTANCE_DEFAULT),
                NotificationChannel(SAME_DAY_CHANNEL, sameDay, NotificationManager.IMPORTANCE_HIGH),
            ),
        )
    }

    /** False when the user did not allow them, or switched all of them off. */
    fun areOn(context: Context): Boolean = manager(context).areNotificationsEnabled()

    /** False when Android would drop what is shown in this channel. */
    fun isOn(context: Context, channel: String): Boolean =
        areOn(context) &&
            manager(context).getNotificationChannel(channel)?.importance != NotificationManager.IMPORTANCE_NONE

    /** Takes away the reminders of entries that are gone, done, over, or changed since. */
    fun clearOutdated(context: Context, upcoming: List<Event>, now: LocalDateTime) {
        for (shown in manager(context).activeNotifications) {
            // The test reminder has no stamps and stays until the user takes it away.
            val stamps = shown.notification.extras.getStringArray(EXTRA_STAMPS) ?: continue
            val left = stillTrue(stamps.toList(), upcoming)
            if (left.size == stamps.size) continue

            val evening = eveningWith(left)
            // An evening that is still one replaces itself. A single entry has another number.
            if (evening !is Notice.Evening) manager(context).cancel(shown.id)
            if (evening != null) show(context, evening, now, isSilent = true)
        }
    }

    fun clearAll(context: Context) {
        manager(context).cancelAll()
    }

    fun show(context: Context, notice: Notice, now: LocalDateTime, isSilent: Boolean = false) {
        when (notice) {
            is Notice.One -> showOne(context, notice.reminder, now, isSilent)
            is Notice.Evening -> showEvening(context, notice, now, isSilent)
        }
    }

    /** For the settings screen, to see and hear a reminder without waiting for one. */
    fun showTest(context: Context) {
        val title = context.getString(R.string.test_title)
        val text = context.getString(R.string.test_text)
        val test = builder(context, SAME_DAY_CHANNEL, title, text)
            .setContentIntent(openApp(context, TEST_NUMBER, eventId = null))
        manager(context).notify(TEST_NUMBER, test.build())
    }

    private fun showOne(context: Context, reminder: DueReminder, now: LocalDateTime, isSilent: Boolean) {
        val event = reminder.event
        // One number per entry: its later reminder replaces the earlier one, and each opens its own entry.
        val number = event.id.toInt()
        val channel = if (reminder.eveningBefore) EVENING_CHANNEL else SAME_DAY_CHANNEL
        val text = Wording.notificationText(reminder, now.toLocalDate())
        val builder = builder(context, channel, Wording.notificationTitle(reminder), text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openApp(context, number, event.id))
        if (event.kind == Kind.DEADLINE) {
            // No icon, because Android has not shown those since version 7.
            builder.addAction(0, context.getString(R.string.mark_done), DoneReceiver.intent(context, event.id))
        }
        notify(context, number, builder, listOf(event), now, isSilent)
    }

    private fun showEvening(context: Context, evening: Notice.Evening, now: LocalDateTime, isSilent: Boolean) {
        val number = -evening.date.toEpochDay().toInt()
        // The first reminder of a deadline that matters can still be there on its own.
        for (event in evening.events) manager(context).cancel(event.id.toInt())
        val title = Wording.eveningTitle(evening.date, now.toLocalDate())
        val most = if (context.hasLargeText) MOST_ENTRIES_LARGE else MOST_ENTRIES
        val lines = Wording.eveningLines(evening.events, most)
        val builder = builder(context, EVENING_CHANNEL, title, Wording.eveningText(evening.events))
            .setStyle(NotificationCompat.BigTextStyle().bigText(lines))
            .setContentIntent(openApp(context, number, eventId = null))
        notify(context, number, builder, evening.events, now, isSilent)
    }

    private fun notify(
        context: Context,
        number: Int,
        builder: NotificationCompat.Builder,
        events: List<Event>,
        now: LocalDateTime,
        isSilent: Boolean,
    ) {
        builder.addExtras(bundleOf(EXTRA_STAMPS to events.map { it.stamp() }.toTypedArray()))
            .setSilent(isSilent)
            // Android takes it away by itself when the last of the entries is over.
            .setTimeoutAfter(Duration.between(now, events.maxOf { it.endsAt() }).toMillis())
        manager(context).notify(number, builder.build())
    }

    /** What all of them have in common. */
    private fun builder(context: Context, channel: String, title: String, text: String): NotificationCompat.Builder {
        // On the lock screen of whoever hides private notifications: nothing about the entry itself.
        val locked = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(context.getColor(R.color.notification))
            .setContentTitle(context.getString(R.string.locked_title))
            .setContentText(context.getString(R.string.locked_text))
            .build()
        return NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(context.getColor(R.color.notification))
            .setContentTitle(title)
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(locked)
            .setAutoCancel(true)
    }

    /** Opens the entry, or Sevendy as it was without an [eventId]. */
    internal fun openApp(context: Context, number: Int, eventId: Long?): PendingIntent {
        val open = if (eventId == null) MainActivity.intent(context) else MainActivity.intent(context, eventId)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getActivity(context, number, open, flags)
    }

    private fun manager(context: Context): NotificationManager =
        context.getSystemService(NotificationManager::class.java)
}
