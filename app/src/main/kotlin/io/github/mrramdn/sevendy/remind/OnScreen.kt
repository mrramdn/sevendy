package io.github.mrramdn.sevendy.remind

import io.github.mrramdn.sevendy.core.DueReminder
import io.github.mrramdn.sevendy.core.Event
import io.github.mrramdn.sevendy.core.Notice
import io.github.mrramdn.sevendy.core.Reminders

/** Goes along with a notification, to see later whether it still tells the truth. Every write gives a new savedAt. */
internal fun Event.stamp(): String = "$id $savedAt"

/** The entries a notification was made for that are still in [upcoming] exactly as they were. */
internal fun stillTrue(stamps: List<String>, upcoming: List<Event>): List<Event> =
    upcoming.filter { it.stamp() in stamps }

/** An evening without the entries it lost. With one left it is the ordinary reminder for that entry. */
internal fun eveningWith(left: List<Event>): Notice? =
    Reminders.notices(left.map { DueReminder(it, Reminders.times(it).first(), eveningBefore = true) }).firstOrNull()
