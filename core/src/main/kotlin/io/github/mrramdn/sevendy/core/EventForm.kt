@file:UseSerializers(DateAsText::class, TimeAsText::class)

package io.github.mrramdn.sevendy.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers

enum class Mistake { NO_TITLE, NO_DATE, NO_WEEKDAY, NO_START, NOT_A_LINK }

/** What stands in the form, as typed. */
@Serializable
data class EventForm(
    val kind: Kind = Kind.OTHER,
    val course: String = "",
    val title: String = "",
    val date: LocalDate? = null,
    val start: LocalTime? = null,
    val end: LocalTime? = null,
    /** Shown in the place of the hour until one is picked. */
    val timeWords: String = "",
    val place: String = "",
    /** One text with commas: "laptop, KTM". */
    val bring: String = "",
    val link: String = "",
    val note: String = "",
    /** Only for a deadline. */
    val priority: Priority = Priority.MEDIUM,
    /** "Setiap minggu": on [weekdays], and not once on [date]. */
    val isWeekly: Boolean = false,
    val weekdays: Set<DayOfWeek> = emptySet(),
    val color: Int? = null,
) {
    val isDeadline: Boolean get() = kind == Kind.DEADLINE

    /** An exam or a deadline comes once. The switch stays as it was, for when the kind is changed back. */
    val canBeWeekly: Boolean get() = !isDeadline && kind != Kind.EXAM
    val comesBack: Boolean get() = isWeekly && canBeWeekly

    val mistakes: Set<Mistake>
        get() = setOfNotNull(
            Mistake.NO_TITLE.takeIf { title.isBlank() },
            Mistake.NO_DATE.takeIf { !comesBack && date == null },
            Mistake.NO_WEEKDAY.takeIf { comesBack && weekdays.isEmpty() },
            // Without an hour it has no place in the week.
            Mistake.NO_START.takeIf { comesBack && start == null },
            Mistake.NOT_A_LINK.takeIf { typedLink(link) == null },
        )

    /** Not a mistake, but worth saying: it ends on the next day. */
    val endsNextDay: Boolean
        get() = !isDeadline && start != null && end != null && end < start

    /** [before] is the entry that is edited, or null for a new one. Null while there are mistakes. */
    fun toEvent(before: Event?): Event? {
        val address = typedLink(link)
        if (comesBack || mistakes.isNotEmpty() || date == null || address == null) return null
        val entry = before ?: Event(title = title, date = date)
        // Another day or hour for something that was cancelled or missed means that it is held after all.
        val isOff = entry.state == State.CANCELLED || entry.state == State.MISSED
        val isAtOtherTime = entry.date != date || start != null && entry.start != start
        // Only a class can be missed, and the details of anything else have no way to take that back.
        val isNoClass = kind != Kind.CLASS && entry.classId == null
        val isBack = isOff && isAtOtherTime || entry.state == State.MISSED && isNoClass
        return entry.copy(
            title = title.trim(),
            kind = kind,
            course = course.trim(),
            date = date,
            start = start,
            // It stays in the form, so it is back when the kind is changed back.
            end = if (isDeadline) null else end,
            timeWords = if (start == null) timeWords.trim() else "",
            place = place.trim(),
            link = address,
            bring = things(),
            note = note.trim(),
            priority = if (isDeadline) priority else Priority.MEDIUM,
            movedFrom = entry.movedFrom.takeIf { it != date },
            state = if (isBack) State.ACTIVE else entry.state,
        )
    }

    /**
     * One weekly class for each of the [weekdays], held during [term]. [before] is the class that is edited, or null
     * for a new one. It keeps its own days. Empty while there are mistakes.
     */
    fun toClasses(before: WeeklyClass?, term: Term): List<WeeklyClass> {
        val address = typedLink(link)
        if (!comesBack || mistakes.isNotEmpty() || address == null) return emptyList()
        return weekdays.sorted().map { weekday ->
            val weekly = before ?: WeeklyClass(
                name = title, kind = kind, weekday = weekday, firstDay = term.firstDay, lastDay = term.lastDay,
            )
            weekly.copy(
                name = title.trim(),
                kind = kind,
                weekday = weekday,
                start = start,
                end = end,
                // The form asks for the hour of a weekly class, and that takes the place of the words.
                timeWords = "",
                place = place.trim(),
                link = address,
                bring = things(),
                note = note.trim(),
                color = color,
            )
        }
    }

    private fun things(): List<String> = bring.split(',', '\n').map { it.trim() }.filter { it.isNotEmpty() }
}

/**
 * What was changed here since the form was [opened], put on the entry as it is [now]. A message can have changed that
 * in the meantime, and neither of the two may undo the other without a word.
 */
fun EventForm.onto(now: EventForm, opened: EventForm): EventForm {
    fun <T> pick(field: EventForm.() -> T): T = if (field() == opened.field()) now.field() else field()
    // The day and the hours go together, because the old end makes no sense after a new start.
    val time = if (moment == opened.moment) now else this
    return time.copy(
        kind = pick { kind },
        course = pick { course },
        title = pick { title },
        place = pick { place },
        bring = pick { bring },
        link = pick { link },
        note = pick { note },
        priority = pick { priority },
        color = pick { color },
    )
}

private val EventForm.moment: List<Any?> get() = listOf(date, start, end, timeWords, isWeekly, weekdays)

fun Event.toForm(): EventForm = EventForm(
    kind = kind,
    course = course,
    title = title,
    date = date,
    start = start,
    end = end,
    timeWords = timeWords,
    place = place,
    bring = bring.joinToString(", "),
    link = link,
    note = note,
    priority = priority,
)

fun WeeklyClass.toForm(): EventForm = EventForm(
    kind = kind,
    title = name,
    start = start,
    end = end,
    timeWords = timeWords,
    place = place,
    bring = bring.joinToString(", "),
    link = link,
    note = note,
    isWeekly = true,
    weekdays = setOf(weekday),
    color = color,
)

/** The link in a form, empty when nothing was typed, or null when a tap could not open it. */
private fun typedLink(typed: String): String? {
    val link = typed.trim()
    val scheme = WEB_SCHEME.find(link)?.value.orEmpty()
    return if (link.isEmpty()) "" else webAddress(scheme, link.removePrefix(scheme))
}
