package io.github.mrramdn.sevendy.main

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RangeTest {

    private val today = LocalDate.of(2027, 1, 14)

    @Test
    fun `a week further is the same weekday`() {
        assertEquals(LocalDate.of(2027, 1, 21), Range.WEEK.move(today, 1, today))
        assertEquals(LocalDate.of(2026, 12, 31), Range.WEEK.move(today, -2, today))
    }

    @Test
    fun `another month begins on its first day, and this one on today`() {
        assertEquals(LocalDate.of(2027, 2, 1), Range.MONTH.move(LocalDate.of(2027, 1, 31), 1, today))
        assertEquals(LocalDate.of(2026, 12, 1), Range.MONTH.move(today, -1, today))
        assertEquals(today, Range.MONTH.move(LocalDate.of(2027, 2, 1), -1, today))
    }

    @Test
    fun `a week goes on when the month or the year ends in it`() {
        val thursday = LocalDate.of(2026, 12, 31)
        assertTrue(Range.WEEK.isSame(thursday, LocalDate.of(2027, 1, 3)))
        assertFalse(Range.WEEK.isSame(thursday, LocalDate.of(2027, 1, 4)))
        assertFalse(Range.MONTH.isSame(thursday, LocalDate.of(2027, 1, 3)))
    }

    @Test
    fun `January of another year is another month`() =
        assertFalse(Range.MONTH.isSame(today, today.plusYears(1)))
}
