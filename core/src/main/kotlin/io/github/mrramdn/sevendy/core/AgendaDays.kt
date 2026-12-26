package io.github.mrramdn.sevendy.core

import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.SortedMap

/** One line of a day in the agenda. */
data class DayLine(
    val event: Event,
    /** The hour it has on this day. For a line that [isGone] that is the old one, if it is known. */
    val start: LocalTime?,
    /** The entry was here and has moved to another day. */
    val isGone: Boolean = false,
    /** How this session of a class is in the timetable, to say what is different about it. */
    val regular: Event? = null,
) {
    /** The day it stands on. */
    val day: LocalDate get() = event.goneFrom?.takeIf { isGone } ?: event.date
}

/** The day where people still expect this entry: the one in the timetable, or the one before its last move. */
val Event.goneFrom: LocalDate? get() = (classDay ?: movedFrom).takeIf { it != date }

/**
 * What there is to see on each day from [from] to [to], in the order of the day. A class that moved stands on both
 * days, because whoever looks at the old one has to see where it went. Days without anything are not in it.
 */
fun List<Event>.byDay(from: LocalDate, to: LocalDate, timetable: Timetable): SortedMap<LocalDate, List<DayLine>> {
    val here = map { it.date to DayLine(it, it.start, regular = timetable.sessionOf(it)) }
    val gone = mapNotNull { event ->
        event.goneFrom?.let { it to DayLine(event, timetable.sessionOf(event)?.start, isGone = true) }
    }
    return (here + gone).filter { (day, _) -> day in from..to }
        .groupBy({ it.first }, { it.second })
        .mapValues { (_, lines) -> lines.sortedWith(compareBy({ it.start ?: LocalTime.MAX }, { it.event.id })) }
        .toSortedMap()
}

/** One day of the agenda. */
data class AgendaDay(val date: LocalDate, val lines: List<DayLine>)

/** What is still to come: the first week in full, and from then on only what is not as every week. */
data class Ahead(val week: List<AgendaDay>, val later: List<AgendaDay>)

/** After this long every class comes back, and a list of them would only hide the exams. */
internal const val DAYS_IN_FULL = 7L

fun Timetable.ahead(agenda: List<Event>, now: LocalDateTime): Ahead {
    val today = now.toLocalDate()
    // Something that began yesterday evening can still be going on.
    val days = agenda.byDay(today.minusDays(1), LocalDate.MAX, this).mapValues { (day, lines) ->
        lines.filter { it.event.state != State.DONE && (if (it.isGone) day >= today else !it.event.isOver(now)) }
    }
    val week = (-1 until DAYS_IN_FULL).map { today.plusDays(it) }.map { AgendaDay(it, days[it].orEmpty()) }
    val later = days.filterKeys { it >= today.plusDays(DAYS_IN_FULL) }
        .map { (day, lines) -> AgendaDay(day, lines.filterNot { it.isGone || isRegular(it.event) }) }
    return Ahead(
        // Today and tomorrow are there without anything as well, because that is an answer too.
        week = week.filter { it.lines.isNotEmpty() || it.date == today || it.date == today.plusDays(1) },
        later = later.filter { it.lines.isNotEmpty() },
    )
}

/** For a deadline that is over, and that nobody ticked off. */
const val OVERDUE = "Sudah lewat batas"

/**
 * "Selesai 28 menit lagi" for every line of [day] that is going on, and "Mulai 48 menit lagi" for the first one that is
 * still to begin, by the id of the entry. [OVERDUE] for what should have been handed in by now.
 */
fun timeLeft(day: AgendaDay, now: LocalDateTime): Map<Long, String> {
    val overdue = day.lines.map { it.event }.filter { it.isOverdue(now) }.associate { it.id to OVERDUE }
    return overdue + timeLeftToAttend(day, now)
}

private fun timeLeftToAttend(day: AgendaDay, now: LocalDateTime): Map<Long, String> {
    val toAttend = day.lines.map { it.event }
        .filter { it.date == day.date && it.state == State.ACTIVE && it.kind != Kind.DEADLINE && it.start != null }
    val (begun, ahead) = toAttend.partition { it.date.atTime(it.start) <= now }
    val going = begun.filterNot { it.isOver(now) }.associate { event ->
        // Without an end nobody knows how long it still takes.
        val left = if (event.hasOwnEnd) Wording.duration(Duration.between(now, event.endsAt())) else null
        event.id to if (left == null) "Sedang berlangsung" else "Selesai $left lagi"
    }
    val next = ahead.firstOrNull()?.takeIf { it.date == now.toLocalDate() } ?: return going
    return going + (next.id to "Mulai ${Wording.duration(Duration.between(now, next.date.atTime(next.start)))} lagi")
}

/** In the words of students, on the block of a class and on the page of a course. */
const val ATTENDED = "Masuk"
const val MISSED = "Tidak masuk"

/**
 * What happened to a line, when something did: "Pindah ke Jumat 8, 13.00", "Tadinya Senin 11", "Batal". For a session
 * that is still on its own day "Tadinya 13.20, Ruang 401", or only one of the two, see [oldHour] and [oldRoom].
 */
fun DayLine.news(): String {
    val from = event.goneFrom
    val before = if (from == null) oldHourAndRoom() else Wording.nearDate(from, event.date)
    return when {
        // On the old day as well, or somebody goes to the new one.
        event.state == State.CANCELLED -> "Batal"
        isGone -> {
            val hour = if (event.start == null) "" else ", ${Wording.time(event.start)}"
            "Pindah ke ${Wording.nearDate(event.date, from ?: event.date)}$hour"
        }
        event.state == State.MISSED -> MISSED
        before.isNotEmpty() -> "Tadinya $before"
        else -> ""
    }
}

/** Only what is another one now. */
private fun DayLine.oldHourAndRoom(): String {
    if (regular == null) return ""
    return listOf(event.oldHour(regular), event.oldRoom(regular)).filter { it.isNotEmpty() }.joinToString(", ")
}

/** "13.20", "sampai 15.00" when only the end is another one than that of the [regular] session, or empty. */
fun Event.oldHour(regular: Event): String {
    val oldEnd = regular.end.takeIf { regular.hasOwnEnd && it != end }
    return when {
        start != regular.start -> regular.start?.let { Wording.time(it) }.orEmpty()
        oldEnd != null -> "sampai ${Wording.time(oldEnd)}"
        else -> ""
    }
}

/** "Ruang 401", "tanpa ruang" when the [regular] session has none, or empty when it is the same room. */
fun Event.oldRoom(regular: Event): String =
    if (place == regular.place) "" else regular.place.ifEmpty { "tanpa ruang" }

/** The lines that are not as every week, for the calendar of a month: exams first, because those must not be missed. */
fun Timetable.special(lines: List<DayLine>): List<DayLine> =
    lines.filterNot { isRegular(it.event) }.sortedBy { it.event.kind.weight() }

private fun Kind.weight(): Int = when (this) {
    Kind.EXAM -> 0
    Kind.DEADLINE -> 1
    Kind.CLASS -> 2
    Kind.MEETING, Kind.OTHER -> 3
}

private val EXAMS = listOf("UTS", "UAS", "Kuis")

/** One word for a line, short enough for the calendar of a month. */
fun DayLine.label(): String {
    val words = event.title.split(' ', '-', '/')
    return when {
        event.state == State.CANCELLED -> "Batal"
        isGone -> "Pindah"
        else -> when (event.kind) {
            Kind.EXAM -> EXAMS.find { exam -> words.any { it.equals(exam, ignoreCase = true) } } ?: "Ujian"
            Kind.DEADLINE -> "Tugas"
            Kind.CLASS -> "Ganti"
            Kind.MEETING -> "Rapat"
            Kind.OTHER -> "Acara"
        }
    }
}

/** How strongly an entry is drawn. */
enum class Look {
    /** As every week, or something of your own. */
    QUIET,

    /** What needs attention: an exam, a deadline, or a class that is not as every week. */
    STRONG,

    /** Over, or handed in. */
    PAST,

    /** Cancelled, or gone to another day. */
    OFF,

    /** Not certain yet: it waits for an answer of the user. */
    UNSURE,
}

fun Timetable.lookOf(line: DayLine, now: LocalDateTime): Look {
    val event = line.event
    return when {
        line.isGone || event.state == State.CANCELLED -> Look.OFF
        event.state == State.DONE || event.state == State.MISSED -> Look.PAST
        // Nobody ticked it off, so it still has to be done, however late it is.
        event.kind == Kind.DEADLINE -> Look.STRONG
        event.isOver(now) -> Look.PAST
        event.kind == Kind.EXAM -> Look.STRONG
        event.kind == Kind.CLASS && !isRegular(event) -> Look.STRONG
        else -> Look.QUIET
    }
}
