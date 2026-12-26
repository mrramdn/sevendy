package io.github.mrramdn.sevendy.main

import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.Agenda
import io.github.mrramdn.sevendy.core.AgendaDay
import io.github.mrramdn.sevendy.core.Home
import io.github.mrramdn.sevendy.core.Look
import io.github.mrramdn.sevendy.core.Note
import io.github.mrramdn.sevendy.core.firstText
import io.github.mrramdn.sevendy.core.home
import io.github.mrramdn.sevendy.core.laterText
import io.github.mrramdn.sevendy.core.lookOf
import io.github.mrramdn.sevendy.core.overText
import io.github.mrramdn.sevendy.core.text
import io.github.mrramdn.sevendy.core.timeLeft
import io.github.mrramdn.sevendy.core.words
import io.github.mrramdn.sevendy.course.CourseRow
import io.github.mrramdn.sevendy.course.squaresInRow
import io.github.mrramdn.sevendy.note.noteAbout
import io.github.mrramdn.sevendy.ui.Corners
import io.github.mrramdn.sevendy.ui.EntryRow
import io.github.mrramdn.sevendy.ui.Heading
import io.github.mrramdn.sevendy.ui.PageRow
import io.github.mrramdn.sevendy.ui.Sentence
import io.github.mrramdn.sevendy.ui.datedRows
import java.time.LocalDate
import java.time.LocalDateTime

/** The phone does not let the app remind of anything. */
data object RemindersOff : PageRow {
    override val key: String get() = "reminders"
    override val layout: Int get() = R.layout.page_reminders_off
}

/** The weekly classes ended on [lastDay], so there are none any more. */
data class TermOver(val lastDay: LocalDate, val today: LocalDate) : PageRow {
    override val key: String get() = "term"
    override val layout: Int get() = R.layout.page_term_over
}

/** Nothing is planned at all. */
data object NothingPlanned : PageRow {
    override val key: String get() = "nothing"
    override val layout: Int get() = R.layout.page_nothing
}

/** Opens what is further away, below itself. [words] say what that is. */
data class Later(val words: String) : PageRow {
    override val key: String get() = "later"
    override val layout: Int get() = R.layout.page_open
}

/** There are no weekly classes, so nothing can be said about courses. */
data object NoTimetable : PageRow {
    override val key: String get() = "no timetable"
    override val layout: Int get() = R.layout.page_open
}

/** There is no widget on the home screen of the phone, and maybe nobody knows that there could be. */
data object OfferWidgets : PageRow {
    override val key: String get() = "widgets"
    override val layout: Int get() = R.layout.page_open
}

/** What "Beranda" depends on besides the agenda and the notes. */
data class HomeState(
    val areRemindersOff: Boolean = false,
    val isLaterOpen: Boolean = false,
    /** Whoever has opened a course knows what the squares are. */
    val knowsCourses: Boolean = false,
    val offersWidgets: Boolean = false,
)

/** "Beranda" from top to bottom. */
fun Agenda.homeRows(notes: List<Note>, now: LocalDateTime, state: HomeState): List<PageRow> {
    val home = home(now)
    val today = now.toLocalDate()
    return buildList {
        if (state.areRemindersOff) add(RemindersOff)
        timetable.term?.takeIf { timetable.isOver(today) }?.let { add(TermOver(it.lastDay, today)) }
        addAll(dayRows(home, notes, now))
        if (home.toRemember.isNotEmpty()) {
            add(Heading(R.string.to_remember))
            if (state.isLaterOpen || home.later.isEmpty()) {
                addAll(timetable.datedRows(home.toRemember + home.later, now))
            } else {
                addAll(timetable.datedRows(home.toRemember, now, more = 1))
                add(Later(laterText(home.later, today)))
            }
        }
        if (home.over.isNotEmpty()) {
            add(Heading(R.string.over_today))
            home.over.forEachIndexed { index, line ->
                add(EntryRow(line, overText(line), Look.PAST, color = null, Corners.of(index, home.over.size)))
            }
        }
        addAll(courseRows(home, state))
        if (state.offersWidgets) add(OfferWidgets)
    }
}

/** The large block, and attached to it the rest of that day. */
private fun Agenda.dayRows(home: Home, notes: List<Note>, now: LocalDateTime): List<PageRow> {
    val first = home.first ?: return listOf(NothingPlanned)
    val event = first.event
    val count = home.rest.size + 1
    val day = AgendaDay(home.rest.firstOrNull()?.day ?: first.day, listOf(first) + home.rest)
    val left = timeLeft(day, now)
    val large = FirstRow(
        event = event,
        text = first.firstText(now),
        look = timetable.lookOf(first, now),
        color = timetable.colorOf(event),
        corners = Corners.of(0, count),
        note = noteAbout(event, notes, now),
    )
    return listOf(large) + home.rest.mapIndexed { index, line ->
        EntryRow(
            line = line,
            text = line.text(left = left[line.event.id].takeIf { !line.isGone }.orEmpty()),
            look = timetable.lookOf(line, now),
            color = timetable.colorOf(line.event),
            corners = Corners.of(index + 1, count),
        )
    }
}

private fun courseRows(home: Home, state: HomeState): List<PageRow> = buildList {
    val courses = home.courses
    add(Heading(R.string.courses, courses.words()))
    if (courses.isEmpty()) {
        add(NoTimetable)
        return@buildList
    }
    if (!state.knowsCourses && courses.all { it.missed == 0 }) add(Sentence(R.string.courses_note))
    val inRow = courses.squaresInRow()
    courses.forEachIndexed { index, course -> add(CourseRow(course, inRow, Corners.of(index, courses.size))) }
}
