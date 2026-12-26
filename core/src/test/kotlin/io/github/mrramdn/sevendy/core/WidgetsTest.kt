package io.github.mrramdn.sevendy.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What stands in the widgets. The 8th of February 2027 is a Monday. */
class WidgetsTest {

    private val monday: LocalDate = feb(8)
    private val now: LocalDateTime = monday.atTime(10, 32)

    private fun event(title: String, start: String?, end: String? = null, day: LocalDate = monday) = Event(
        title = title, date = day, start = start?.let { LocalTime.parse(it) }, end = end?.let { LocalTime.parse(it) },
    )

    private fun task(id: Long, title: String, day: LocalDate, state: State = State.ACTIVE) = Event(
        id = id, title = title, kind = Kind.DEADLINE, date = day, start = LocalTime.of(23, 59), state = state,
    )

    private fun List<DayLine>.titles() = map { it.event.title }

    private fun next(vararg events: Event, count: Int = 5): List<String> =
        upNext(Agenda(events.toList()), now, count).titles()

    @Test
    fun `what is going on comes first and what is over is gone`() {
        val over = event("Over", "07:20", "09:00")
        val going = event("Going on", "09:20", "11:00")
        val next = event("Next", "13:20")
        val later = event("Tomorrow", null, day = monday.plusDays(1))
        assertEquals(listOf("Going on", "Next", "Tomorrow"), next(over, going, next, later))
        assertEquals(listOf("Going on"), next(over, going, next, later, count = 1))
    }

    @Test
    fun `a night that began yesterday is still going on`() {
        assertEquals(listOf("Night"), next(event("Night", "20:00", "11:00", monday.minusDays(1))))
    }

    @Test
    fun `what is cancelled or done does not need anybody`() {
        val cancelled = event("Cancelled", "13:20").copy(state = State.CANCELLED)
        val done = event("Done", "23:59").copy(kind = Kind.DEADLINE, state = State.DONE)
        assertEquals(emptyList<String>(), next(cancelled, done))
    }

    @Test
    fun `a deadline is no place to go, unless nothing else is left`() {
        val report = task(1, "Laporan", monday)
        val essay = task(2, "Makalah", feb(9))
        val lecture = event("Basis Data", "13:20", day = feb(9))
        assertEquals(listOf("Basis Data"), Agenda(listOf(report, essay, lecture)).nextTwo(now).titles())
        assertEquals(listOf("Laporan", "Makalah"), Agenda(listOf(report, essay)).nextTwo(now).titles())
        assertEquals(emptyList<String>(), Agenda().nextTwo(now).titles())
    }

    @Test
    fun `the second one only names its day when that is another one`() {
        val lecture = event("Basis Data", "13:20").copy(place = "Ruang 401").line()
        assertEquals(NextText("Sen 8 Feb, 13.20", "Basis Data", "Ruang 401"), lecture.nextText(monday))
        assertEquals("13.20", lecture.nextText(monday, after = monday).moment)
        assertEquals("Sen 8 Feb, 13.20", lecture.nextText(monday, after = feb(7)).moment)
        assertEquals("another year", "Sen 8 Feb 2027, 13.20", lecture.nextText(LocalDate.of(2026, 12, 30)).moment)
    }

    @Test
    fun `without an hour or a place it says what there is`() {
        val prayer = event("Pengajian", null).copy(timeWords = "ba'da Isya").line()
        assertEquals("Sen 8 Feb, ba'da Isya", prayer.nextText(monday).moment)
        assertEquals("Ba'da Isya", prayer.nextText(monday, after = monday).moment)
        val fair = event("Pameran", null).line()
        assertEquals(NextText("", "Pameran", ""), fair.nextText(monday, after = monday))
        val call = event("Pameran", null).copy(link = "https://meet.example/a").line()
        assertEquals("Online", call.nextText(monday).place)
        val report = task(1, "Laporan", monday).copy(course = "Jaringan Komputer").line()
        assertEquals(NextText("Sen 8 Feb, batas 23.59", "Laporan", "Jaringan Komputer"), report.nextText(monday))
        val quiz = event("Kuis Statistika", "08:00").copy(course = "Statistika").line()
        assertEquals("the title says it", "", quiz.nextText(monday).place)
    }

    @Test
    fun `a task that was just ticked off keeps its place, and all others that are done are gone`() {
        val agenda = Agenda(
            listOf(
                task(1, "Lama", feb(2)), task(2, "Resume", feb(3), State.DONE), task(3, "Laporan", feb(10), State.DONE),
                task(4, "Tugas 3", feb(11)), task(5, "Proposal", feb(12)).copy(priority = Priority.HIGH),
            ),
        )
        assertEquals(listOf("Proposal", "Tugas 3", "Lama"), agenda.tasksInWidget(now).titles())
        val ticked = agenda.tasksInWidget(now, setOf(3L, 99L))
        assertEquals(listOf("Proposal", "Laporan", "Tugas 3", "Lama"), ticked.titles())
        assertEquals("as it is", State.DONE, ticked[1].event.state)
    }

    @Test
    fun `a task never says today or tomorrow`() {
        val today = task(1, "Laporan", monday).copy(course = "Jaringan Komputer").line()
        assertEquals("Sen" to "8 Feb", today.taskText(now).run { hour to end })
        assertEquals(listOf("Batas 23.59, Jaringan Komputer"), today.taskDetails(now))
        assertEquals("Sen 8 Feb, 23.59", today.narrowTaskDetails(now).first())
    }

    @Test
    fun `a task says why it stands above or below the others`() {
        val report = task(1, "Laporan", feb(10)).copy(course = "Jaringan Komputer", priority = Priority.HIGH)
        val choices = listOf("Batas 23.59, Jaringan Komputer, prioritas tinggi", "Batas 23.59, prioritas tinggi")
        assertEquals(choices, report.line().taskDetails(now))
        assertTrue(report.line().taskText(now).spoken.contains("Jaringan Komputer"))
        fun shortest(event: Event) = event.line().taskDetails(now).last()
        val paper = report.copy(priority = Priority.LOW)
        assertEquals("Batas 23.59, prioritas rendah", shortest(paper))
        assertEquals("Prioritas rendah", shortest(paper.copy(start = null)))
        val beforeClass = report.copy(start = null, timeWords = "sebelum kelas")
        assertEquals("Sebelum kelas, prioritas tinggi", shortest(beforeClass))
        // Those that are late are in the order of their day.
        assertEquals("Lewat batas 23.59, Jaringan Komputer", shortest(report.copy(date = feb(3))))
    }

    @Test
    fun `two tasks with the same title say of which course they are`() {
        val report = task(1, "Laporan akhir", feb(10)).copy(course = "Statistika", priority = Priority.HIGH)
        val choices = listOf("Batas 23.59, Statistika, prioritas tinggi", "Batas 23.59, Statistika")
        assertEquals(choices, report.line().taskDetails(now, hasNamesake = true))
    }

    @Test
    fun `without much room a task loses its weekday first, and never its date`() {
        val report = task(1, "Laporan", feb(10))
        assertEquals(listOf("Rab 10 Feb, 23.59", "10 Feb, 23.59", "10 Feb"), report.line().narrowTaskDetails(now))
        val wholeDay = report.copy(start = null)
        assertEquals(listOf("Rab 10 Feb", "10 Feb"), wholeDay.line().narrowTaskDetails(now))
        val late = task(1, "Laporan", feb(3))
        assertEquals(listOf("Lewat batas Rab 3 Feb", "Lewat 3 Feb"), late.line().narrowTaskDetails(now))
    }

    @Test
    fun `a task that is late says so, in every width`() {
        val late = task(1, "Laporan", feb(3)).copy(course = "Jaringan Komputer")
        fun details(event: Event) = event.line().taskDetails(now).single()
        assertEquals("Lewat batas 23.59, Jaringan Komputer", details(late))
        assertEquals("Lewat batas Rab 3 Feb", late.line().narrowTaskDetails(now).first())
        assertEquals("Lewat batas", details(late.copy(start = null, course = "")))
        val inWords = late.copy(start = null, timeWords = "sebelum kelas")
        assertEquals("Lewat batas, sebelum kelas, Jaringan Komputer", details(inWords))
        assertEquals("handed in after all", "Batas 23.59, Jaringan Komputer", details(late.copy(state = State.DONE)))
    }

    @Test
    fun `it holds until the first thing is over, and never longer than this day`() {
        val lecture = event("Statistika", "09:20", "11:00")
        assertEquals(monday.atTime(11, 0), Agenda(listOf(lecture, event("Rapat", "19:00"))).nextEnd(now))
        val over = event("Lama", "07:20", "09:00")
        val tomorrow = event("Besok", "09:20", day = feb(9))
        assertEquals(feb(9).atStartOfDay(), Agenda(listOf(over, tomorrow)).nextEnd(now))
        assertEquals(feb(9).atStartOfDay(), Agenda().nextEnd(now))
        val weekly = WeeklyClass(
            id = 1, name = "Basis Data", weekday = DayOfWeek.MONDAY, start = LocalTime.of(10, 0),
            end = LocalTime.of(10, 40), firstDay = monday, lastDay = monday,
        )
        val table = Timetable(listOf(weekly))
        assertEquals(monday.atTime(10, 40), Agenda(table.agenda(emptyList()), table).nextEnd(now))
    }
}
