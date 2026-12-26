package io.github.mrramdn.sevendy.core

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit

/** What became of one class. A cancelled one counts for nobody, and one that is still [AHEAD] not yet. */
enum class Presence { ATTENDED, MISSED, CANCELLED, AHEAD }

data class Session(val event: Event, val presence: Presence)

/** One course of a term with all its classes, the first one first. */
data class Attendance(
    /** The number of its first class of the week. */
    val classId: Long,
    val course: String,
    val color: Int?,
    val sessions: List<Session>,
) {
    val missed: Int get() = sessions.count { it.presence == Presence.MISSED }

    /** The classes that are over, with or without the user. */
    val held: Int get() = missed + sessions.count { it.presence == Presence.ATTENDED }

    /** "2 dari 5 tidak masuk". Nothing for somebody who never missed one. */
    val words: String get() = if (missed == 0) "" else "$missed dari $held tidak masuk"

    /** For a screen reader, that says nothing about the squares. */
    val spoken: String get() = when {
        held == 0 -> "$course, belum ada kelas"
        missed == 0 -> "$course, masuk $held dari $held kelas"
        else -> "$course, $words"
    }
}

/** "3 dari 34 kelas tidak masuk", of all courses together. */
fun List<Attendance>.words(): String {
    val missed = sumOf { it.missed }
    return if (missed == 0) "" else "$missed dari ${sumOf { it.held }} kelas tidak masuk"
}

/** Somebody was there as long as they do not say that they were not. */
private fun Event.presence(now: LocalDateTime): Presence = when {
    state == State.CANCELLED -> Presence.CANCELLED
    state == State.MISSED -> Presence.MISSED
    isOver(now) -> Presence.ATTENDED
    else -> Presence.AHEAD
}

/** Without an hour that is the whole day. */
internal fun Event.hasBegun(now: LocalDateTime): Boolean = date.atTime(start ?: LocalTime.MIN) <= now

/** True for a class of a course, from its start on. A cancelled one was held for nobody. */
fun Agenda.canBeMissed(event: Event, now: LocalDateTime): Boolean =
    isOfCourse(event) && event.state != State.CANCELLED && (event.state == State.MISSED || event.hasBegun(now))

internal fun Agenda.isOfCourse(event: Event): Boolean =
    (event.classId != null || event.kind == Kind.CLASS) && timetable.courseOf(event) != null

/** When each lecture is held, by its number: from its first day to its last one, whatever changed in between. */
private fun Timetable.daysOfLectures(): Map<Long, Term> =
    classes.filter { it.isLecture }.groupBy { it.id }.mapValues { (_, parts) -> parts.days() }

/** How long it still takes until this term, or how long ago it ended. Zero while it goes on. */
private fun Term.daysTo(day: LocalDate): Long =
    maxOf(0, ChronoUnit.DAYS.between(day, firstDay), ChronoUnit.DAYS.between(lastDay, day))

/**
 * The term that goes on [today], or else the nearest one. In the weeks of the exams that is the one that has just
 * ended, and there the count matters most, although the next timetable is often saved by then.
 */
private fun Timetable.termOn(today: LocalDate): Term? {
    val lectures = daysOfLectures().values
    val nearest = lectures.minWithOrNull(compareBy({ it.daysTo(today) }, { it.lastDay })) ?: return null
    val held = lectures.filter {
        it.daysTo(today) == nearest.daysTo(today) && it.firstDay <= nearest.lastDay && it.lastDay >= nearest.firstDay
    }
    return Term(held.minOf { it.firstDay }, held.maxOf { it.lastDay })
}

/** This says to which term a class belongs, because two terms can share a few days at their ends. */
private val Term.middle: LocalDate get() = firstDay.plusDays(ChronoUnit.DAYS.between(firstDay, lastDay) / 2)

/** With only the lectures of [term], because a course can be taken once more in a later one. */
private fun Timetable.lecturesOf(term: Term): Timetable {
    val ids = daysOfLectures().filterValues { it.middle in term.firstDay..term.lastDay }.keys
    return copy(classes = classes.filter { it.isLecture && it.id in ids })
}

private val ORDER_OF_WEEK = compareBy<WeeklyClass>({ it.weekday }, { it.start ?: LocalTime.MAX }, { it.id })

/**
 * The courses of this term in the order of the week, so that each keeps its place. A lecture and the lab of the same
 * course have names of their own and are counted apart, because the campus does that too.
 */
fun Agenda.attendance(now: LocalDateTime): List<Attendance> =
    timetable.termOn(now.toLocalDate())?.let { attendance(it, now) }.orEmpty()

private fun Agenda.attendance(term: Term, now: LocalDateTime): List<Attendance> {
    val table = timetable.lecturesOf(term)
    val lectures = table.classes.lastParts()
    // The last lecture is sometimes made up for in the weeks after the term, but not in the next one.
    val next = timetable.daysOfLectures().values.filter { it.middle > term.lastDay }.minOfOrNull { it.firstDay }
    val days = term.firstDay..(next?.minusDays(1) ?: LocalDate.MAX)
    val sessions = events
        .filter { it.classId != null || it.kind == Kind.CLASS && it.date in days }
        .groupBy { event -> table.courseOf(event)?.let { lectures[it.id] }?.name?.lowercase() }
    return lectures.values.sortedWith(ORDER_OF_WEEK).distinctBy { it.name.lowercase() }.map { lecture ->
        val own = sessions[lecture.name.lowercase()].orEmpty()
        Attendance(lecture.id, lecture.name, lecture.color, own.map { Session(it, it.presence(now)) })
    }
}

/** What the page about one course shows. */
data class Course(
    val attendance: Attendance,
    /** How it is every week, in the order of the week. */
    val classes: List<WeeklyClass>,
    /** What is not as every week, and deadlines, without an end to it. */
    val toRemember: List<DayLine>,
)

/** The course of the class with this number, in the term of that class. Null when it is gone, or is no lecture. */
fun Agenda.course(classId: Long, now: LocalDateTime): Course? {
    val days = timetable.daysOfLectures()[classId] ?: return null
    val term = timetable.termOn(days.middle) ?: return null
    val lectures = timetable.lecturesOf(term).classes.lastParts()
    val name = lectures.getValue(classId).name
    val attendance = attendance(term, now).find { it.course.equals(name, ignoreCase = true) } ?: return null
    return Course(
        attendance = attendance,
        classes = lectures.values.filter { it.name.equals(name, ignoreCase = true) }.sortedWith(ORDER_OF_WEEK),
        // On its new day a class that moved says where it was, and that is enough here.
        toRemember = toRemember(now).filter { !it.isGone && courseNameOf(it.event).equals(name, ignoreCase = true) },
    )
}

/** The course that [event] belongs to, with all its classes. Null when it belongs to none. */
fun Agenda.attendanceOf(event: Event, now: LocalDateTime): Attendance? =
    timetable.courseOf(event)?.let { course(it.id, now) }?.attendance

/** "Senin 13.20 sampai 15.00, Ruang 401", without what nobody filled in. */
fun WeeklyClass.inWords(): String {
    val session = sessionOn(firstDay)
    val place = place.ifEmpty { if (link.isEmpty()) "" else "online" }
    val moment = "${Wording.day(weekday)} ${Wording.spokenHours(session)}".trim()
    return if (place.isEmpty()) moment else "$moment, $place"
}

/** What the course of [event] is called now, so that its notes can be found. Null when it belongs to none. */
fun Agenda.courseNameOf(event: Event): String? =
    timetable.courseOf(event)?.let { timetable.classes.lastParts()[it.id] }?.name

/** After a lecture somebody still writes down what was said at the end. */
private const val HOURS_TO_NOTE = 1L

/**
 * The lecture that a note is about which is begun [now], if there is one: it goes on, or has just ended. With a
 * [course] only one of that.
 */
fun Agenda.lectureToNote(now: LocalDateTime, course: String? = null): Event? = events
    .filter { it.state == State.ACTIVE && it.hasBegun(now) && now < it.endsAt().plusHours(HOURS_TO_NOTE) }
    .filter { isOfCourse(it) && (course == null || courseNameOf(it).equals(course, ignoreCase = true)) }
    .maxByOrNull { it.endsAt() }
