package io.github.mrramdn.sevendy.main

import io.github.mrramdn.sevendy.core.Agenda
import io.github.mrramdn.sevendy.core.Event
import io.github.mrramdn.sevendy.core.Kind
import io.github.mrramdn.sevendy.core.Timetable
import io.github.mrramdn.sevendy.core.WeeklyClass
import io.github.mrramdn.sevendy.ui.DayRow
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Test

class DayListTest {

    private val monday = LocalDate.of(2027, 1, 4)
    private val now: LocalDateTime = monday.atTime(10, 32)
    private val basdat = WeeklyClass(
        id = 1, name = "Basis Data", weekday = DayOfWeek.MONDAY, start = LocalTime.of(13, 20),
        end = LocalTime.of(15, 0), firstDay = monday, lastDay = LocalDate.of(2027, 4, 25),
    )
    private val exam = Event(
        id = 1, title = "UAS Statistika", kind = Kind.EXAM, date = LocalDate.of(2027, 2, 1), start = LocalTime.of(8, 0),
    )

    private fun agenda(events: List<Event>, table: Timetable = Timetable()) = Agenda(table.agenda(events), table)

    private fun titles(rows: List<DayRow>): List<String> =
        rows.map { if (it is DayRow.Block) it.line.event.title else checkNotNull(it::class.simpleName) }

    @Test
    fun `classes stand in the first week, and after that only what is not as every week`() {
        val rows = agenda(listOf(exam), Timetable(listOf(basdat))).daysAhead(now)

        assertEquals(listOf("Basis Data", "Nothing", "Later", "UAS Statistika"), titles(rows))
        assertEquals(DayRow.Later(hidesClasses = true), rows[2])
        assertEquals("Mulai 2 jam 48 menit lagi", (rows[0] as DayRow.Block).text.extra)
    }

    @Test
    fun `without a timetable nothing is hidden`() {
        val rows = agenda(listOf(exam)).daysAhead(now)

        assertEquals(listOf("Nothing", "Nothing", "Later", "UAS Statistika"), titles(rows))
        assertEquals(DayRow.Later(hidesClasses = false), rows[2])
    }

    @Test
    fun `after the term today and tomorrow are still there, without anything`() {
        val rows = agenda(emptyList(), Timetable(listOf(basdat))).daysAhead(LocalDate.of(2027, 4, 26).atTime(8, 0))
        assertEquals(listOf("Nothing", "Nothing"), titles(rows))
    }
}
