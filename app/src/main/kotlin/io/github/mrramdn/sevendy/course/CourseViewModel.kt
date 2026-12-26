package io.github.mrramdn.sevendy.course

import android.app.Application
import androidx.lifecycle.SavedStateHandle
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.Agenda
import io.github.mrramdn.sevendy.core.Course
import io.github.mrramdn.sevendy.core.EventForm
import io.github.mrramdn.sevendy.core.Presence
import io.github.mrramdn.sevendy.core.WeeklyClass
import io.github.mrramdn.sevendy.core.canBeMissed
import io.github.mrramdn.sevendy.core.course
import io.github.mrramdn.sevendy.details.EntryViewModel
import io.github.mrramdn.sevendy.form.FormResult
import io.github.mrramdn.sevendy.timetable.EditedClass
import io.github.mrramdn.sevendy.ui.Said
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull

private const val CLASS_IDS = "class_ids"

class CourseViewModel(app: Application, private val saved: SavedStateHandle) : EntryViewModel(app) {

    private val form = EditedClass(saved)
    private var lastSaid: Said? = null

    /** Null as soon as the course is gone. */
    val shown: Flow<ShownCourse?> = combine(agenda.filterNotNull(), notes.filterNotNull(), now) { agenda, notes, now ->
        agenda.find(now)?.let {
            // Before the first class there is nothing to tap yet, so "Beranda" still has to explain it afterwards.
            if (it.attendance.sessions.any { (event) -> agenda.canBeMissed(event, now) }) {
                sevendy.choices.knowsCourses = true
            }
            agenda.shownCourse(it, notes, now, sevendy.resources, sevendy.choices.knowsSquares)
        }
    }.distinctUntilChanged()

    /**
     * The page is about a course, and that can be there without the class with which it was opened. So it remembers the
     * other classes of the course as well.
     */
    private fun Agenda.find(now: LocalDateTime): Course? {
        val ids = saved.get<LongArray>(CLASS_IDS)?.toList() ?: listOf(checkNotNull(saved.get<Long>(CLASS_ID)))
        val course = ids.firstNotNullOfOrNull { course(it, now) }
        if (course != null) {
            // The one with which it was opened stays the first one.
            val own = course.classes.map { it.id }
            saved[CLASS_IDS] = (ids.filter { it in own } + own).distinct().toLongArray()
        }
        return course
    }

    private val today: LocalDate get() = sevendy.now().toLocalDate()

    /** A tap on the date of a class that has begun: the user was not there, or was there after all. */
    fun mark(square: SessionSquare) {
        sevendy.choices.knowsSquares = true
        if (square.presence == Presence.MISSED) {
            saveEntry(square.event.id, R.string.course_said_attended, Agenda::reopening)
        } else {
            saveEntry(square.event.id, R.string.course_said_missed, Agenda::missing)
        }
    }

    fun add(new: EventForm) = save(R.string.saved) { it.adding(new, today) }

    fun edit(weekly: WeeklyClass) = form.remember(weekly)

    /** The class for which the form is open. Null when it is gone by now. */
    val edited: WeeklyClass? get() = agenda.value?.timetable?.let { form.findIn(it) }

    fun finishEditing(result: FormResult) = form.save(this, result, today)

    override fun say(line: Said) {
        lastSaid = line
        super.say(line)
    }

    /** What was said about the write that took the course away. Null when somebody else did that. */
    suspend fun lastWords(): Said? {
        untilSaved()
        return lastSaid?.takeIf { it.undo == sevendy.store.version.value }
    }
}
