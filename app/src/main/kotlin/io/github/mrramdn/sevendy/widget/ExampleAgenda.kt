package io.github.mrramdn.sevendy.widget

import android.content.Context
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.Agenda
import io.github.mrramdn.sevendy.core.Event
import io.github.mrramdn.sevendy.core.Kind
import io.github.mrramdn.sevendy.core.Timetable
import io.github.mrramdn.sevendy.core.WeeklyClass
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * What the page "Widget" shows to somebody who has nothing of their own for one of them yet: the entries that the
 * pictures in the list of the phone have, on the days after [now].
 */
fun exampleAgenda(context: Context, now: LocalDateTime): Agenda {
    val (first, second, third) = (1L..3L).map { now.toLocalDate().plusDays(it) }
    val databases = context.getString(R.string.widget_preview_title_1)
    val networks = context.getString(R.string.widget_preview_title_3)
    val statistics = context.getString(R.string.widget_preview_course_4)
    val table = Timetable(
        listOf(
            lecture(databases, first, LocalTime.of(13, 0), context.getString(R.string.widget_preview_details_1), BLUE),
            lecture(networks, second, LocalTime.of(7, 20), context.getString(R.string.widget_preview_room_3), GREEN),
            lecture(statistics, third, LocalTime.of(9, 20), "", PURPLE),
        ),
    )
    val tasks = listOf(
        task(1, context.getString(R.string.widget_preview_title_2), networks, second),
        task(2, context.getString(R.string.widget_preview_title_4), statistics, third),
    )
    return Agenda(table.agenda(tasks), table)
}

/** The numbers of the colours that the pictures have. */
private const val BLUE = 0
private const val GREEN = 2
private const val PURPLE = 4

private fun lecture(name: String, day: LocalDate, start: LocalTime, place: String, color: Int) = WeeklyClass(
    id = 1L + color, name = name, weekday = day.dayOfWeek, start = start, end = start.plusMinutes(100), place = place,
    color = color, firstDay = day, lastDay = day,
)

private fun task(id: Long, title: String, course: String, day: LocalDate) = Event(
    id = id, title = title, kind = Kind.DEADLINE, course = course, date = day, start = LocalTime.of(23, 59),
)
