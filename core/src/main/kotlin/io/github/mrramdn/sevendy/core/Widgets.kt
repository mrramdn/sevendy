package io.github.mrramdn.sevendy.core

import java.time.LocalDate
import java.time.LocalDateTime

/** At most [count] entries that still ask for attention: first what is going on, then what comes next. */
fun upNext(agenda: Agenda, now: LocalDateTime, count: Int): List<DayLine> =
    agenda.events.filter { it.state == State.ACTIVE && !it.isOver(now) }.take(count).map { it.line() }

/**
 * What the widget "Berikutnya" shows: where to be now or next, and where after that. A deadline is no place to go, so
 * those are only there when nothing else is left.
 */
fun Agenda.nextTwo(now: LocalDateTime): List<DayLine> {
    val all = upNext(this, now, events.size)
    return all.filter { it.event.kind != Kind.DEADLINE }.ifEmpty { all }.take(2)
}

/** What "Berikutnya" says about an entry. A part that has nothing to say is empty. */
data class NextText(
    /** "Sen 8 Feb, 09.20" */
    val moment: String,
    val title: String,
    /** "Ruang 401", or the course when there is no place. */
    val place: String,
)

/** The day is left out when it is [after], the one of the entry above. It is never counted: a widget can be old. */
fun DayLine.nextText(today: LocalDate, after: LocalDate? = null): NextText {
    val hour = start?.let { if (event.kind == Kind.DEADLINE) "batas ${Wording.time(it)}" else Wording.time(it) }
    val course = event.course.takeUnless { it.isEmpty() || EventMatcher.names(event.title, it) }.orEmpty()
    return NextText(
        moment = listOf(if (day == after) "" else Wording.shortDate(day, today), hour ?: Wording.hours(event))
            .filter { it.isNotEmpty() }.joinToString(", ").replaceFirstChar { it.uppercase() },
        title = event.title,
        place = event.place.ifEmpty { if (event.isOnline) "Online" else course },
    )
}

/**
 * What the widget "Tugas" shows, in the order of the place "Tugas": the open ones, and then what was not ticked off in
 * time. One of [ticked] was ticked off in the widget just now, and stays where it was.
 */
fun Agenda.tasksInWidget(now: LocalDateTime, ticked: Set<Long> = emptySet()): List<DayLine> {
    val before = events.map { if (it.state == State.DONE && it.id in ticked) it.copy(state = State.ACTIVE) else it }
    val tasks = copy(events = before).tasks(now)
    val asItIs = events.associateBy { it.id }
    return (tasks.open + tasks.overdue).map { asItIs.getValue(it.event.id).line() }
}

/**
 * As [datedText], but today and tomorrow have their names as well, because a widget can still show them the day after.
 * What stands below the title is in [taskDetails].
 */
fun DayLine.taskText(now: LocalDateTime): BlockText =
    datedText(now).copy(hour = Wording.shortDay(day), end = Wording.shortDayAndMonth(day))

/**
 * The second line of a task next to a column with its day, from the longest to the shortest. The rows are in the order
 * of their priority, so that has to be in sight: "Batas 23.59, prioritas tinggi". The course makes room for it, because
 * the colour of the row says that already. With [hasNamesake] another row has the same title, and then only the colour
 * would tell them apart, so the course stays instead.
 */
fun DayLine.taskDetails(now: LocalDateTime, hasNamesake: Boolean = false): List<String> {
    val details = datedText(now).details
    if (event.isOverdue(now)) return listOf(overdueDetails(details))
    if (event.priority == Priority.MEDIUM) return listOf(details)
    fun withPriority(words: String) =
        if (words.isEmpty()) event.priorityWords() else "$words, ${event.priorityWords().lowercase()}"
    val withoutCourse = copy(event = event.copy(course = "")).datedText(now).details
    return listOf(withPriority(details), if (hasNamesake) details else withPriority(withoutCourse))
}

/** What is overdue says so next to its hour. */
private fun DayLine.overdueDetails(details: String): String = when {
    start != null -> "Lewat ${details.replaceFirstChar { it.lowercase() }}"
    details.isEmpty() -> "Lewat batas"
    // "Sebelum kelas" goes on in the sentence. The name of a course keeps its capital.
    event.timeWords.isNotEmpty() -> "Lewat batas, ${details.replaceFirstChar { it.lowercase() }}"
    else -> "Lewat batas, $details"
}

/**
 * The second line of a task in a widget without room for a column with the day, from the longest to the shortest. The
 * day takes the place of the course, and its date is what is left when there is no room at all.
 */
fun DayLine.narrowTaskDetails(now: LocalDateTime): List<String> {
    val date = Wording.shortDayAndMonth(day)
    val dayAndDate = "${Wording.shortDay(day)} $date"
    if (event.isOverdue(now)) return listOf("Lewat batas $dayAndDate", "Lewat $date")
    val hour = start?.let { Wording.time(it) } ?: return listOf(dayAndDate, date)
    return listOf("$dayAndDate, $hour", "$date, $hour", date)
}

/** When something that a widget shows is over, or this day is. */
fun Agenda.nextEnd(now: LocalDateTime): LocalDateTime {
    val midnight = now.toLocalDate().plusDays(1).atStartOfDay()
    return events.filter { it.state == State.ACTIVE && !it.isOver(now) }.minOfOrNull { it.endsAt() }
        ?.coerceAtMost(midnight) ?: midnight
}
