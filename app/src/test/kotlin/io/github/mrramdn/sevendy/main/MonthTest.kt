package io.github.mrramdn.sevendy.main

import io.github.mrramdn.sevendy.core.Agenda
import io.github.mrramdn.sevendy.core.Event
import io.github.mrramdn.sevendy.core.Kind
import io.github.mrramdn.sevendy.core.Timetable
import io.github.mrramdn.sevendy.core.WeeklyClass
import io.github.mrramdn.sevendy.core.label
import io.github.mrramdn.sevendy.ui.DayRow
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MonthTest {

    private val january = LocalDate.of(2027, 1, 1)
    private val today = LocalDate.of(2027, 1, 4)
    private val now = today.atTime(10, 32)

    private fun event(id: Long, title: String, kind: Kind, day: Int) =
        Event(id = id, title = title, kind = kind, date = january.withDayOfMonth(day), start = LocalTime.of(8, 0))

    private fun month(first: LocalDate, vararg events: Event) = Agenda(events.toList()).monthOf(first, first, now)

    @Test
    fun `every day of a month has the same page, and the page gives its first day`() {
        assertEquals(january, monthOf(monthPageOf(january)))
        assertEquals(january, monthOf(monthPageOf(LocalDate.of(2027, 1, 31))))
        assertEquals(monthPageOf(january) - 1, monthPageOf(LocalDate.of(2026, 12, 31)))
        for (page in listOf(0, 11, 684, MONTH_PAGES - 1)) {
            assertEquals(page, monthPageOf(monthOf(page)))
        }
    }

    @Test
    fun `the calendar has whole weeks`() {
        val days = month(january).days

        assertEquals(LocalDate.of(2026, 12, 28), days.first().date)
        assertEquals(LocalDate.of(2027, 1, 31), days.last().date)
        assertFalse(days.first().isInMonth)
        assertTrue(days.last().isInMonth)
        // February 2027 begins on a Monday, and May 2027 on a Saturday.
        assertEquals(4 * 7, month(LocalDate.of(2027, 2, 1)).days.size)
        assertEquals(6 * 7, month(LocalDate.of(2027, 5, 1)).days.size)
    }

    @Test
    fun `two entries have a pill each, and with three there is one and a number`() {
        val exam = event(1, "UAS Statistika", Kind.EXAM, 20)
        val deadline = event(2, "Laporan", Kind.DEADLINE, 20)
        val meeting = event(3, "Rapat himpunan", Kind.MEETING, 20)

        fun pills(vararg events: Event): Pair<List<String>, Int> {
            val day = month(january, *events).days.single { it.date.dayOfMonth == 20 }
            return day.pills.map { it.line.label() } to day.more
        }

        assertEquals(listOf("UAS", "Tugas") to 0, pills(deadline, exam))
        assertEquals(listOf("UAS") to 2, pills(meeting, deadline, exam))
    }

    @Test
    fun `what is as every week is no pill`() {
        val weekly = WeeklyClass(
            id = 1, name = "Statistika", weekday = DayOfWeek.MONDAY, start = LocalTime.of(9, 20),
            firstDay = today, lastDay = today.plusWeeks(15),
        )
        val timetable = Timetable(listOf(weekly))
        val month = Agenda(timetable.agenda(emptyList()), timetable).monthOf(january, today, now)
        val day = month.days.single { it.isToday }

        assertEquals(1, day.regular.size)
        assertTrue(day.pills.isEmpty())
        assertTrue(day.isPicked)
        assertEquals("Statistika", (month.picked.single() as DayRow.Block).text.title)
    }

    @Test
    fun `a day without anything says so`() {
        assertTrue(month(january).picked.single() is DayRow.Nothing)
    }
}
