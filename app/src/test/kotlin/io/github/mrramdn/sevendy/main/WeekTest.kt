package io.github.mrramdn.sevendy.main

import io.github.mrramdn.sevendy.core.Agenda
import io.github.mrramdn.sevendy.core.Event
import io.github.mrramdn.sevendy.core.Kind
import io.github.mrramdn.sevendy.core.Look
import io.github.mrramdn.sevendy.core.State
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WeekTest {

    private val monday = LocalDate.of(2027, 1, 4)
    private val now = monday.atTime(10, 32)

    private fun event(title: String, day: Long, start: String?, end: String? = null, kind: Kind = Kind.OTHER) = Event(
        id = title.hashCode().toLong().and(0xFFFF), title = title, kind = kind, date = monday.plusDays(day),
        start = start?.let { LocalTime.parse(it) }, end = end?.let { LocalTime.parse(it) },
    )

    private fun week(vararg events: Event) = Agenda(events.toList()).weekOf(monday, now)

    @Test
    fun `every day of a week has the same page, and the page gives its Monday`() {
        for (days in 0L..6L) {
            assertEquals(monday, mondayOf(weekPageOf(monday.plusDays(days))))
        }
        assertEquals(weekPageOf(monday) + 1, weekPageOf(monday.plusDays(7)))
        assertEquals(weekPageOf(monday) - 1, weekPageOf(monday.minusDays(1)))
        for (page in listOf(0, 1, 2_974, WEEK_PAGES - 1)) {
            assertEquals(page, weekPageOf(mondayOf(page)))
        }
    }

    @Test
    fun `an empty week goes from seven to five`() {
        val week = week()

        assertEquals(5, week.days.size)
        assertEquals(7 to 17, week.firstHour to week.lastHour)
        assertFalse(week.hasAbove)
        assertTrue(week.isThisWeek)
    }

    @Test
    fun `a free weekend begins with the coming week, and a day with something in it does not`() {
        val (saturday, sunday) = monday.plusDays(5) to monday.plusDays(6)
        fun first(day: LocalDate, vararg events: Event) = Agenda(events.toList()).firstWeek(day)

        assertEquals(monday, first(monday.plusDays(4)))
        assertEquals(monday.plusWeeks(1), first(saturday))
        assertEquals(monday.plusWeeks(1), first(sunday, event("Futsal", 5, "16:00")))
        assertEquals(monday, first(saturday, event("Esai", 6, "20:00")))
        assertTrue(Agenda().weekOf(monday.plusWeeks(1), saturday.atTime(9, 0)).isFirst)
        assertFalse(Agenda().weekOf(monday, saturday.atTime(9, 0)).isFirst)
    }

    @Test
    fun `early and late entries make the week longer, in whole hours`() {
        val week = week(event("Lari pagi", 1, "05:30", "06:30"), event("Rapat", 2, "17:20", "19:00"))

        assertEquals(5 to 19, week.firstHour to week.lastHour)
        assertEquals(24, week(event("Nonton", 5, "23:00", "01:00")).lastHour)
    }

    @Test
    fun `the row above the hours is called after the deadlines only when there is nothing else`() {
        val deadline = event("Laporan", 2, "23:59", kind = Kind.DEADLINE)

        assertTrue(week(deadline).hasOnlyDeadlinesAbove)
        assertFalse(week(deadline, event("Kumpul", 3, null)).hasOnlyDeadlinesAbove)
        assertTrue(week(event("Kumpul", 3, null)).hasAbove)
    }

    @Test
    fun `an entry that moved stands on both days, and is off on the old one`() {
        val moved = event("Kuis", 4, "10:00", kind = Kind.EXAM).copy(movedFrom = monday.plusDays(1), place = "Lab 3B")
        val week = week(moved)

        val old = week.days[1].above.single()
        assertEquals(Look.OFF, old.look)
        assertEquals("", old.place)
        assertEquals("Selasa, Kuis, Pindah ke Jumat 8, 10.00", old.spoken)
        assertEquals(Look.STRONG, week.days[4].between.single().second.look)
    }

    @Test
    fun `a deadline that nobody ticked off does not look handed in`() {
        val open = event("Laporan", 1, "23:59", kind = Kind.DEADLINE)
        val done = event("Makalah", 1, "23:59", kind = Kind.DEADLINE).copy(state = State.DONE)
        val tuesday = Agenda(listOf(open, done)).weekOf(monday, now.plusDays(3)).days[1].above.associateBy { it.title }

        assertEquals(Look.PAST, tuesday.getValue("Makalah").look)
        assertEquals(Look.STRONG, tuesday.getValue("Laporan").look)
        assertEquals("Selasa, Laporan, paling telat 23.59, Sudah lewat batas", tuesday.getValue("Laporan").spoken)
    }

    @Test
    fun `a screen reader hears the day first`() {
        val entry = week(event("Statistika", 0, "09:20", "11:00").copy(place = "Ruang 305")).days[0].between[0].second

        assertEquals("Senin, Statistika, 09.20 sampai 11.00, Ruang 305", entry.spoken)
    }
}
