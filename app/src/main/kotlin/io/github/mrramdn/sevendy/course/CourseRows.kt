package io.github.mrramdn.sevendy.course

import android.content.res.Resources
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.Agenda
import io.github.mrramdn.sevendy.core.Attendance
import io.github.mrramdn.sevendy.core.Course
import io.github.mrramdn.sevendy.core.Event
import io.github.mrramdn.sevendy.core.Look
import io.github.mrramdn.sevendy.core.Note
import io.github.mrramdn.sevendy.core.Presence
import io.github.mrramdn.sevendy.core.WeeklyClass
import io.github.mrramdn.sevendy.core.attendance
import io.github.mrramdn.sevendy.core.canBeMissed
import io.github.mrramdn.sevendy.core.inWords
import io.github.mrramdn.sevendy.core.lectureToNote
import io.github.mrramdn.sevendy.note.NoteRequest
import io.github.mrramdn.sevendy.note.noteAbout
import io.github.mrramdn.sevendy.note.noteRows
import io.github.mrramdn.sevendy.note.requestAbout
import io.github.mrramdn.sevendy.timetable.partsOn
import io.github.mrramdn.sevendy.timetable.validity
import io.github.mrramdn.sevendy.ui.Heading
import io.github.mrramdn.sevendy.ui.PageRow
import io.github.mrramdn.sevendy.ui.Palette
import io.github.mrramdn.sevendy.ui.Sentence
import io.github.mrramdn.sevendy.ui.datedRows
import java.time.LocalDate
import java.time.LocalDateTime

/** What the page of a course shows. */
data class ShownCourse(
    val name: String,
    val color: Int?,
    /** Its weekly classes as "Jadwal kuliah" has them: one that changes halfway the term is there twice. */
    val classes: List<WeeklyClass>,
    val rows: List<PageRow>,
    /** What the button for a note opens. */
    val note: NoteRequest,
)

/** The top of the page: the name, and below it when and where each class of the week is. */
data class CourseHead(val name: String, val classes: List<String>, val color: Int?) : PageRow {
    override val key: String get() = "head"
    override val layout: Int get() = R.layout.course_head

    fun showIn(view: View) {
        val ink = Palette(view.context).coat(Look.QUIET, color).ink
        view.findViewById<TextView>(R.id.course_title).run {
            text = name
            setTextColor(ink)
        }
        val list: LinearLayout = view.findViewById(R.id.course_classes)
        list.removeAllViews()
        for (words in classes) {
            val line = LayoutInflater.from(view.context).inflate(R.layout.course_class, list, false) as TextView
            line.text = words
            line.setTextColor(ink)
            list.addView(line)
        }
    }
}

/** One class of the term. [canBeMissed] is true from its start on, and then a tap marks it. */
data class SessionSquare(
    val event: Event,
    val presence: Presence,
    val today: LocalDate,
    val canBeMissed: Boolean,
)

/** All classes of the term, each with its date. */
data class SessionsRow(val squares: List<SessionSquare>, val color: Int?) : PageRow {
    override val key: String get() = "sessions"
    override val layout: Int get() = R.layout.course_sessions
}

/** The page of [course] from top to bottom. A part without anything in it is left out. */
fun Agenda.shownCourse(
    course: Course,
    notes: List<Note>,
    now: LocalDateTime,
    resources: Resources,
    knowsSquares: Boolean,
): ShownCourse {
    val attendance = course.attendance
    val today = now.toLocalDate()
    val ids = course.classes.map { it.id }.toSet()
    val classes = timetable.partsOn(today).filter { it.id in ids }
    val own = notes.filter { it.course.equals(attendance.course, ignoreCase = true) }
    val rows = buildList {
        add(CourseHead(attendance.course, classes.map { words(it, today, resources) }, attendance.color))
        addAll(presenceRows(attendance, now, knowsSquares))
        if (course.toRemember.isNotEmpty()) {
            add(Heading(R.string.to_remember))
            addAll(timetable.datedRows(course.toRemember, now))
        }
        if (own.isNotEmpty()) {
            add(Heading(R.string.place_notes))
            addAll(timetable.noteRows(own, today, hasCourse = false))
        }
    }
    return ShownCourse(attendance.course, attendance.color, classes, rows, noteFor(attendance.course, notes, now))
}

/** "Senin 13.20 sampai 15.00, Ruang 401. Mulai 18 Januari" */
private fun Agenda.words(weekly: WeeklyClass, today: LocalDate, resources: Resources): String =
    listOf(weekly.inWords(), timetable.validity(weekly, today, resources)).filter { it.isNotEmpty() }.joinToString(". ")

private fun Agenda.presenceRows(course: Attendance, now: LocalDateTime, knowsSquares: Boolean): List<PageRow> {
    if (course.sessions.isEmpty()) return emptyList()
    val today = now.toLocalDate()
    val squares = course.sessions.map { (event, presence) ->
        SessionSquare(event, presence, today, canBeMissed(event, now))
    }
    val isNew = !knowsSquares && attendance(now).all { it.missed == 0 }
    return buildList {
        add(Heading(R.string.course_presence, course.words))
        add(SessionsRow(squares, course.color))
        // Below the squares, so that they stay where they are when it goes after the first tap.
        val canTap = squares.any { it.canBeMissed }
        if (isNew) add(Sentence(if (canTap) R.string.course_presence_note else R.string.course_presence_later))
    }
}

/** The note about the lecture of this course that goes on or has just ended, or else that of today. */
private fun Agenda.noteFor(course: String, notes: List<Note>, now: LocalDateTime): NoteRequest =
    lectureToNote(now, course)?.let { noteAbout(it, notes, now) } ?: notes.requestAbout(course, now.toLocalDate())
