package io.github.mrramdn.sevendy.core

/** What becomes of one item of the message. */
sealed interface Row {
    /** Its place in [MessageSheet.items]. */
    val item: Int
    val draft: Draft

    /** False when saving leaves this row out. */
    val isIncluded: Boolean

    /** [wasNotFound]: a change of something that is not in the agenda. */
    data class New(
        override val item: Int,
        override val draft: Draft,
        override val isIncluded: Boolean,
        val event: Event,
        val isOver: Boolean,
        val wasNotFound: Boolean,
        val clash: Clash? = null,
    ) : Row

    data class Moved(
        override val item: Int,
        override val draft: Draft,
        override val isIncluded: Boolean,
        val before: Event,
        val after: Event,
        val clash: Clash? = null,
    ) : Row {
        /** "Mulai sekarang jam 10, minggu depan masih jam 8": this one is news only next to the change of its class. */
        val stays: Boolean get() = after.saysTheSameAs(before)
    }

    /** In the agenda already, and this message adds something. */
    data class Completed(
        override val item: Int,
        override val draft: Draft,
        override val isIncluded: Boolean,
        val before: Event,
        val after: Event,
        val clash: Clash? = null,
    ) : Row

    /** [isForGood]: a weekly class that is off on every day that is left. */
    data class Cancelled(
        override val item: Int,
        override val draft: Draft,
        override val isIncluded: Boolean,
        val changed: List<Changed>,
        val isForGood: Boolean,
    ) : Row

    /** In the agenda already. There is nothing to save. */
    data class Known(override val item: Int, override val draft: Draft, val events: List<Event>) : Row {
        override val isIncluded get() = false
    }

    /** A cancellation of something that is not in the agenda. */
    data class NotThere(override val item: Int, override val draft: Draft) : Row {
        override val isIncluded get() = false
    }

    /** A class for the weekly timetable, held during the [MessageSheet.term]. */
    data class NewClass(
        override val item: Int,
        override val draft: Draft,
        override val isIncluded: Boolean,
        val new: WeeklyClass,
        val clash: Clash? = null,
    ) : Row

    /** A weekly class that is different for good, from the first day of [after]. */
    data class ClassChanged(
        override val item: Int,
        override val draft: Draft,
        override val isIncluded: Boolean,
        val before: WeeklyClass,
        val after: WeeklyClass,
        val clash: Clash? = null,
    ) : Row

    /** It waits for an answer of the user. */
    sealed interface Question : Row

    data class WhichEntry(
        override val item: Int,
        override val draft: Draft,
        override val isIncluded: Boolean,
        val entries: List<Event>,
    ) : Question {
        /** "Semua kelas besok online". Two weeks of one class or one new hour for all of them is hardly meant. */
        val canBeAll: Boolean
            get() {
                val classes = entries.mapNotNull { it.classId }
                val isChangeForAll = draft.start == null && classes.size == classes.distinct().size
                return entries.size > 1 && (draft.action == Action.CANCEL || isChangeForAll)
            }
    }

    /** [event] is the entry that moves, or null for a new one. [isWeekly]: that one comes back every week. */
    data class WhichDay(
        override val item: Int,
        override val draft: Draft,
        override val isIncluded: Boolean,
        val event: Event?,
        val ask: DateAnswer.Ask,
        val isWeekly: Boolean = false,
    ) : Question

    data class WhichHour(
        override val item: Int,
        override val draft: Draft,
        override val isIncluded: Boolean,
        val event: Event,
    ) : Question
}

/** What the row does to entries that are there already. */
internal fun Row.news(): List<Changed> = when (this) {
    is Row.Moved -> listOf(Changed(before, after))
    is Row.Completed -> listOf(Changed(before, after))
    is Row.Cancelled -> changed
    else -> emptyList()
}

/** Null when there is nothing in the row that a form could change. */
fun Row.toForm(): EventForm? = when (this) {
    is Row.New -> event.toForm()
    is Row.Moved -> after.toForm()
    is Row.Completed -> after.toForm()
    // The form shows the course when it is held only once after all.
    is Row.NewClass -> new.toForm().copy(course = draft.course)
    is Row.ClassChanged -> after.toForm()
    is Row.Cancelled, is Row.Known, is Row.NotThere, is Row.Question -> null
}
