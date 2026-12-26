package io.github.mrramdn.sevendy.core

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EventTest {

    private val friday = LocalDate.of(2027, 1, 8)

    private fun event(start: LocalTime?, end: LocalTime? = null, kind: Kind = Kind.CLASS) =
        Event(title = "Kelas Jarkom", kind = kind, date = friday, start = start, end = end)

    @Test
    fun `an event ends at its end time`() {
        val event = event(LocalTime.of(13, 0), LocalTime.of(14, 40))
        assertEquals(LocalDateTime.of(2027, 1, 8, 14, 40), event.endsAt())
    }

    @Test
    fun `without an end time it stays for two hours`() {
        assertEquals(LocalDateTime.of(2027, 1, 8, 15, 0), event(LocalTime.of(13, 0)).endsAt())
        assertEquals(LocalDateTime.of(2027, 1, 9, 1, 0), event(LocalTime.of(23, 0)).endsAt())
    }

    @Test
    fun `an end time equal to the start counts as no end time`() {
        val event = event(LocalTime.of(13, 0), LocalTime.of(13, 0))
        assertEquals(LocalDateTime.of(2027, 1, 8, 15, 0), event.endsAt())
    }

    @Test
    fun `an end time before the start is on the next day`() {
        val event = event(LocalTime.of(22, 0), LocalTime.of(1, 0))
        assertEquals(LocalDateTime.of(2027, 1, 9, 1, 0), event.endsAt())
    }

    @Test
    fun `a deadline is over at its hour`() {
        val event = event(LocalTime.of(23, 59), kind = Kind.DEADLINE)
        assertEquals(LocalDateTime.of(2027, 1, 8, 23, 59), event.endsAt())
    }

    @Test
    fun `without an hour it ends at midnight`() {
        assertEquals(LocalDateTime.of(2027, 1, 9, 0, 0), event(null).endsAt())
        assertEquals(LocalDateTime.of(2027, 1, 9, 0, 0), event(null, kind = Kind.DEADLINE).endsAt())
    }

    @Test
    fun `it is over from the moment it ends`() {
        val event = event(LocalTime.of(13, 0), LocalTime.of(14, 40))
        assertFalse(event.isOver(LocalDateTime.of(2027, 1, 8, 14, 39)))
        assertTrue(event.isOver(LocalDateTime.of(2027, 1, 8, 14, 40)))
    }

    @Test
    fun `a cancelled entry stays until midnight`() {
        val event = event(LocalTime.of(8, 0), LocalTime.of(9, 40)).copy(state = State.CANCELLED)
        assertEquals(LocalDateTime.of(2027, 1, 9, 0, 0), event.endsAt())
        val deadline = event(LocalTime.of(8, 0), kind = Kind.DEADLINE).copy(state = State.CANCELLED)
        assertEquals(LocalDateTime.of(2027, 1, 9, 0, 0), deadline.endsAt())
    }

    @Test
    fun `changes are empty until something is in them`() {
        val event = event(null)
        assertTrue(Changes().isEmpty)
        assertFalse(Changes(added = listOf(event)).isEmpty)
        assertFalse(Changes(changed = listOf(Changed(event, event))).isEmpty)
        assertFalse(Changes(removed = listOf(event)).isEmpty)
    }

    @Test
    fun `two entries clash when their hours overlap`() {
        val morning = event(LocalTime.of(8, 0), LocalTime.of(9, 40))
        val next = event(LocalTime.of(9, 0), LocalTime.of(10, 0))
        assertEquals(Clash(next, true), morning.clashIn(listOf(next)))
        assertEquals(Clash(morning, true), next.clashIn(listOf(morning)))
        // One begins when the other ends, and the other one is a day later.
        assertNull(morning.clashIn(listOf(event(LocalTime.of(9, 40)), next.copy(date = friday.plusDays(1)))))
        assertNull(morning.clashIn(emptyList()))
    }

    @Test
    fun `a clash with an assumed end is not sure`() {
        val withoutEnd = event(LocalTime.of(8, 0))
        val next = event(LocalTime.of(9, 0), LocalTime.of(10, 0))
        assertEquals(Clash(next, false), withoutEnd.clashIn(listOf(next)))
        assertEquals(Clash(withoutEnd, false), next.clashIn(listOf(withoutEnd)))
        val endIsStart = withoutEnd.copy(end = withoutEnd.start)
        assertEquals(Clash(endIsStart, false), next.clashIn(listOf(endIsStart)))
        // Only the end of the earlier one matters.
        val open = next.copy(end = null)
        assertEquals(Clash(open, true), event(LocalTime.of(8, 0), LocalTime.of(9, 40)).clashIn(listOf(open)))
    }

    @Test
    fun `two entries with the same start always clash`() {
        val one = event(LocalTime.of(8, 0))
        val other = one.copy(title = "Kelas Basdat")
        assertEquals(Clash(other, true), one.clashIn(listOf(other)))
    }

    @Test
    fun `a clash can lie after midnight`() {
        val late = event(LocalTime.of(22, 0), LocalTime.of(1, 0))
        val night = event(LocalTime.of(0, 30)).copy(date = friday.plusDays(1))
        assertEquals(Clash(night, true), late.clashIn(listOf(night)))
        assertEquals(Clash(late, true), night.clashIn(listOf(late)))
    }

    @Test
    fun `what takes no time does not clash`() {
        val event = event(LocalTime.of(8, 0), LocalTime.of(9, 40))
        val others = listOf(
            event.copy(kind = Kind.DEADLINE),
            event.copy(state = State.CANCELLED),
            event.copy(state = State.DONE),
            event(null),
        )
        assertNull(event.clashIn(others))
        for (other in others) assertNull(other.clashIn(listOf(event)))
    }

    @Test
    fun `a sure clash goes before one that is not`() {
        val quiz = event(LocalTime.of(10, 0), LocalTime.of(12, 0))
        val open = event(LocalTime.of(8, 30))
        val sure = event(LocalTime.of(10, 0), LocalTime.of(11, 40))
        assertEquals(Clash(sure, true), quiz.clashIn(listOf(open, sure)))
    }

    @Test
    fun `the first clash of the day is given`() {
        val whole = event(LocalTime.of(8, 0), LocalTime.of(16, 0))
        val noon = event(LocalTime.of(12, 0))
        val morning = event(LocalTime.of(9, 0))
        assertEquals(Clash(morning, true), whole.clashIn(listOf(noon, morning)))
    }
}
