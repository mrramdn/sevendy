package io.github.mrramdn.sevendy.main

import io.github.mrramdn.sevendy.core.Agenda
import io.github.mrramdn.sevendy.core.ahead
import io.github.mrramdn.sevendy.core.timeLeft
import io.github.mrramdn.sevendy.ui.DayRow
import io.github.mrramdn.sevendy.ui.rowsOf
import java.time.LocalDateTime

/** The list of "Hari": the first week in full, and after that only what is not as every week. */
fun Agenda.daysAhead(now: LocalDateTime): List<DayRow> {
    val today = now.toLocalDate()
    val ahead = timetable.ahead(events, now)
    return buildList {
        for (day in ahead.week) addAll(timetable.rowsOf(day, now, timeLeft(day, now)))
        if (ahead.later.isNotEmpty()) add(DayRow.Later(hidesClasses = timetable.classes.any { it.lastDay >= today }))
        for (day in ahead.later) addAll(timetable.rowsOf(day, now))
    }
}
