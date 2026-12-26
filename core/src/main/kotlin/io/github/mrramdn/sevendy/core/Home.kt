package io.github.mrramdn.sevendy.core

import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime

/** What "Beranda" shows, from top to bottom. */
data class Home(
    /** What is going on, or else what comes next. A deadline is no place to be, so it is never this one. */
    val first: DayLine?,
    /** What else there is on that day. */
    val rest: List<DayLine>,
    /** What is not as every week, as far as it is near, and the deadlines that nobody ticked off in time. */
    val toRemember: List<DayLine>,
    /** The same for the time after that. */
    val later: List<DayLine>,
    /** What was held today already. */
    val over: List<DayLine>,
    val courses: List<Attendance>,
)

/** For so many days a deadline that was not ticked off is still something to remember. */
private const val DAYS_OVERDUE = 7L

/** In a week with less than this, what comes after it is in sight as well. */
private const val FEWEST_TO_REMEMBER = 3

fun Agenda.home(now: LocalDateTime): Home {
    val today = now.toLocalDate()
    val next = events.find { it.state == State.ACTIVE && it.kind != Kind.DEADLINE && !it.isOver(now) }
    // Something that began yesterday evening can still be going on, and then the rest is that of today.
    val top = next?.let { linesOn(it.date) + linesOn(maxOf(it.date, today)) }.orEmpty().distinct()
        .filter { it.event == next && !it.isGone || it.day >= today && it.isAhead(now) }
    val first = top.find { it.event == next && !it.isGone }

    val special = toRemember(now) - top.toSet()
    val near = special.count { it.day < today.plusDays(DAYS_IN_FULL) }
    val shown = maxOf(near, FEWEST_TO_REMEMBER)
    // A row that only says that there is one more would take the place of that one.
    val isAllShown = special.size <= shown + 1
    return Home(
        first = first,
        rest = top - setOfNotNull(first),
        toRemember = if (isAllShown) special else special.take(shown),
        later = if (isAllShown) emptyList() else special.drop(shown),
        over = linesOn(today).filter { it.wasHeld(now) },
        courses = attendance(now),
    )
}

private fun Agenda.linesOn(day: LocalDate): List<DayLine> =
    events.byDay(day, day, timetable)[day].orEmpty().filter { it.event.kind != Kind.DEADLINE }

private fun DayLine.isAhead(now: LocalDateTime): Boolean =
    isGone || event.state != State.MISSED && !event.isOver(now)

/** Somebody who missed a class knows that before it is over. */
private fun DayLine.wasHeld(now: LocalDateTime): Boolean =
    !isGone && (event.state == State.MISSED || event.state == State.ACTIVE && event.isOver(now))

/** For what is over today. Below a class of a course stands whether the user was there. */
fun Agenda.overText(line: DayLine): BlockText {
    if (!isOfCourse(line.event)) return line.text()
    val presence = if (line.event.state == State.MISSED) MISSED else ATTENDED
    return line.text(news = "").run {
        copy(details = presence, spoken = "${line.event.title}, ${Wording.spokenHours(line.event)}, $presence")
    }
}

/** Everything that is not as every week from now on, and before that what is overdue. */
internal fun Agenda.toRemember(now: LocalDateTime): List<DayLine> {
    val ahead = timetable.ahead(events, now)
    val since = now.toLocalDate().minusDays(DAYS_OVERDUE)
    return tasks(now).overdue.filter { it.day >= since }.asReversed() +
        (ahead.week + ahead.later).flatMap { it.lines }.filterNot { timetable.isRegular(it.event) }
}

/** "Makalah PBO 22 Feb, UTS Basis Data 1 Mar, dan 4 lagi" */
fun laterText(lines: List<DayLine>, today: LocalDate): String {
    val names = lines.take(2).map { "${it.event.title} ${Wording.shortDayAndMonth(it.day, today)}" }
    return Wording.list(if (lines.size > names.size) names + "${lines.size - names.size} lagi" else names)
}

/** What is written in the large block of [Home.first]. A part that has nothing to say is empty. */
data class FirstText(
    /** "Sekarang", "Berikutnya, 48 menit lagi", or its day when that is not today. */
    val moment: String,
    val title: String,
    /** "Ruang 305, sampai 11.00" */
    val details: String,
    /** What happened to it, and how long it still takes when that is too long for [number]. */
    val extra: String,
    /** The largest of all: the minutes that are left, or the hour at which it begins. */
    val number: String,
    /** "menit lagi", or nothing below an hour. */
    val unit: String,
    /** How much of it is over, from 0 to 1. Zero when nobody knows until when it takes. */
    val passed: Float,
    val spoken: String,
)

/** Up to here somebody counts in minutes. */
private const val MOST_MINUTES = 120L

fun DayLine.firstText(now: LocalDateTime): FirstText {
    val today = now.toLocalDate()
    val begin = event.start?.let { event.date.atTime(it) }
    val left = Duration.between(now, event.endsAt())
    // A minute that has begun counts as a whole one.
    val minutes = left.plusSeconds(59).toMinutes()
    val isGoing = begin != null && begin <= now
    val isCounted = isGoing && event.hasOwnEnd && minutes <= MOST_MINUTES
    val moment = when {
        isGoing -> "Sekarang"
        event.date == today.plusDays(1) -> "Besok, ${Wording.date(event.date, today)}"
        event.date != today -> Wording.date(event.date, today)
        begin == null -> "Hari ini"
        else -> "Berikutnya, ${Wording.duration(Duration.between(now, begin))} lagi"
    }
    val hours = when {
        begin == null -> ""
        event.hasOwnEnd -> "sampai ${event.end?.let { Wording.time(it) }}"
        isGoing -> "sejak ${Wording.time(begin.toLocalTime())}"
        else -> ""
    }
    val details = listOf(event.details(), hours).filter { it.isNotEmpty() }.joinToString(", ")
        .replaceFirstChar { it.uppercase() }
    val time = if (isGoing && event.hasOwnEnd && !isCounted) "Selesai ${Wording.duration(left)} lagi" else ""
    val number = when {
        isCounted -> "$minutes"
        isGoing || begin == null -> ""
        else -> Wording.time(begin.toLocalTime())
    }
    val unit = if (isCounted) "menit lagi" else ""
    val extra = listOf(time, news()).filter { it.isNotEmpty() }
    return FirstText(
        moment = moment,
        title = event.title,
        details = details,
        extra = extra.joinToString("\n"),
        number = number,
        unit = unit,
        passed = if (begin != null && isGoing && event.hasOwnEnd) passed(begin, now, event.endsAt()) else 0f,
        spoken = (listOf(moment, event.title, "$number $unit".trim(), details) + extra)
            .filter { it.isNotEmpty() }.joinToString(", "),
    )
}

private fun passed(begin: LocalDateTime, now: LocalDateTime, end: LocalDateTime): Float =
    Duration.between(begin, now).seconds.toFloat() / Duration.between(begin, end).seconds
