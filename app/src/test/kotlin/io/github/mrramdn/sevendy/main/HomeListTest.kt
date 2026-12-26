package io.github.mrramdn.sevendy.main

import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.Agenda
import io.github.mrramdn.sevendy.core.Event
import io.github.mrramdn.sevendy.core.Kind
import io.github.mrramdn.sevendy.core.Look
import io.github.mrramdn.sevendy.core.Note
import io.github.mrramdn.sevendy.core.State
import io.github.mrramdn.sevendy.core.Timetable
import io.github.mrramdn.sevendy.core.WeeklyClass
import io.github.mrramdn.sevendy.core.sessionOn
import io.github.mrramdn.sevendy.course.CourseRow
import io.github.mrramdn.sevendy.note.NoteRequest
import io.github.mrramdn.sevendy.ui.Corners
import io.github.mrramdn.sevendy.ui.EntryRow
import io.github.mrramdn.sevendy.ui.Heading
import io.github.mrramdn.sevendy.ui.PageRow
import io.github.mrramdn.sevendy.ui.Sentence
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The rows of "Beranda" and of "Tugas". The 4th of January 2027 is a Monday. */
class HomeListTest {

    private val monday = LocalDate.of(2027, 1, 4)
    private val now: LocalDateTime = monday.atTime(10, 32)

    private fun weekly(id: Long, name: String, start: String, end: String) = WeeklyClass(
        id = id, name = name, weekday = DayOfWeek.MONDAY, start = LocalTime.parse(start), end = LocalTime.parse(end),
        firstDay = monday, lastDay = LocalDate.of(2027, 4, 25),
    )

    private val statistics = weekly(1, "Statistika", "09:20", "11:00")
    private val basdat = weekly(2, "Basis Data", "13:20", "15:00")
    private val table = Timetable(listOf(statistics, basdat))

    private fun deadline(id: Long, title: String, day: Long, state: State = State.ACTIVE) = Event(
        id = id, title = title, kind = Kind.DEADLINE, date = monday.plusDays(day), start = LocalTime.of(23, 59),
        state = state,
    )

    private fun rows(
        vararg saved: Event,
        with: Timetable = table,
        notes: List<Note> = emptyList(),
        at: LocalDateTime = now,
        state: HomeState = HomeState(),
    ) = Agenda(with.agenda(saved.toList()), with).homeRows(notes, at, state)

    /** What each row is, in a word: the title of an entry in quotes, and of a heading its number. */
    private fun List<PageRow>.words(): List<String> = map { row ->
        when (row) {
            is FirstRow -> "[${row.event.title}]"
            is EntryRow -> row.text.title
            is CourseRow -> "course ${row.attendance.course}"
            is Heading -> when (row.title) {
                R.string.to_remember -> "- to remember"
                R.string.over_today -> "- over"
                R.string.courses -> "- courses"
                R.string.overdue -> "- overdue"
                R.string.done -> "- done"
                else -> error("Another heading")
            }
            is Sentence -> "sentence"
            is Later -> "later: ${row.words}"
            else -> checkNotNull(row::class.simpleName)
        }
    }

    @Test
    fun `a day in the middle of the week`() {
        val tasks = arrayOf(deadline(1, "Laporan", 2), deadline(2, "Makalah", 14))
        val rows = rows(*tasks, state = HomeState(knowsCourses = true))
        val expected = listOf(
            "[Statistika]", "Basis Data", "- to remember", "Laporan", "Makalah",
            "- courses", "course Statistika", "course Basis Data",
        )
        assertEquals(expected, rows.words())
        assertEquals(Corners.FIRST to Corners.LAST, (rows[0] as FirstRow).corners to (rows[1] as EntryRow).corners)
        assertEquals("Mulai 2 jam 48 menit lagi", (rows[1] as EntryRow).text.extra)
    }

    @Test
    fun `without a timetable it asks for one, and nothing is empty for no reason`() {
        val rows = rows(deadline(1, "Laporan", 2), with = Timetable())
        assertEquals(listOf("NothingPlanned", "- to remember", "Laporan", "- courses", "NoTimetable"), rows.words())
        assertEquals(listOf("NothingPlanned", "- courses", "NoTimetable"), rows(with = Timetable()).words())
    }

    @Test
    fun `what needs to be known stands on top`() {
        val afterTerm = LocalDate.of(2027, 4, 26).atTime(8, 0)
        val rows = rows(at = afterTerm, state = HomeState(areRemindersOff = true))
        assertEquals(RemindersOff, rows[0])
        assertEquals(TermOver(basdat.lastDay, afterTerm.toLocalDate()), rows[1])
        assertEquals(NothingPlanned, rows[2])
    }

    @Test
    fun `the widgets are offered at the very end`() {
        assertEquals("OfferWidgets", rows(state = HomeState(offersWidgets = true)).words().last())
        assertEquals("OfferWidgets", rows(with = Timetable(), state = HomeState(offersWidgets = true)).words().last())
        assertEquals(emptyList<PageRow>(), rows().filterIsInstance<OfferWidgets>())
    }

    @Test
    fun `it explains how classes are counted until somebody knows it`() {
        val later = monday.plusDays(1).atTime(8, 0)
        for (at in listOf(now, later)) {
            assertEquals("sentence", rows(at = at).words().let { it[it.indexOf("- courses") + 1] })
        }
        val opened = rows(at = later, state = HomeState(knowsCourses = true))
        assertEquals(emptyList<PageRow>(), opened.filterIsInstance<Sentence>())
        val missed = rows(basdat.sessionOn(monday).copy(state = State.MISSED), at = later)
        assertEquals(emptyList<PageRow>(), missed.filterIsInstance<Sentence>())
        assertEquals("1 dari 2 kelas tidak masuk", missed.filterIsInstance<Heading>().last().words)
    }

    @Test
    fun `what is further away stays behind one row until it is opened`() {
        val tasks = (0L..5L).map { deadline(it + 1, "Tugas $it", 1 + it * 9) }.toTypedArray()
        val closed = rows(*tasks).filter { it is EntryRow && it.hasDay || it is Later }
        assertEquals(listOf("Tugas 0", "Tugas 1", "Tugas 2"), closed.words().take(3))
        assertEquals("later: Tugas 3 1 Feb, Tugas 4 10 Feb, dan 1 lagi", closed.words()[3])
        // The row below belongs to the same group.
        assertEquals(Corners.MIDDLE, (closed[2] as EntryRow).corners)
        val opened = rows(*tasks, state = HomeState(isLaterOpen = true)).filter { it is EntryRow && it.hasDay }
        assertEquals(6, opened.size)
        assertEquals(Corners.LAST, (opened.last() as EntryRow).corners)
    }

    @Test
    fun `a class that goes on leads to its note, and nothing else does`() {
        fun note(vararg saved: Event, notes: List<Note> = emptyList(), at: LocalDateTime = now) =
            (rows(*saved, notes = notes, at = at).first() as FirstRow).note

        assertEquals(NoteRequest(course = "Statistika", date = monday), note())
        val about = Note(id = 7, text = "Bab 1", course = "Statistika", date = monday)
        assertEquals(7L, note(notes = listOf(about))?.id)
        assertEquals(0L, note(notes = listOf(about.copy(date = monday.minusDays(7))))?.id)
        // Not before it has begun, and not for a meeting.
        assertNull(note(at = monday.atTime(8, 0)))
        val meeting =
            Event(id = 1, title = "Rapat", date = monday, start = LocalTime.of(8, 0), end = LocalTime.of(9, 0))
        assertNull(note(meeting, at = monday.atTime(8, 30)))
    }

    @Test
    fun `tasks stand in three groups, and one that is late is as strong as before`() {
        fun rows(vararg saved: Event) = Agenda(saved.toList()).taskRows(now)
        val all = rows(
            deadline(1, "Resume", -5, State.DONE), deadline(2, "Lama", -2), deadline(3, "Laporan", 2),
            deadline(4, "Batal", 3, State.CANCELLED),
        )
        assertEquals(listOf("Laporan", "- overdue", "Lama", "- done", "Resume"), all.words())
        assertEquals(listOf(Look.STRONG, Look.STRONG, Look.PAST), all.filterIsInstance<EntryRow>().map { it.look })
        assertEquals(listOf(Sentence(R.string.no_tasks)), rows())
        assertEquals(Sentence(R.string.all_tasks_done), rows(deadline(1, "Resume", -5, State.DONE)).first())
        assertEquals("- overdue", rows(deadline(2, "Lama", -2)).words().first())
    }
}
