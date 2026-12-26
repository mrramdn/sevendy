package io.github.mrramdn.sevendy.timetable

import android.app.Application
import androidx.lifecycle.SavedStateHandle
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.Break
import io.github.mrramdn.sevendy.core.Changes
import io.github.mrramdn.sevendy.core.EventForm
import io.github.mrramdn.sevendy.core.Term
import io.github.mrramdn.sevendy.core.Timetable
import io.github.mrramdn.sevendy.core.WeeklyClass
import io.github.mrramdn.sevendy.form.FormResult
import io.github.mrramdn.sevendy.ui.AgendaViewModel
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull

data class ShownTimetable(val timetable: Timetable, val today: LocalDate)

class TimetableViewModel(app: Application, saved: SavedStateHandle) : AgendaViewModel(app) {

    private val form = EditedClass(saved)

    val shown: Flow<ShownTimetable> = combine(agenda.filterNotNull(), now) { agenda, now ->
        ShownTimetable(agenda.timetable, now.toLocalDate())
    }.distinctUntilChanged()

    val timetable: Timetable get() = agenda.value?.timetable ?: Timetable()
    val today: LocalDate get() = sevendy.now().toLocalDate()

    fun find(rowId: Long): WeeklyClass? = timetable.classes.find { it.rowId == rowId }

    fun edit(weekly: WeeklyClass) = form.remember(weekly)

    /** The class for which the form is open. Null when it is gone by now. */
    val edited: WeeklyClass? get() = form.findIn(timetable)

    fun add(form: EventForm) = save(R.string.saved) { it.adding(form, today) }

    fun finishEditing(result: FormResult) = form.save(this, result, today)

    fun changeTerm(change: (Term) -> Term) = save(R.string.saved) { agenda ->
        agenda.timetable.term?.let { agenda.during(change(it), today) } ?: Changes()
    }

    fun addBreak(new: Break) = save(R.string.saved) { it.withBreaks((it.timetable.breaks + new).distinct()) }

    fun deleteBreak(old: Break) = save(R.string.deleted) { it.withBreaks(it.timetable.breaks - old) }
}
