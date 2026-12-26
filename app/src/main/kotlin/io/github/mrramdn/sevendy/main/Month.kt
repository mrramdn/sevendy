package io.github.mrramdn.sevendy.main

import io.github.mrramdn.sevendy.core.Agenda
import io.github.mrramdn.sevendy.core.AgendaDay
import io.github.mrramdn.sevendy.core.DayLine
import io.github.mrramdn.sevendy.core.Event
import io.github.mrramdn.sevendy.core.Look
import io.github.mrramdn.sevendy.core.byDay
import io.github.mrramdn.sevendy.core.isOverdue
import io.github.mrramdn.sevendy.core.lookOf
import io.github.mrramdn.sevendy.core.monday
import io.github.mrramdn.sevendy.core.special
import io.github.mrramdn.sevendy.core.timeLeft
import io.github.mrramdn.sevendy.ui.DayRow
import io.github.mrramdn.sevendy.ui.rowsOf
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/** Page 0 is a month that nobody goes back to. */
private val FIRST_MONTH = LocalDate.of(1970, 1, 1)

/** Enough for more than a century. A page is only made when it is looked at. */
const val MONTH_PAGES = 2_400

private const val MOST_PILLS = 2

fun monthPageOf(day: LocalDate): Int = ChronoUnit.MONTHS.between(FIRST_MONTH, day.withDayOfMonth(1)).toInt()

/** The first day of the month on this page. */
fun monthOf(page: Int): LocalDate = FIRST_MONTH.plusMonths(page.toLong())

/** An entry that is not as every week. */
data class MonthEntry(val line: DayLine, val look: Look, val color: Int?, val isOverdue: Boolean = false)

/** One day of the calendar. */
data class MonthDay(
    val date: LocalDate,
    val today: LocalDate,
    /** False for the days of the month before and after, which fill the first and the last week. */
    val isInMonth: Boolean,
    val isPicked: Boolean,
    /** What is as every week: a class, or something of your own such as a training. */
    val regular: List<Event>,
    val special: List<MonthEntry>,
) {
    val isToday: Boolean get() = date == today

    /** With three or more there is only room for the first one and for "+2". */
    val pills: List<MonthEntry> get() = if (special.size > MOST_PILLS) special.take(1) else special
    val more: Int get() = special.size - pills.size
}

/** One page: the calendar, and below it the rows of the day that is picked. */
data class Month(val days: List<MonthDay>, val picked: List<DayRow>)

/** The whole weeks that the month of [first] is in. */
private fun weeksOf(first: LocalDate): List<LocalDate> {
    val end = first.plusMonths(1).minusDays(1).monday().plusDays(6)
    return generateSequence(first.monday()) { it.plusDays(1) }.takeWhile { it <= end }.toList()
}

/** The month that begins on [first], with [picked] as the day to show in full. */
fun Agenda.monthOf(first: LocalDate, picked: LocalDate, now: LocalDateTime): Month {
    val dates = weeksOf(first)
    val lines = events.byDay(dates.first(), dates.last(), timetable)
    val days = dates.map { date ->
        val ofDay = lines[date].orEmpty()
        MonthDay(
            date = date,
            today = now.toLocalDate(),
            isInMonth = Range.MONTH.isSame(date, first),
            isPicked = date == picked,
            regular = ofDay.map { it.event }.filter { timetable.isRegular(it) },
            special = timetable.special(ofDay).map {
                MonthEntry(it, timetable.lookOf(it, now), timetable.colorOf(it.event), it.event.isOverdue(now))
            },
        )
    }
    val day = AgendaDay(picked, lines[picked].orEmpty())
    return Month(days, timetable.rowsOf(day, now, timeLeft(day, now)))
}
