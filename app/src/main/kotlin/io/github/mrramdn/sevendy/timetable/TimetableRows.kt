package io.github.mrramdn.sevendy.timetable

import android.content.res.Resources
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.Break
import io.github.mrramdn.sevendy.core.Look
import io.github.mrramdn.sevendy.core.Timetable
import io.github.mrramdn.sevendy.core.WeeklyClass
import io.github.mrramdn.sevendy.core.Wording
import io.github.mrramdn.sevendy.core.lastParts
import io.github.mrramdn.sevendy.core.line
import io.github.mrramdn.sevendy.core.sessionId
import io.github.mrramdn.sevendy.core.text
import io.github.mrramdn.sevendy.ui.Corners
import io.github.mrramdn.sevendy.ui.DayName
import io.github.mrramdn.sevendy.ui.DayRow
import java.time.LocalDate
import java.time.LocalTime

/** Its number in the list. A class that changes halfway the term is there twice, so its own id is not enough. */
val WeeklyClass.rowId: Long get() = sessionId(id, firstDay)

/**
 * What the timetable shows on [today]: every part of a class that is not over yet. After the term its lectures are
 * still there, as they were at the end, to be used again.
 */
fun Timetable.partsOn(today: LocalDate): List<WeeklyClass> {
    val old = if (isOver(today)) ofLastTerm.lastParts().values else emptyList()
    return (classes.filter { it.lastDay >= today } + old)
        .sortedWith(compareBy({ it.weekday }, { it.start ?: LocalTime.MAX }, { it.firstDay }))
}

/** The rows of [partsOn], day after day. */
fun Timetable.weekRows(today: LocalDate, resources: Resources): List<DayRow> =
    partsOn(today).groupBy { it.weekday }.flatMap { (weekday, parts) ->
        parts.mapIndexed { index, weekly ->
            DayRow.Block(
                day = if (index == 0) DayName.Weekday(weekday) else null,
                line = weekly.line(),
                text = weekly.line().text(news = validity(weekly, today, resources)),
                // No day is meant here, so nothing is over and nothing needs attention.
                look = Look.QUIET,
                color = colorOf(weekly.line().event),
                corners = Corners.of(index, parts.size),
            )
        }
    }

/** "mulai 18 Januari", "sampai 17 Januari", or nothing for a class that goes on until the end of the term. */
internal fun Timetable.validity(weekly: WeeklyClass, today: LocalDate, resources: Resources): String {
    if (weekly.lastDay < today) return ""
    // While nothing is held yet, the days of the term above the list say when it begins.
    val isSaidAbove = weekly.firstDay == term?.firstDay &&
        classes.none { it.isLecture && today in it.firstDay..it.lastDay }
    val parts = listOfNotNull(
        if (weekly.firstDay > today && !isSaidAbove) {
            resources.getString(R.string.timetable_from, Wording.dayAndMonth(weekly.firstDay, today))
        } else {
            null
        },
        if (weekly.lastDay != term?.lastDay) {
            resources.getString(R.string.timetable_until, Wording.dayAndMonth(weekly.lastDay, today))
        } else {
            null
        },
    )
    return parts.joinToString(" ").replaceFirstChar { it.uppercase() }
}

/** "1 sampai 13 Maret", with the year only when it is not this year. */
fun Break.words(today: LocalDate): String =
    if (from == to) Wording.dayAndMonth(from, today) else Wording.period(from, to).removeSuffix(" ${today.year}")
