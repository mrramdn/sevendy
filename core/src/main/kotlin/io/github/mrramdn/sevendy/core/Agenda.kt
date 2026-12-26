package io.github.mrramdn.sevendy.core

import java.time.LocalDate

/**
 * Everything there is: [events] in the order of the agenda, together with the sessions of [timetable]. The functions
 * give what has to be saved when the user does something with one entry, outside the sheet of a message.
 */
data class Agenda(val events: List<Event> = emptyList(), val timetable: Timetable = Timetable()) {

    /** The user has not begun yet, or has deleted everything. */
    val isEmpty: Boolean get() = events.isEmpty() && timetable.classes.isEmpty()

    /**
     * A new entry from the form, or new weekly classes. Nothing while there are mistakes in it. [message] is the one
     * that the form was filled in from, or empty.
     */
    fun adding(form: EventForm, today: LocalDate, message: String = ""): Changes {
        if (!form.comesBack) return Changes(added = listOfNotNull(form.toEvent(null)?.copy(message = message)))
        val classes = form.toClasses(before = null, timetable.daysFor(form.kind, today, form.weekdays))
            .map { it.copy(origin = message) }
        return timetable.changesTo(classes.fold(timetable) { table, new -> table + new }, events)
    }

    /**
     * What came back from the form for [event]. A session for which the form says "every week" now changes the class
     * from that day on, and not only this one time.
     */
    fun changing(event: Event, form: EventForm): Changes {
        if (!form.comesBack) return changingOnce(event, form)
        val weekly = classOf(event) ?: return Changes()
        val from = event.classDay ?: return Changes()
        // It was moved here from a day outside the term, and there the class has no weeks to change.
        if (from !in weekly.firstDay..weekly.lastDay) return changingOnce(event, form.copy(isWeekly = false))
        val table = withKind(weekly, form.kind, from)
        val part = table.classOn(weekly.id, from) ?: return Changes()
        val new = form.toClasses(part, Term(part.firstDay, part.lastDay)).singleOrNull() ?: return Changes()
        // "Seterusnya" without anything else would only make two equal parts of it.
        if (new == weekly) return if (timetable.isRegular(event)) Changes() else asUsual(event, timetable)
        val first = timetable.firstDayOf(weekly, new.weekday, from)
        val after = table.changedTo(new.copy(firstDay = first))
        val changes = changesTo(after, weekly.renamed(new))
        if (timetable.isRegular(event) || event in changes.removed) return changes
        // This session goes along with its class, whatever happened to it before.
        val own = asUsual(event, after)
        return changes.copy(
            changed = changes.changed.filterNot { it.before == event } + own.changed,
            removed = changes.removed + own.removed,
        )
    }

    /** The session [event] as every week, as [table] has it. Who missed the class still did. */
    private fun asUsual(event: Event, table: Timetable): Changes {
        val usual = table.sessionOf(event)
        if (event.state != State.MISSED || usual == null) return Changes(removed = listOf(event))
        return Changes(changed = listOf(Changed(event, usual.copy(state = State.MISSED))))
    }

    private fun changingOnce(event: Event, form: EventForm): Changes {
        val after = form.toEvent(event) ?: return Changes()
        return once(event, after)
    }

    private fun once(before: Event, after: Event): Changes =
        if (after == before) Changes() else Changes(changed = listOf(Changed(before, after)))

    /** Corrects a class from its first day on. */
    fun changingClass(weekly: WeeklyClass, form: EventForm, today: LocalDate): Changes {
        val table = withKind(weekly, form.kind, maxOf(today, weekly.firstDay))
        val part = table.classes.find { it.id == weekly.id && it.firstDay == weekly.firstDay } ?: return Changes()
        val new = form.toClasses(part, Term(part.firstDay, part.lastDay)).singleOrNull() ?: return Changes()
        if (new == weekly) return Changes()
        val first = timetable.firstDayOf(weekly, new.weekday, weekly.firstDay)
        return changesTo(table.corrected(new.copy(firstDay = first)), weekly.renamed(new))
    }

    /** Only a course has notes and tasks of its own. */
    private fun WeeklyClass.renamed(new: WeeklyClass): List<Renamed> =
        if (isLecture) listOf(Renamed(name, new.name)) else emptyList()

    /**
     * What it takes to have [after], in which the classes with these [names] got another one. When no other class is
     * called as one of them was, that is a new name for the course, and what belongs to the course goes along.
     */
    internal fun changesTo(after: Timetable, names: List<Renamed>): Changes {
        val changes = timetable.changesTo(after, events)
        val still = after.classes.lastParts().values.filter { it.isLecture }.map { it.name }.toSet()
        val renamed = names.filter { it.old != it.new && it.old !in still }.distinctBy { it.old }
        val lost = events.filter { it.classId == null }.mapNotNull { event ->
            val old = timetable.courseOf(event)?.name
            val new = renamed.find { it.old == old }?.new ?: return@mapNotNull null
            Changed(event, event.copy(course = new)).takeIf { after.courseOf(event)?.name != new }
        }
        return changes.copy(changed = changes.changed + lost, renamed = renamed)
    }

    /** The timetable with [weekly] of this [kind]. Only a lecture ends with the term, see [Timetable.daysFor]. */
    internal fun withKind(weekly: WeeklyClass, kind: Kind, from: LocalDate): Timetable {
        if (weekly.isLecture == (kind == Kind.CLASS)) return timetable
        return timetable.withKind(weekly, kind, timetable.daysFor(kind, from).lastDay)
    }

    fun deletingClass(classId: Long): Changes = timetable.changesTo(timetable.without(classId), events)

    /**
     * With another first and last day of the term. A [term] that comes after the one that there is, is no correction:
     * then the same classes are held once more, and the old ones stay with everything that was missed.
     */
    fun during(term: Term, today: LocalDate): Changes {
        val isNext = timetable.term?.let { term.firstDay > it.lastDay && it.isSettled(today) } == true
        return timetable.changesTo(if (isNext) timetable.again(term) else timetable.during(term), events)
    }

    fun withBreaks(breaks: List<Break>): Changes =
        timetable.changesTo(timetable.copy(breaks = breaks.sortedBy { it.from }), events)

    fun cancelling(event: Event): Changes = changingState(event, State.CANCELLED)
    fun finishing(event: Event): Changes = changingState(event, State.DONE)
    fun missing(event: Event): Changes = changingState(event, State.MISSED)
    fun reopening(event: Event): Changes = changingState(event, State.ACTIVE)

    fun prioritizing(event: Event, priority: Priority): Changes = once(event, event.copy(priority = priority))

    private fun changingState(event: Event, state: State): Changes = once(event, event.copy(state = state))

    /** Deletes an entry. A session becomes what the timetable says again, and stays missed if it was at that time. */
    fun deleting(event: Event): Changes {
        val isAtUsualTime = timetable.sessionOf(event)?.isAtTimeOf(event) == true
        return if (isAtUsualTime) asUsual(event, timetable) else Changes(removed = listOf(event))
    }

    /** The form for [event]. That of a session of a class is ready to be switched to "every week". */
    fun formFor(event: Event): EventForm {
        val weekly = classOf(event) ?: return event.toForm()
        return event.toForm().copy(weekdays = setOf(weekly.weekday), color = weekly.color)
    }

    /** The weekly class that [event] is a session of, as it is on that day. */
    fun classOf(event: Event): WeeklyClass? {
        val id = event.classId ?: return null
        val day = event.classDay ?: return null
        return timetable.classOn(id, day)
    }
}
