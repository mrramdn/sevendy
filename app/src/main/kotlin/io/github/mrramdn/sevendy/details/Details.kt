package io.github.mrramdn.sevendy.details

import io.github.mrramdn.sevendy.core.Agenda
import io.github.mrramdn.sevendy.core.Attendance
import io.github.mrramdn.sevendy.core.Event
import io.github.mrramdn.sevendy.core.EventChange
import io.github.mrramdn.sevendy.core.EventMatcher
import io.github.mrramdn.sevendy.core.Kind
import io.github.mrramdn.sevendy.core.Look
import io.github.mrramdn.sevendy.core.Note
import io.github.mrramdn.sevendy.core.Priority
import io.github.mrramdn.sevendy.core.ReminderRules
import io.github.mrramdn.sevendy.core.Reminders
import io.github.mrramdn.sevendy.core.State
import io.github.mrramdn.sevendy.core.WeeklyClass
import io.github.mrramdn.sevendy.core.Wording
import io.github.mrramdn.sevendy.core.attendanceOf
import io.github.mrramdn.sevendy.core.canBeMissed
import io.github.mrramdn.sevendy.core.goneFrom
import io.github.mrramdn.sevendy.core.isOver
import io.github.mrramdn.sevendy.core.line
import io.github.mrramdn.sevendy.core.lookOf
import io.github.mrramdn.sevendy.core.oldHour
import io.github.mrramdn.sevendy.core.oldRoom
import io.github.mrramdn.sevendy.data.Campus
import io.github.mrramdn.sevendy.note.NoteRequest
import io.github.mrramdn.sevendy.note.noteAbout
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** What the sheet shows of one entry. A part that has nothing to say is empty or null, and gets no row. */
data class Details(
    val event: Event,
    val today: LocalDate,
    val isOver: Boolean,
    val look: Look,
    /** The colour from Timetable.colorOf. */
    val color: Int?,
    /** The course that it names. Empty when the title says it already. */
    val course: String,
    /** The course in the timetable that it belongs to. Null when that is none of this term. */
    val attendance: Attendance?,
    /** The user can say whether they were there. */
    val canBeMissed: Boolean,
    /** The note about this class, and what that begins with. Null as long as there can be none. */
    val note: NoteRequest?,
    val noteTitle: String,
    /** The day, the hour or the room it had before. */
    val before: String,
    val reminder: String,
    /** As [reminder], with the priority that has the most of them. Empty when it has no priority to choose. */
    val mostReminders: String,
    /** The weekly class, as long as this session is as every week. */
    val weekly: WeeklyClass?,
    val route: Route?,
    /** The announcements it had before, newest first. */
    val earlier: List<EventChange>,
    val action: DetailsAction?,
) {
    /** The user can say how much it matters. */
    val hasPriority: Boolean get() = event.isOpenDeadline
}

private val Event.isOpenDeadline: Boolean get() = kind == Kind.DEADLINE && state == State.ACTIVE

/** [history] has the earlier versions of [event], oldest first. */
fun Agenda.detailsOf(
    event: Event,
    history: List<EventChange>,
    now: LocalDateTime,
    rules: ReminderRules,
    campus: Campus?,
    notes: List<Note> = emptyList(),
): Details = Details(
    event = event,
    today = now.toLocalDate(),
    isOver = event.isOver(now),
    look = timetable.lookOf(event.line(), now),
    color = timetable.colorOf(event),
    course = if (EventMatcher.names(event.title, event.course)) "" else event.course,
    attendance = attendanceOf(event, now),
    canBeMissed = canBeMissed(event, now),
    note = noteAbout(event, notes, now),
    noteTitle = noteAbout(event, notes, now)?.let { request -> notes.find { it.id == request.id } }?.title.orEmpty(),
    before = before(event, history, now.toLocalDate()),
    reminder = reminderText(event, now, rules),
    mostReminders = if (event.isOpenDeadline) reminderText(event.copy(priority = Priority.HIGH), now, rules) else "",
    weekly = classOf(event).takeIf { timetable.isRegular(event) },
    // Nobody goes to what is over or cancelled.
    route = if (event.state == State.CANCELLED || event.isOver(now)) null else routeTo(event, campus),
    earlier = history.filter { it.message.isNotEmpty() }.asReversed(),
    action = actionFor(event, now),
)

/**
 * "Senin 11 Januari, 13.20, Ruang 401", without the moment or the room when that is the same as before. When only the
 * end is another one, "Senin 11 Januari, sampai 15.00".
 */
private fun Agenda.before(event: Event, history: List<EventChange>, today: LocalDate): String {
    val regular = timetable.sessionOf(event)
    val day = event.goneFrom
    val hour = regular?.let { event.oldHour(it) }.orEmpty()
    val moment = when {
        day != null -> moment(day, regular?.start ?: history.lastOrNull { it.oldDate == day }?.oldStart, today)
        regular != null && hour.isNotEmpty() -> "${Wording.date(regular.date, today)}, $hour"
        else -> ""
    }
    val place = regular?.let { event.oldRoom(it) }.orEmpty()
    return listOf(moment, place).filter { it.isNotEmpty() }.joinToString(", ").capitalized()
}

private fun moment(day: LocalDate, hour: LocalTime?, today: LocalDate): String =
    Wording.date(day, today) + if (hour == null) "" else ", ${Wording.time(hour)}"

/**
 * When the app still reminds of [event]: "Kamis 19.00 dan Jumat 09.00", or "15 menit sebelum mulai" for a class that is
 * as every week. Empty when it does not remind any more.
 */
fun reminderText(event: Event, now: LocalDateTime, rules: ReminderRules): String {
    val times = Reminders.times(event, rules).filter { it > now }
    val start = event.start
    if (times.isNotEmpty() && start != null && rules.timetable.isRegular(event)) {
        return "${Wording.duration(Duration.between(times.first(), event.date.atTime(start)))} sebelum mulai"
    }
    return Wording.list(times.map { "${Wording.day(it.toLocalDate())} ${Wording.time(it.toLocalTime())}" })
}
