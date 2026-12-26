package io.github.mrramdn.sevendy.remind

import android.content.BroadcastReceiver
import android.content.Context
import android.content.SharedPreferences
import io.github.mrramdn.sevendy.SevendyApp
import io.github.mrramdn.sevendy.campus.Whereabouts
import io.github.mrramdn.sevendy.core.Agenda
import io.github.mrramdn.sevendy.core.DueReminder
import io.github.mrramdn.sevendy.core.Reminders
import io.github.mrramdn.sevendy.core.State
import io.github.mrramdn.sevendy.core.isOver
import io.github.mrramdn.sevendy.data.EventStore
import java.time.LocalDateTime
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** From here on it is worth leaving earlier than a quarter of an hour before the class. */
private const val FAR_KILOMETRES = 3.0

private const val MINUTES_THAT_A_PLACE_HOLDS = 5L

private const val LAST_CHECKED_EVENING = "last_checked_evening"
private const val LAST_CHECKED_SAME_DAY = "last_checked_same_day"

object ReminderWork {

    private val oneAtATime = Mutex()

    /**
     * Shows what came due since the last time, takes away reminders that no longer hold and sets the next alarm.
     * Safe to call at any moment.
     */
    suspend fun refresh(context: Context) {
        // The alarm can start the app, and then both ask for this. Together they would show a reminder twice.
        oneAtATime.withLock {
            val app = context.applicationContext as SevendyApp
            val preferences = app.getSharedPreferences("reminders", Context.MODE_PRIVATE)
            val now = app.now()
            val lastChecked = LastChecked(
                evening = preferences.moment(LAST_CHECKED_EVENING) ?: now,
                sameDay = preferences.moment(LAST_CHECKED_SAME_DAY) ?: now,
            )
            val agenda = app.store.agenda().savedBefore(now.plusMinutes(1))
            val rules = app.choices.rules(agenda.timetable)
            val events = agenda.events.filter { it.state == State.ACTIVE && !it.isOver(now) }

            Notifications.clearOutdated(app, events, now)
            val eveningIsOn = Notifications.isOn(app, Notifications.EVENING_CHANNEL)
            val sameDayIsOn = Notifications.isOn(app, Notifications.SAME_DAY_CHANNEL)
            val due = lastChecked.due(events, now, rules).filter { if (it.eveningBefore) eveningIsOn else sameDayIsOn }
            for (notice in Reminders.notices(due)) {
                Notifications.show(app, notice, now)
            }
            val checked = lastChecked.movedTo(now, eveningIsOn, sameDayIsOn)
            preferences.edit()
                .putString(LAST_CHECKED_EVENING, checked.evening.toString())
                .putString(LAST_CHECKED_SAME_DAY, checked.sameDay.toString())
                .apply()
            Alarms.set(app, Reminders.next(events, now, rules))
            // Last, because it can take seconds, and some phones freeze an app five seconds after they woke it up.
            val far = if (sameDayIsOn) farAway(app, lastChecked.distanceChecks(events, now, rules)) else emptyList()
            // An answer from before the phone was frozen says nothing any more.
            if (app.now() < now.plusMinutes(MINUTES_THAT_A_PLACE_HOLDS)) {
                for (notice in Reminders.notices(far)) Notifications.show(app, notice, now)
            }
        }
    }

    /** The [checks] with how far away the phone is, or nothing when that is near enough or unknown. */
    private suspend fun farAway(app: SevendyApp, checks: List<DueReminder>): List<DueReminder> {
        val campus = app.choices.campus
        if (checks.isEmpty() || campus == null) return emptyList()
        val kilometres = Whereabouts.kilometresTo(app, campus)
        if (kilometres == null || kilometres <= FAR_KILOMETRES) return emptyList()
        return checks.map { it.copy(kilometres = kilometres.roundToInt()) }
    }
}

/**
 * Saved while the clock was ahead, an entry would lose its reminders for good, so a moment after [soon] is left out.
 * [soon] is a little later than now, for what was saved after the clock was read.
 */
private fun Agenda.savedBefore(soon: LocalDateTime): Agenda {
    fun LocalDateTime?.orNull(): LocalDateTime? = this?.takeIf { it <= soon }
    // The same for a class and its sessions, or they would no longer look like regular ones.
    val classes = timetable.classes.map { it.copy(savedAt = it.savedAt.orNull()) }
    return Agenda(events.map { it.copy(savedAt = it.savedAt.orNull()) }, timetable.copy(classes = classes))
}

private fun SharedPreferences.moment(key: String): LocalDateTime? =
    getString(key, null)?.let { LocalDateTime.parse(it) }

/**
 * For receivers: Android may stop the app when onReceive returns, unless goAsync asks it to wait for finish. [before]
 * is what has to be written first.
 */
internal fun BroadcastReceiver.refreshReminders(context: Context, before: suspend (EventStore) -> Unit = {}) {
    val pending = goAsync()
    val app = context.applicationContext as SevendyApp
    app.scope.launch {
        try {
            before(app.store)
            ReminderWork.refresh(app)
            app.widgets.redraw()
        } finally {
            pending.finish()
        }
    }
}
