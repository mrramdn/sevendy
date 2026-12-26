package io.github.mrramdn.sevendy.details

import androidx.annotation.StringRes
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.Agenda
import io.github.mrramdn.sevendy.core.Changes
import io.github.mrramdn.sevendy.core.Event
import io.github.mrramdn.sevendy.core.Kind
import io.github.mrramdn.sevendy.core.State
import io.github.mrramdn.sevendy.core.canBeMissed
import io.github.mrramdn.sevendy.core.isOver
import java.time.LocalDateTime

/** What the grey button does: [label] is written on it, and [said] stands at the bottom of the screen after it. */
enum class DetailsAction(
    @StringRes val label: Int,
    @StringRes val said: Int,
    val change: Agenda.(Event) -> Changes,
) {
    FINISH(R.string.mark_done, R.string.finished, Agenda::finishing),
    REOPEN(R.string.details_reopen, R.string.reopened, Agenda::reopening),
    RESTORE(R.string.details_restore, R.string.details_restore_said, Agenda::deleting),
    CANCEL(R.string.details_cancel, R.string.details_cancel_said, Agenda::cancelling),
    UNCANCEL(R.string.details_uncancel, R.string.details_uncancel_said, Agenda::reopening),

    /** The same for a class that has been held. */
    UNCANCEL_HELD(R.string.details_uncancel, R.string.details_uncancel_held_said, Agenda::reopening),
}

/** Null when there is nothing left to do but to change it. Whether somebody was there is a choice of its own. */
fun Agenda.actionFor(event: Event, now: LocalDateTime): DetailsAction? {
    // One that was moved out of a holiday has no ordinary day to go back to.
    val isChangedSession = timetable.sessionOf(event) != null && !timetable.isRegular(event)
    // By its hours. The rule in core keeps a cancelled one until midnight, so that nobody misses that.
    val held = event.copy(state = State.ACTIVE)
    val isOver = held.isOver(now)
    return when {
        // Afterwards its ordinary day is of no use any more, also when it was cancelled by mistake.
        isChangedSession && !isOver -> DetailsAction.RESTORE
        event.state == State.CANCELLED ->
            if (canBeMissed(held, now)) DetailsAction.UNCANCEL_HELD else DetailsAction.UNCANCEL
        event.state == State.DONE -> DetailsAction.REOPEN
        event.kind == Kind.DEADLINE -> DetailsAction.FINISH
        isOver && !canBeMissed(event, now) -> null
        // Also for a class that is over, because the lecturer may never have come.
        else -> DetailsAction.CANCEL
    }
}
