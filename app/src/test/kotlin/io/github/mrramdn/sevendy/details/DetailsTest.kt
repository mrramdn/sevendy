package io.github.mrramdn.sevendy.details

import io.github.mrramdn.sevendy.core.Agenda
import io.github.mrramdn.sevendy.core.Break
import io.github.mrramdn.sevendy.core.Event
import io.github.mrramdn.sevendy.core.EventChange
import io.github.mrramdn.sevendy.core.Kind
import io.github.mrramdn.sevendy.core.Quotes
import io.github.mrramdn.sevendy.core.ReminderRules
import io.github.mrramdn.sevendy.core.State
import io.github.mrramdn.sevendy.core.Timetable
import io.github.mrramdn.sevendy.core.WeeklyClass
import io.github.mrramdn.sevendy.core.sessionOn
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DetailsTest {

    private val monday = LocalDate.of(2027, 1, 4)
    private val now = monday.atTime(10, 32)
    private val weekly = WeeklyClass(
        id = 1, name = "Basis Data", weekday = DayOfWeek.MONDAY, start = LocalTime.of(13, 20),
        end = LocalTime.of(15, 0), place = "Ruang 401", firstDay = monday, lastDay = LocalDate.of(2027, 4, 25),
    )
    private val timetable = Timetable(listOf(weekly))
    private val rules = ReminderRules(timetable)
    private val session = weekly.sessionOn(LocalDate.of(2027, 1, 11))
    private val moved = session.copy(date = LocalDate.of(2027, 1, 15), start = LocalTime.of(13, 0))
    private val exam = Event(
        id = 5, title = "Ujian praktikum Jarkom", kind = Kind.EXAM, course = "Jarkom", date = LocalDate.of(2027, 1, 8),
        start = LocalTime.of(10, 0), end = LocalTime.of(12, 0),
    )
    private val deadline = Event(
        id = 6, title = "Laporan praktikum", kind = Kind.DEADLINE, course = "Jaringan Komputer",
        date = LocalDate.of(2027, 1, 6), start = LocalTime.of(23, 59),
    )

    private fun details(event: Event, vararg history: EventChange) =
        Agenda(listOf(event), timetable).detailsOf(event, history.toList(), now, rules, campus = null)

    private fun change(day: Int, message: String) = EventChange(
        oldDate = LocalDate.of(2027, 1, day), oldStart = LocalTime.of(17, 20), oldPlace = "", message = message,
        quotes = Quotes(), changedAt = now,
    )

    @Test
    fun `when it reminds`() {
        assertEquals("15 menit sebelum mulai", reminderText(session, now, rules))
        assertEquals("Kamis 19.00 dan Jumat 09.00", reminderText(exam, now, rules))
        assertEquals("Kamis 19.00 dan Jumat 12.00", reminderText(moved, now, rules))
        assertEquals("Jumat 09.00", reminderText(exam, exam.date.atTime(7, 0), rules))
    }

    @Test
    fun `when it does not remind`() {
        assertEquals("", reminderText(exam, exam.date.atTime(13, 0), rules))
        assertEquals("", reminderText(exam.copy(state = State.CANCELLED), now, rules))
        assertEquals("", reminderText(deadline.copy(state = State.DONE), now, rules))
        assertEquals("", reminderText(session, now, rules.copy(remindsOfClasses = false)))
    }

    @Test
    fun `where it was before`() {
        assertEquals("Senin 11 Januari, 13.20", details(moved).before)
        assertEquals("Senin 11 Januari, 13.20", details(session.copy(start = LocalTime.of(15, 0))).before)
        assertEquals("Ruang 401", details(session.copy(place = "Ruang 512")).before)
        assertEquals("Senin 11 Januari, 13.20, Ruang 401", details(moved.copy(place = "Ruang 512")).before)
        assertEquals("Senin 11 Januari, sampai 15.00", details(session.copy(end = LocalTime.of(15, 50))).before)
        assertEquals("", details(session).before)
        assertEquals("", details(exam).before)
    }

    @Test
    fun `a class that gets its first room was without one`() {
        val roomless = timetable.copy(classes = listOf(weekly.copy(place = "")))
        fun before(event: Event) =
            Agenda(listOf(event), roomless).detailsOf(event, emptyList(), now, rules, campus = null).before

        assertEquals("Tanpa ruang", before(session))
        assertEquals("Senin 11 Januari, 13.20, tanpa ruang", before(moved))
    }

    @Test
    fun `the old hour of an own entry comes from its history`() {
        val later = exam.copy(date = LocalDate.of(2027, 1, 11), movedFrom = exam.date)

        assertEquals("Jumat 8 Januari", details(later).before)
        assertEquals("Jumat 8 Januari, 17.20", details(later, change(8, "kuis jumat")).before)
    }

    @Test
    fun `earlier messages have the newest first, and an entry typed by hand has none`() {
        val details = details(exam, change(6, "pertama"), change(7, ""), change(7, "kedua"))

        assertEquals(listOf("kedua", "pertama"), details.earlier.map { it.message })
    }

    @Test
    fun `the course is there only when the title does not name it`() {
        assertEquals("", details(exam).course)
        assertEquals("Jaringan Komputer", details(deadline).course)
        assertEquals("", details(session).course)
    }

    @Test
    fun `only a session that is as every week says so`() {
        assertEquals(weekly, details(session).weekly)
        assertNull(details(moved).weekly)
        assertNull(details(exam).weekly)
    }

    @Test
    fun `what can be done with it`() {
        assertEquals(DetailsAction.CANCEL, details(session).action)
        assertEquals(DetailsAction.RESTORE, details(moved).action)
        assertEquals(DetailsAction.RESTORE, details(session.copy(state = State.CANCELLED)).action)
        assertEquals(DetailsAction.CANCEL, details(exam).action)
        assertEquals(DetailsAction.UNCANCEL, details(exam.copy(state = State.CANCELLED)).action)
        assertEquals(DetailsAction.FINISH, details(deadline).action)
        assertEquals(DetailsAction.REOPEN, details(deadline.copy(state = State.DONE)).action)
        assertNull(details(exam.copy(date = LocalDate.of(2027, 1, 1))).action)
        // Handed in too late, but handed in.
        assertEquals(DetailsAction.FINISH, details(deadline.copy(date = LocalDate.of(2027, 1, 1))).action)
    }

    @Test
    fun `a session moved out of a holiday has no ordinary day to go back to`() {
        val holiday = timetable.copy(breaks = listOf(Break(session.date, session.date)))

        assertEquals(DetailsAction.CANCEL, Agenda(listOf(moved), holiday).actionFor(moved, now))
    }
}
