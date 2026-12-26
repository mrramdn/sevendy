package io.github.mrramdn.sevendy.form

import io.github.mrramdn.sevendy.core.Agenda
import io.github.mrramdn.sevendy.core.Clash
import io.github.mrramdn.sevendy.core.Event
import io.github.mrramdn.sevendy.core.EventForm
import io.github.mrramdn.sevendy.core.Kind
import io.github.mrramdn.sevendy.core.ReminderRules
import io.github.mrramdn.sevendy.core.Term
import io.github.mrramdn.sevendy.core.WeeklyClass
import io.github.mrramdn.sevendy.core.clashIn
import io.github.mrramdn.sevendy.core.classDay
import io.github.mrramdn.sevendy.core.isOver
import io.github.mrramdn.sevendy.core.sessionOn
import io.github.mrramdn.sevendy.details.reminderText
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters

/** The four kinds that can be picked. A meeting from a message is an "Acara" like any other. */
val Kind.asPicked: Kind get() = if (this == Kind.MEETING) Kind.OTHER else this

/** With [setsWeekly] a class comes back every week by itself, and anything else does not. */
fun EventForm.withKind(new: Kind, setsWeekly: Boolean): EventForm {
    // A meeting stays a meeting when "Acara" is tapped again.
    if (new == kind.asPicked) return this
    val changed = copy(kind = new)
    return if (setsWeekly) changed.withWeekly(new == Kind.CLASS) else changed
}

/** The day that was picked already is the first guess for the day of the week. */
fun EventForm.withWeekly(isOn: Boolean): EventForm =
    copy(isWeekly = isOn, weekdays = if (isOn) weekdays.ifEmpty { setOfNotNull(date?.dayOfWeek) } else weekdays)

/**
 * The end moves along with the start, so that it takes as long as before. Without a start [minutes] counts, how long
 * the one before it took, and an end that is still empty then stays so when the start is picked once more.
 */
fun EventForm.withStart(new: LocalTime, minutes: Int?): EventForm {
    val (from, to) = start to end
    val newEnd = when {
        from != null && to != null -> to.plus(Duration.between(from, new))
        from == null && to == null && minutes != null -> new.plusMinutes(minutes.toLong())
        else -> to
    }
    return copy(start = new, end = newEnd)
}

/** What is worth saying about the time. It never holds up saving. */
data class TimeNotes(
    val endsNextDay: Boolean = false,
    val isOver: Boolean = false,
    val clash: Clash? = null,
)

/** What is edited does not stand in its own way: the entry [entryId], or the weekly class [classId]. */
fun EventForm.timeNotes(agenda: Agenda, now: LocalDateTime, entryId: Long = 0, classId: Long = 0): TimeNotes {
    if (comesBack) {
        val others = agenda.timetable.classes.filter { it.id != classId && it.lastDay >= now.toLocalDate() }
        return TimeNotes(endsNextDay, clash = onlyTime.clashInWeek(others, now.toLocalDate()))
    }
    val event = onlyTime.toEvent(before = null) ?: return TimeNotes(endsNextDay)
    return TimeNotes(endsNextDay, event.isOver(now), event.clashIn(agenda.events.filter { it.id != entryId }))
}

/**
 * When the app would remind of a task that is saved now: "Kamis 19.00 dan Jumat 19.59". Empty as long as it has no day,
 * and for everything that is no task. [before] is the one that is edited.
 */
fun EventForm.reminders(before: Event?, now: LocalDateTime): String {
    val event = if (isDeadline) onlyTime.toEvent(before) else null
    return event?.let { reminderText(it.copy(savedAt = now), now, ReminderRules()) }.orEmpty()
}

/** The time can be judged before the name is there, and while the link is only half typed. */
private val EventForm.onlyTime: EventForm get() = copy(title = title.ifBlank { "-" }, link = "")

/** Only with other weekly classes. Something that comes once can stand in the way of one week, but not of a class. */
private fun EventForm.clashInWeek(others: List<WeeklyClass>, today: LocalDate): Clash? =
    toClasses(before = null, Term.from(today)).firstNotNullOfOrNull { new ->
        val day = today.with(TemporalAdjusters.nextOrSame(new.weekday))
        new.sessionOn(day).clashIn(others.filter { it.weekday == new.weekday }.map { it.sessionOn(day) })
    }

/**
 * The first day on which "Seterusnya" counts: that of the session [opened], or the new [weekday] in the same week, if
 * the class is held in all of that week. A session that was moved before counts for the day the timetable has for it.
 */
fun Agenda.firstDayOf(opened: EventForm, weekday: DayOfWeek): LocalDate? {
    val session = events.find { it.classDay != null && formFor(it) == opened }
    val day = (session?.classDay ?: opened.date)?.with(weekday)
    val begin = session?.let { classOf(it) }?.firstDay
    return if (day != null && begin != null && day < begin) day.plusWeeks(1) else day
}
