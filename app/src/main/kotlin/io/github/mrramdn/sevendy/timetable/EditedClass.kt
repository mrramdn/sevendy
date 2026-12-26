package io.github.mrramdn.sevendy.timetable

import androidx.lifecycle.SavedStateHandle
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.Changes
import io.github.mrramdn.sevendy.core.Kind
import io.github.mrramdn.sevendy.core.Timetable
import io.github.mrramdn.sevendy.core.WeeklyClass
import io.github.mrramdn.sevendy.core.onto
import io.github.mrramdn.sevendy.core.toForm
import io.github.mrramdn.sevendy.form.FormEnd
import io.github.mrramdn.sevendy.form.FormRequest
import io.github.mrramdn.sevendy.form.FormResult
import io.github.mrramdn.sevendy.form.Weekly
import io.github.mrramdn.sevendy.form.changeWords
import io.github.mrramdn.sevendy.ui.AgendaViewModel
import io.github.mrramdn.sevendy.ui.Said
import java.time.LocalDate
import kotlinx.coroutines.Deferred

private const val EDITED = "edited"

/**
 * The weekly class for which the form is open, on "Jadwal kuliah" or on the page of a course. [saved] keeps it when the
 * system stops the app behind the form.
 */
class EditedClass(private val saved: SavedStateHandle) {

    fun remember(weekly: WeeklyClass) {
        saved[EDITED] = weekly.rowId
    }

    /** Null when it is gone by now. */
    fun findIn(timetable: Timetable): WeeklyClass? = timetable.classes.find { it.rowId == saved.get<Long>(EDITED) }

    /** Saves with [model] what came back from the form. Gives what went wrong, as [AgendaViewModel.save] does. */
    fun save(model: AgendaViewModel, result: FormResult, today: LocalDate): Deferred<Int?> {
        val isDeleted = result.end == FormEnd.DELETE
        return model.save(if (isDeleted) R.string.deleted else R.string.saved) { agenda ->
            val weekly = findIn(agenda.timetable)
            when {
                // A message can have changed the timetable while the form was open.
                weekly == null -> Changes().also { model.say(Said(R.string.changed_elsewhere)) }
                isDeleted -> agenda.deletingClass(weekly.id)
                else -> agenda.changingClass(weekly, result.form.onto(weekly.toForm(), result.opened), today)
            }
        }
    }
}

/** The form for a class that is in the timetable already. */
fun formFor(weekly: WeeklyClass): FormRequest {
    val isClass = weekly.kind == Kind.CLASS
    return FormRequest(
        form = weekly.toForm(),
        title = weekly.kind.changeWords,
        weekly = Weekly.ALWAYS,
        isNew = false,
        classId = weekly.id,
        delete = if (isClass) R.string.timetable_delete_class else R.string.delete_event,
    )
}
