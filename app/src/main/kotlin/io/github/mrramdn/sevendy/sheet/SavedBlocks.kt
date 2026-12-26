package io.github.mrramdn.sevendy.sheet

import android.content.Context
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.BlockText
import io.github.mrramdn.sevendy.core.Event
import io.github.mrramdn.sevendy.core.Look
import io.github.mrramdn.sevendy.core.State
import io.github.mrramdn.sevendy.core.Timetable
import io.github.mrramdn.sevendy.core.WeeklyClass
import io.github.mrramdn.sevendy.core.Wording
import io.github.mrramdn.sevendy.core.classDay
import io.github.mrramdn.sevendy.core.classId
import io.github.mrramdn.sevendy.core.line
import io.github.mrramdn.sevendy.core.lookOf
import io.github.mrramdn.sevendy.core.text
import io.github.mrramdn.sevendy.ui.DayName
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** "Basis Data, Sen 11 Jan 13.20", to choose one of several entries. */
fun Event.nameOn(today: LocalDate, context: Context): String {
    val hour = start?.let { " ${Wording.time(it)}" }.orEmpty()
    return context.getString(R.string.sheet_entry, title, Wording.shortDate(date, today) + hour)
}

/** A class that is cancelled for good would say the same in every week, so its sessions stand in one block. */
internal fun List<Event>.sameOnesTogether(): List<List<Event>> = groupBy {
    if (it.state == State.CANCELLED && it.classId != null) "class ${it.classId}" else "entry ${it.id}"
}.values.toList()

/** What stands in the block of [sessions], usually only one. */
internal fun textOf(sessions: List<Event>, context: Context): BlockText {
    val line = sessions.first().line()
    if (sessions.size == 1) return line.text()
    val period = Wording.period(sessions.minOf { it.date }, sessions.maxOf { it.date })
    return line.text(context.getString(R.string.sheet_cancelled_for_good, period))
}

/** The day of the week of their class. One of them may have been moved to another day before it was cancelled. */
internal fun weekdayOf(sessions: List<Event>): DayName =
    sessions.first().let { DayName.Weekday((it.classDay ?: it.date).dayOfWeek) }

/** What is in the agenda already, to look at: the entries by their day, and after that the weekly classes. */
fun savedBlocks(
    context: Context, entries: List<Event>, classes: List<WeeklyClass>, timetable: Timetable, now: LocalDateTime,
): List<SheetBlock> {
    val inOrder = entries.sortedWith(compareBy({ it.date }, { it.start ?: LocalTime.MAX }))
    val dated = inOrder.sameOnesTogether().map { same ->
        val event = same.first()
        val day = if (same.size == 1) DayName.Dated(event.date, now.toLocalDate()) else weekdayOf(same)
        val text = textOf(same, context)
        SheetBlock(item = 0, day, text, timetable.lookOf(event.line(), now), timetable.colorOf(event))
    }
    val weekly = classes.sortedWith(compareBy({ it.weekday }, { it.start ?: LocalTime.MAX })).map {
        SheetBlock(item = 0, DayName.Weekday(it.weekday), it.line().text(""), Look.QUIET, it.color)
    }
    return SheetBlock.joined(dated + weekly)
}
