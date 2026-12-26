package io.github.mrramdn.sevendy.core

import java.time.LocalDateTime

/** What is written in the block of one line. A part that has nothing to say is empty. */
data class BlockText(
    val hour: String,
    /** Under the hour: when it ends, or "batas" for a deadline. */
    val end: String,
    val title: String,
    /** The place, what to bring, and a time in words. */
    val details: String,
    /** What stands out, below each other: how long it still takes, and what happened to it. */
    val extra: String,
    /** All of it in the order in which a screen reader should say it. */
    val spoken: String,
)

/** [left] is what [timeLeft] says about this line, and [news] what happened to it. */
fun DayLine.text(news: String = news(), left: String = ""): BlockText {
    val hour = start?.let { Wording.time(it) }.orEmpty()
    val details = if (isGone) "" else event.details()
    val time = if (isGone) hour else Wording.spokenHours(event)
    val state = if (event.state == State.DONE) "sudah selesai" else ""
    return BlockText(
        hour = hour,
        end = if (isGone) "" else event.underTheHour(),
        title = event.title,
        details = details,
        extra = listOf(left, news).filter { it.isNotEmpty() }.joinToString("\n"),
        // The time in words stands in the details already.
        spoken = listOf(event.title, if (event.start == null && !isGone) "" else time, details, left, news, state)
            .filter { it.isNotEmpty() }.joinToString(", "),
    )
}

/**
 * As [text], for a list in which every line can have another day. The day stands where the hour is, and the hour next
 * to the place.
 */
fun DayLine.datedText(now: LocalDateTime): BlockText {
    val today = now.toLocalDate()
    val isDeadline = event.kind == Kind.DEADLINE
    val hour = start?.let { if (isDeadline) "batas ${Wording.time(it)}" else Wording.time(it) }
    val details = (listOfNotNull(hour) + if (isGone) emptyList() else event.detailParts()).inOneLine()
    val extra = listOf(news(), if (event.isOverdue(now)) OVERDUE else "", event.priorityWords())
    val state = if (event.state == State.DONE) "sudah selesai" else ""
    return BlockText(
        hour = when (day) {
            today -> "Hari ini"
            today.plusDays(1) -> "Besok"
            else -> Wording.shortDay(day)
        },
        // The year has a line of its own, so that all titles below each other begin at the same place.
        end = Wording.shortDayAndMonth(day) + if (day.year == today.year) "" else "\n${day.year}",
        title = event.title,
        details = details,
        extra = extra.filter { it.isNotEmpty() }.joinToString("\n"),
        spoken = (listOf(event.title, Wording.date(day, today), details) + extra + state)
            .filter { it.isNotEmpty() }.joinToString(", "),
    )
}

/** Nothing for the one in the middle, because that is what a deadline has until the user says something. */
internal fun Event.priorityWords(): String = if (priority == Priority.MEDIUM) "" else "Prioritas ${priority.words}"

fun Event.line(): DayLine = DayLine(this, start)

/** A class in the timetable itself, where no day is meant. */
fun WeeklyClass.line(): DayLine = sessionOn(firstDay).line()

private fun Event.underTheHour(): String = when {
    kind == Kind.DEADLINE -> "batas"
    end == null || end == start || start == null -> ""
    else -> Wording.time(end)
}

/** "Ruang 401, bawa laptop" */
internal fun Event.details(): String = detailParts().inOneLine()

private fun Event.detailParts(): List<String> = listOf(
    if (start == null) Wording.hours(this) else "",
    // The title usually says it already.
    if (course.isEmpty() || EventMatcher.names(title, course)) "" else course,
    place.ifEmpty { if (link.isEmpty()) "" else "online" },
    if (bring.isEmpty()) "" else "bawa ${Wording.list(bring)}",
)

private fun List<String>.inOneLine(): String =
    filter { it.isNotEmpty() }.joinToString(", ").replaceFirstChar { it.uppercase() }
