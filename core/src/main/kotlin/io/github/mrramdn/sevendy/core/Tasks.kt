package io.github.mrramdn.sevendy.core

import java.time.LocalDateTime

/** What "Tugas" shows. A deadline that was cancelled is nothing to do any more, so it is in none of these. */
data class Tasks(
    /** What matters most comes first, and then what is due first. */
    val open: List<DayLine>,
    /** Not ticked off in time, the last one first. */
    val overdue: List<DayLine>,
    /** The last one first. */
    val done: List<DayLine>,
)

fun Agenda.tasks(now: LocalDateTime): Tasks {
    val all = events.filter { it.kind == Kind.DEADLINE }
    val (overdue, open) = all.filter { it.state == State.ACTIVE }.partition { it.isOver(now) }
    return Tasks(
        open = open.sortedBy { it.priority }.map { it.line() },
        overdue = overdue.asReversed().map { it.line() },
        done = all.filter { it.state == State.DONE }.asReversed().map { it.line() },
    )
}
