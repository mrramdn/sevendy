package io.github.mrramdn.sevendy.core

import java.time.Duration
import java.time.LocalDate
import java.time.temporal.ChronoUnit

// What the news in a message does to an entry.

/**
 * True when the announcement moves the hour ("diundur sejam") of an entry that has none. The app then asks for the new
 * hour and puts it in the draft as its start, otherwise the news would be lost.
 */
fun Event.needsHour(draft: Draft): Boolean =
    start == null && draft.shiftMinutes != 0 && draft.start == null && draft.timeWords.isEmpty()

/** True when this entry got its news from the same announcement. "Diundur seminggu" must not move it twice. */
fun Event.knows(message: String): Boolean = message.isNotEmpty() && this.message == message

/**
 * This event after the announcement in [draft], on [date]. What the announcement does not mention stays as it was.
 * [date] is the answer to [EventMatcher.newDate], or the day the user picked.
 */
fun Event.movedBy(draft: Draft, date: LocalDate, message: String): Event {
    val moved = atNewTime(draft, date).withNews(draft, message)
    return moved.copy(
        bring = draft.bring.ifEmpty { bring },
        movedFrom = if (moved.date != this.date) this.date else movedFrom,
        state = if (moved.state == State.MISSED && !moved.isAtTimeOf(this)) State.ACTIVE else moved.state,
    )
}

/** False when this is on another day or at another hour, so that a class that was missed is held once more. */
internal fun Event.isAtTimeOf(other: Event): Boolean = date == other.date && start == other.start

/** The same entry with what a repeated announcement adds to it, such as the room. */
fun Event.completedBy(draft: Draft, message: String): Event {
    val withHour = when {
        start != null -> this
        draft.start != null -> copy(start = draft.start, timeWords = "")
        else -> copy(timeWords = timeWords.ifEmpty { draft.timeWords })
    }
    return withHour.withNews(draft, message).copy(
        end = end ?: draft.end,
        bring = (bring + draft.bring).distinctBy { it.lowercase() },
    )
}

/** The day, the hour and the place stay, so that a later message can still find the entry and bring it back. */
fun Event.cancelledBy(draft: Draft, message: String): Event =
    copy(state = State.CANCELLED, note = noteWith(draft), message = message, quotes = draft.quotes)

/** True when the two differ in nothing but where the news came from and when it was saved. */
fun Event.saysTheSameAs(other: Event): Boolean =
    copy(message = other.message, quotes = other.quotes, savedAt = other.savedAt) == other

/** What a change and a repeated announcement have in common. Both say that the event takes place. */
private fun Event.withNews(draft: Draft, message: String): Event = copy(
    place = if (isSamePlace(draft.place)) place else draft.place,
    link = draft.link.ifEmpty { link },
    note = noteWith(draft),
    message = message,
    quotes = draft.quotes,
    state = if (state == State.CANCELLED) State.ACTIVE else state,
)

/** True when [new] adds nothing to the place: it is empty, or "R. 401" for "Ruang 401", or "3B" for "Lab 3B". */
private fun Event.isSamePlace(new: String): Boolean = words(place).containsAll(words(new) - ROOM_WORDS)

private fun Event.noteWith(draft: Draft): String =
    if (draft.note in note) note else "$note\n${draft.note}".trim()

/** This event on [date], with the hours that the announcement gives it. */
private fun Event.atNewTime(draft: Draft, date: LocalDate): Event = when {
    draft.start != null -> copy(
        date = date,
        start = draft.start,
        end = draft.end ?: if (start == null) null else end?.plus(Duration.between(start, draft.start)),
        timeWords = "",
    )
    draft.shiftMinutes != 0 && start != null -> {
        val minutes = draft.shiftMinutes.toLong()
        // Counted from the day and the hour together, because 23.30 plus an hour is the next day.
        val moved = date.atTime(start).plusMinutes(minutes)
        copy(date = moved.toLocalDate(), start = moved.toLocalTime(), end = draft.end ?: end?.plusMinutes(minutes))
    }
    draft.timeWords.isNotEmpty() -> copy(date = date, start = null, end = draft.end, timeWords = draft.timeWords)
    else -> copy(date = date, end = draft.end ?: end)
}

/**
 * A change as an entry of its own, for when the old one is not in the agenda. Weekly classes usually are not, but their
 * change says enough: "Kelas Kamis jam 10 diundur sejam" is a class on Thursday at 11.00.
 */
fun Draft.asNew(sentOn: LocalDate): Draft {
    val oldDay = if (oldDate.isEmpty) null else DateResolver.resolve(oldDate, sentOn)
    // Any day will do to work out the hours when the old one is not known.
    val old = Event(title = title, kind = kind, date = (oldDay as? DateAnswer.Known)?.date ?: sentOn, start = oldStart)
    val moved = old.atNewTime(this, old.date)
    val day = when {
        oldDay is DateAnswer.Known -> EventMatcher.newDate(old, this, sentOn)
        else -> date ?: oldDay?.plusDays(shiftDays.toLong()) ?: DateAnswer.Ask(Why.NOT_SAID, emptyList())
    }
    return copy(
        action = Action.NEW,
        date = day.plusDays(ChronoUnit.DAYS.between(old.date, moved.date)),
        bareWeekday = null,
        start = moved.start,
        end = moved.end,
        timeWords = moved.timeWords,
        // "Kelas Kamis diundur sejam" does not say from which hour.
        check = if (old.needsHour(this)) check + Field.TIME else check,
    )
}
