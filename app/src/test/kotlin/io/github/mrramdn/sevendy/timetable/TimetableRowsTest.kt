package io.github.mrramdn.sevendy.timetable

import io.github.mrramdn.sevendy.core.Break
import io.github.mrramdn.sevendy.core.Term
import io.github.mrramdn.sevendy.core.Timetable
import io.github.mrramdn.sevendy.core.WeeklyClass
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TimetableRowsTest {

    private val term = Term(day(1, 4), day(4, 25))
    private val basdat = weekly(1, "Basis Data", DayOfWeek.MONDAY, 13)
    private val statistika = weekly(2, "Statistika", DayOfWeek.MONDAY, 9)
    private val table = Timetable(listOf(basdat, statistika))
        .changedTo(basdat.copy(weekday = DayOfWeek.WEDNESDAY, firstDay = day(1, 18)))

    private fun day(month: Int, day: Int): LocalDate = LocalDate.of(2027, month, day)

    private fun weekly(id: Long, name: String, weekday: DayOfWeek, hour: Int) = WeeklyClass(
        id = id, name = name, weekday = weekday, start = LocalTime.of(hour, 20), firstDay = term.firstDay,
        lastDay = term.lastDay,
    )

    private fun shownOn(today: LocalDate): List<String> =
        table.partsOn(today).map { "${it.weekday} ${it.name}" }

    @Test
    fun `a class that changes is there twice until the change`() {
        assertEquals(listOf("MONDAY Statistika", "MONDAY Basis Data", "WEDNESDAY Basis Data"), shownOn(day(1, 17)))
        assertEquals(listOf("MONDAY Statistika", "WEDNESDAY Basis Data"), shownOn(day(1, 18)))
        assertEquals(3, table.classes.map { it.rowId }.toSet().size)
    }

    @Test
    fun `after the term every class is still there once`() {
        assertFalse(table.isOver(term.lastDay))
        assertTrue(table.isOver(day(4, 26)))
        assertEquals(listOf("MONDAY Statistika", "WEDNESDAY Basis Data"), shownOn(day(7, 1)))
        assertFalse(Timetable().isOver(day(7, 1)))
    }

    @Test
    fun `classes of an earlier term do not come back after the next one`() {
        val next = table + weekly(0, "Kalkulus", DayOfWeek.FRIDAY, 8)
            .copy(firstDay = day(8, 30), lastDay = day(12, 19))
        assertEquals(listOf("Kalkulus"), next.partsOn(day(9, 1)).map { it.name })
        assertEquals(listOf("Kalkulus"), next.partsOn(day(12, 31)).map { it.name })
    }

    @Test
    fun `the words for days without classes`() {
        val today = day(1, 4)
        assertEquals("1 sampai 13 Maret", Break(day(3, 1), day(3, 13)).words(today))
        assertEquals("17 Maret", Break(day(3, 17), day(3, 17)).words(today))
        assertEquals(
            "20 Desember 2027 sampai 2 Januari 2028",
            Break(day(12, 20), LocalDate.of(2028, 1, 2)).words(today),
        )
    }
}
