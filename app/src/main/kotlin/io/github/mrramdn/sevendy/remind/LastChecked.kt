package io.github.mrramdn.sevendy.remind

import io.github.mrramdn.sevendy.core.DueReminder
import io.github.mrramdn.sevendy.core.Event
import io.github.mrramdn.sevendy.core.ReminderRules
import io.github.mrramdn.sevendy.core.Reminders
import java.time.LocalDateTime

/**
 * Up to when the reminders were shown. Each channel has its own moment, because the user can switch off one of them:
 * its reminders have to wait then, and the other ones must not come twice.
 */
internal data class LastChecked(val evening: LocalDateTime, val sameDay: LocalDateTime) {

    /** What came due since then. */
    fun due(events: List<Event>, now: LocalDateTime, rules: ReminderRules = ReminderRules()): List<DueReminder> =
        Reminders.due(events, minOf(evening, sameDay), now, rules)
            .filter { it.at > if (it.eveningBefore) evening else sameDay }

    /** The classes to look for how far away the phone is, unless their own reminder has come as well. */
    fun distanceChecks(events: List<Event>, now: LocalDateTime, rules: ReminderRules): List<DueReminder> {
        val reminded = due(events, now, rules).map { it.event.id }
        return Reminders.distanceChecks(events, sameDay, now, rules).filter { it.event.id !in reminded }
    }

    /** A channel that is switched off stays where it is, so what is still ahead comes once it is on again. */
    fun movedTo(now: LocalDateTime, eveningIsOn: Boolean, sameDayIsOn: Boolean): LastChecked =
        LastChecked(if (eveningIsOn) now else evening, if (sameDayIsOn) now else sameDay)
}
