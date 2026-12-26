@file:UseSerializers(DateAsText::class, TimeAsText::class, MomentAsText::class)

package io.github.mrramdn.sevendy.core

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers

/**
 * DONE is a deadline that was handed in, and MISSED a class that was held without the user. CANCELLED stays in sight,
 * struck through, until its day has passed.
 */
enum class State { ACTIVE, DONE, MISSED, CANCELLED }

/** How much a deadline matters to the user. A message never says it. Everything else in the agenda is MEDIUM. */
enum class Priority(val words: String) { HIGH("tinggi"), MEDIUM("sedang"), LOW("rendah") }

/** One entry in the agenda. Dates and times are the phone's local ones. */
@Serializable
data class Event(
    val id: Long = 0,
    val title: String,
    val kind: Kind = Kind.OTHER,
    val course: String = "",
    val date: LocalDate,
    /** Null when the announcement gives no hour. */
    val start: LocalTime? = null,
    val end: LocalTime? = null,
    /** A time given only in words, such as "ba'da Isya". Shown, never turned into an hour. */
    val timeWords: String = "",
    val place: String = "",
    val link: String = "",
    val bring: List<String> = emptyList(),
    val note: String = "",
    val priority: Priority = Priority.MEDIUM,
    /** The announcement it came from, or the last one that changed it. Empty when there was none. */
    val message: String = "",
    /** The words of [message] it was read from, to mark them. */
    val quotes: Quotes = Quotes(),
    /** The day it was moved from, for the line "tadinya Jumat 8 Januari". */
    val movedFrom: LocalDate? = null,
    val state: State = State.ACTIVE,
    /** When the store last wrote it. A reminder that was already due at that moment is never shown. */
    val savedAt: LocalDateTime? = null,
)

/** One earlier version of an event, kept when an announcement changed it. */
@Serializable
data class EventChange(
    val oldDate: LocalDate,
    val oldStart: LocalTime?,
    val oldPlace: String,
    /** The announcement it had before. The one that changed it is in the event itself. */
    val message: String,
    val quotes: Quotes,
    val changedAt: LocalDateTime,
)

/** One entry before and after a change. */
data class Changed(val before: Event, val after: Event)

/** A course that is called [new] from now on. */
data class Renamed(val old: String, val new: String)

/** Everything one save does. */
data class Changes(
    val added: List<Event> = emptyList(),
    val changed: List<Changed> = emptyList(),
    val removed: List<Event> = emptyList(),
    /** Null when the weekly classes stay as they are. */
    val timetable: NewTimetable? = null,
    /** Their notes go along. */
    val renamed: List<Renamed> = emptyList(),
) {
    val isEmpty: Boolean get() = this == Changes()
}

/** Nobody announces how long a class takes, so without an end time an event stays in sight for two hours. */
private const val HOURS_WITHOUT_END = 2L

/**
 * When this event can leave the agenda. A deadline is over at its hour; a day without an hour ends at midnight. So does
 * a cancelled entry, because its hour no longer means anything.
 */
fun Event.endsAt(): LocalDateTime {
    val midnight = date.plusDays(1).atStartOfDay()
    val from = start ?: return midnight
    val until = end
    return when {
        state == State.CANCELLED -> midnight
        kind == Kind.DEADLINE -> date.atTime(from)
        until == null || until == from -> date.atTime(from).plusHours(HOURS_WITHOUT_END)
        until < from -> date.plusDays(1).atTime(until)
        else -> date.atTime(until)
    }
}

/** False when nobody said how long it takes. */
internal val Event.hasOwnEnd: Boolean get() = end != null && end != start

fun Event.isOver(now: LocalDateTime): Boolean = !now.isBefore(endsAt())

/** A deadline that is over, and that nobody ticked off. */
fun Event.isOverdue(now: LocalDateTime): Boolean = kind == Kind.DEADLINE && state == State.ACTIVE && isOver(now)

/** Words for a place where nobody has to go. */
private val ONLINE = setOf(
    "zoom", "online", "daring", "meet", "gmeet", "teams", "webex", "discord", "whatsapp", "wa", "telegram", "youtube",
    "classroom", "gclass", "elearning", "lms", "email", "http", "https",
)

private val NO_LETTER = Regex("""\P{L}+""")

/** Held online: it has a link, or a place such as "Zoom". */
val Event.isOnline: Boolean
    get() {
        // "E-learning" is one word, and a "Learning Center" is a place.
        val words = place.lowercase().replace("-", "").split(NO_LETTER)
        return link.isNotEmpty() || words.any { it in ONLINE }
    }

/** Another entry at the same time. Not sure when the end of the earlier one is only assumed. */
data class Clash(val event: Event, val isSure: Boolean)

/**
 * The first of [others] that takes place at the same time, and a sure one before one that is not. The caller leaves
 * this entry itself out of them.
 */
fun Event.clashIn(others: List<Event>): Clash? {
    val from = busyFrom() ?: return null
    return others
        .mapNotNull { event -> event.busyFrom()?.let { event to it } }
        .filter { (event, start) -> start < endsAt() && from < event.endsAt() }
        // A quiz of Jarkom is held in the class of Jarkom itself.
        .filterNot { (event, _) -> EventMatcher.isHeldIn(this, event) || EventMatcher.isHeldIn(event, this) }
        .map { (event, start) ->
            val earlier = if (start < from) event else this
            start to Clash(event, isSure = start == from || earlier.hasOwnEnd)
        }
        .minWithOrNull(compareBy({ (_, clash) -> !clash.isSure }, { (start, _) -> start }))?.second
}

/** Null for what cannot clash: without an hour nobody knows, and a deadline is no place to be. */
private fun Event.busyFrom(): LocalDateTime? =
    if (state != State.ACTIVE || kind == Kind.DEADLINE) null else start?.let { date.atTime(it) }
