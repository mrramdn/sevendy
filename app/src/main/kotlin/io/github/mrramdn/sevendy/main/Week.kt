package io.github.mrramdn.sevendy.main

import io.github.mrramdn.sevendy.core.Agenda
import io.github.mrramdn.sevendy.core.DayLine
import io.github.mrramdn.sevendy.core.Kind
import io.github.mrramdn.sevendy.core.Look
import io.github.mrramdn.sevendy.core.OVERDUE
import io.github.mrramdn.sevendy.core.WeekBlock
import io.github.mrramdn.sevendy.core.Wording
import io.github.mrramdn.sevendy.core.blocksOf
import io.github.mrramdn.sevendy.core.byDay
import io.github.mrramdn.sevendy.core.isOverdue
import io.github.mrramdn.sevendy.core.lookOf
import io.github.mrramdn.sevendy.core.monday
import io.github.mrramdn.sevendy.core.text
import io.github.mrramdn.sevendy.core.weekDays
import io.github.mrramdn.sevendy.core.withoutHour
import java.time.LocalDate
import java.time.LocalDateTime

/** These hours are always there, so that an empty week looks like a week too. */
private const val FIRST_HOUR = 7
private const val LAST_HOUR = 17

/** One entry on one day of the week, as it is drawn. */
data class WeekEntry(
    val day: LocalDate,
    val line: DayLine,
    val look: Look,
    val color: Int?,
    val isOverdue: Boolean = false,
) {
    val title: String get() = line.event.title

    /** Where it was, it is not any more. */
    val place: String get() = if (line.isGone) "" else line.event.place

    /** "Senin, Statistika, 09.20 sampai 11.00, Ruang 305" */
    val spoken: String get() = "${Wording.day(day)}, ${line.text(left = if (isOverdue) OVERDUE else "").spoken}"
}

/** One column. [above] has no place between the hours, and [between] has one. */
data class WeekDay(val date: LocalDate, val above: List<WeekEntry>, val between: List<Pair<WeekBlock, WeekEntry>>)

/** Everything that one page shows, except the present time. The hours are whole ones. */
data class Week(
    val days: List<WeekDay>,
    val today: LocalDate,
    val firstHour: Int,
    val lastHour: Int,
    /** The one to begin with, so without a button back to it. */
    val isFirst: Boolean,
) {
    val monday: LocalDate get() = days.first().date

    /** Not on a free weekend: then this week is over. */
    val isThisWeek: Boolean get() = days.any { it.date == today }
    val hasAbove: Boolean get() = days.any { it.above.isNotEmpty() }
    val hasOnlyDeadlinesAbove: Boolean
        get() = hasAbove && days.all { day -> day.above.all { it.line.event.kind == Kind.DEADLINE } }
}

/** The Monday of the week to begin with. That is the coming one when today, in a free weekend, has no column. */
fun Agenda.firstWeek(today: LocalDate): LocalDate {
    val monday = today.monday()
    val days = weekDays(today, events.byDay(monday, monday.plusDays(6), timetable))
    return if (today in days) monday else monday.plusWeeks(1)
}

fun Agenda.weekOf(monday: LocalDate, now: LocalDateTime): Week {
    val lines = events.byDay(monday, monday.plusDays(6), timetable)
    val days = weekDays(monday, lines).map { date ->
        val ofDay = lines[date].orEmpty()
        fun entry(line: DayLine): WeekEntry {
            val (look, color) = timetable.lookOf(line, now) to timetable.colorOf(line.event)
            return WeekEntry(date, line, look, color, line.event.isOverdue(now))
        }
        WeekDay(
            date = date,
            above = withoutHour(date, ofDay).map { entry(it) },
            between = blocksOf(date, ofDay).map { it to entry(it.line) },
        )
    }
    val blocks = days.flatMap { it.between }.map { (block, _) -> block }
    return Week(
        days = days,
        today = now.toLocalDate(),
        firstHour = minOf(FIRST_HOUR, blocks.minOfOrNull { it.from / 60 } ?: FIRST_HOUR),
        lastHour = maxOf(LAST_HOUR, blocks.maxOfOrNull { (it.to + 59) / 60 } ?: LAST_HOUR),
        isFirst = monday == firstWeek(now.toLocalDate()),
    )
}
