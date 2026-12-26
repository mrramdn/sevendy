package io.github.mrramdn.sevendy.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

// What several tests need: days in January 2027, weekly classes, and what Claude reads in a message about them.

internal fun jan(day: Int): LocalDate = LocalDate.of(2027, 1, day)
internal fun feb(day: Int): LocalDate = LocalDate.of(2027, 2, day)
internal fun april(day: Int): LocalDate = LocalDate.of(2027, 4, day)

internal fun weekly(id: Long, name: String, weekday: DayOfWeek, start: String, end: String, place: String) =
    WeeklyClass(
        id = id, name = name, weekday = weekday, start = LocalTime.parse(start), end = LocalTime.parse(end),
        place = place, firstDay = jan(4), lastDay = april(25), savedAt = jan(2).atTime(20, 0),
    )

internal val tomorrow = SaidDate(relative = Relative.TOMORROW)

internal fun on(weekday: SaidWeekday, relative: Relative = Relative.NONE) = SaidDate(weekday, relative = relative)

internal fun change(
    course: String,
    date: SaidDate = SaidDate(),
    old: SaidDate = SaidDate(),
    start: String = "",
    place: String = "",
    weekly: Boolean = false,
    days: Int = 0,
    minutes: Int = 0,
    quotes: Quotes = Quotes(),
) = FoundItem(
    action = Action.CHANGE, kind = Kind.CLASS, title = "Kelas $course", course = course, date = date,
    startTime = start, oldDate = old, shiftDays = days, shiftMinutes = minutes, weekly = weekly, place = place,
    quotes = quotes,
)

internal fun cancel(course: String, old: SaidDate, title: String = "Kelas $course") =
    FoundItem(action = Action.CANCEL, kind = Kind.CLASS, title = title, course = course, oldDate = old)

/** One line of a timetable. */
internal fun line(name: String, weekday: SaidWeekday, start: String, end: String, place: String) = FoundItem(
    kind = Kind.CLASS, title = name, course = name, date = SaidDate(weekday), startTime = start, endTime = end,
    weekly = true, place = place,
)

/** What "Terapkan" in the form of a row does. */
internal fun MessageSheet.edited(item: Int = 0, change: EventForm.() -> EventForm): MessageSheet =
    edit(item, checkNotNull(rows[item].toForm()).change())
