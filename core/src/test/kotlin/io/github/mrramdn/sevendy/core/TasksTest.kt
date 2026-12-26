package io.github.mrramdn.sevendy.core

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Test

/** The 8th of February 2027 is a Monday. */
class TasksTest {

    private val now: LocalDateTime = feb(8).atTime(10, 32)

    private fun task(title: String, day: LocalDate, priority: Priority = Priority.MEDIUM, state: State = State.ACTIVE) =
        Event(
            id = 1, title = title, kind = Kind.DEADLINE, date = day, start = LocalTime.of(23, 59),
            priority = priority, state = state,
        )

    @Test
    fun `what matters most comes first, and what is due first after that`() {
        val events = listOf(
            task("Resume", feb(1), state = State.DONE),
            task("Lama", feb(2)),
            task("Kemarin", feb(7), Priority.HIGH),
            task("Tugas 3", feb(8), state = State.DONE),
            Event(id = 9, title = "Rapat", date = feb(9)),
            task("Batal", feb(9), state = State.CANCELLED),
            task("Poster", feb(10), Priority.LOW),
            task("Laporan", feb(11)),
            task("Proposal", feb(12), Priority.HIGH),
            task("Makalah", feb(22)),
        )
        val tasks = Agenda(events).tasks(now)
        fun List<DayLine>.titles() = map { it.event.title }
        assertEquals(listOf("Proposal", "Laporan", "Makalah", "Poster"), tasks.open.titles())
        assertEquals(listOf("Kemarin", "Lama"), tasks.overdue.titles())
        assertEquals(listOf("Tugas 3", "Resume"), tasks.done.titles())
    }

    @Test
    fun `the day stands on the left, and the hour next to the course`() {
        val report = task("Laporan praktikum", feb(10), Priority.HIGH).copy(course = "Jaringan Komputer")
        val text = report.line().datedText(now)
        assertEquals("Rab" to "10 Feb", text.hour to text.end)
        assertEquals("Batas 23.59, Jaringan Komputer", text.details)
        assertEquals("Prioritas tinggi", text.extra)
        val spoken = "Laporan praktikum, Rabu 10 Februari, Batas 23.59, Jaringan Komputer, Prioritas tinggi"
        assertEquals(spoken, text.spoken)

        assertEquals("Hari ini", report.copy(date = feb(8)).line().datedText(now).hour)
        assertEquals("Besok", report.copy(date = feb(9)).line().datedText(now).hour)
        val late = report.copy(date = feb(7), priority = Priority.LOW).line().datedText(now)
        assertEquals("Min" to "Sudah lewat batas\nPrioritas rendah", late.hour to late.extra)
        // Without an hour, and handed in.
        val done = task("Resume", feb(1), state = State.DONE).copy(start = null).line().datedText(now)
        assertEquals("" to "", done.details to done.extra)
        assertEquals("Resume, Senin 1 Februari, sudah selesai", done.spoken)
    }

    @Test
    fun `a task of another year says so`() {
        val old = Event(1, "Makalah", Kind.DEADLINE, date = LocalDate.of(2026, 2, 22)).line()
        assertEquals("22 Feb\n2026", old.datedText(now).end)
        assertEquals("Makalah 22 Feb 2026", laterText(listOf(old), now.toLocalDate()))
        // There is no room for it in a widget.
        assertEquals("22 Feb", old.taskText(now).end)
        assertEquals("Lewat 22 Feb", old.narrowTaskDetails(now).last())
    }

    @Test
    fun `everything else has its hour before the place`() {
        val quiz = Event(
            title = "Kuis Mobile Programming", kind = Kind.EXAM, date = feb(12), start = LocalTime.of(17, 20),
            end = LocalTime.of(18, 20), place = "Ruang 305", bring = listOf("laptop"), movedFrom = feb(5),
        )
        val text = quiz.line().datedText(now)
        assertEquals("17.20, Ruang 305, bawa laptop", text.details)
        assertEquals("Tadinya Jumat 5", text.extra)
        // On the day it left there is only where it went.
        val old = DayLine(quiz.copy(movedFrom = feb(10)), LocalTime.of(13, 20), isGone = true).datedText(now)
        assertEquals("Rab" to "10 Feb", old.hour to old.end)
        assertEquals("13.20" to "Pindah ke Jumat 12, 17.20", old.details to old.extra)
        val cancelled = quiz.copy(state = State.CANCELLED, movedFrom = null, bring = emptyList())
        assertEquals("17.20, Ruang 305" to "Batal", cancelled.line().datedText(now).let { it.details to it.extra })
    }
}
