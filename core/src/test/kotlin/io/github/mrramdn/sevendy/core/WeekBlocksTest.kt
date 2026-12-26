package io.github.mrramdn.sevendy.core

import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Test

class WeekBlocksTest {

    private val day = LocalDate.of(2027, 1, 4)

    @Test
    fun `a block runs from its first minute to its last`() {
        val block = blocks(event("A", "09:20", "11:00")).single()

        assertEquals(560, block.from)
        assertEquals(660, block.to)
        assertEquals(1, block.lanes)
    }

    @Test
    fun `the weekend has a column only when there is something in it`() {
        val line = listOf(DayLine(event("A", "08:00"), LocalTime.of(8, 0)))
        fun last(vararg days: Long) = weekDays(day.plusDays(2), days.associate { day.plusDays(it) to line }).last()

        assertEquals(day, weekDays(day.plusDays(2), emptyMap()).first())
        assertEquals(day.plusDays(4), last(1))
        assertEquals(day.plusDays(5), last(5))
        assertEquals(day.plusDays(6), last(6))
    }

    @Test
    fun `entries at the same time share the width`() {
        assertEquals(
            listOf("A 0/2", "B 1/2", "C 0/1"),
            lanes(event("A", "08:00", "09:40"), event("B", "09:00", "10:00"), event("C", "10:00", "11:00")),
        )
    }

    @Test
    fun `a lane is used again as soon as it is free`() {
        assertEquals(
            listOf("A 0/2", "B 1/2", "C 1/2"),
            lanes(event("A", "08:00", "12:00"), event("B", "08:30", "09:30"), event("C", "10:00", "11:00")),
        )
    }

    @Test
    fun `without an end it takes two hours, and a short one is still readable`() {
        assertEquals(listOf(120, 45), blocks(event("A", "08:00"), event("B", "13:00", "13:10")).map { it.to - it.from })
    }

    @Test
    fun `it ends at midnight at the latest`() {
        assertEquals(24 * 60, blocks(event("A", "23:00", "01:00")).single().to)
    }

    @Test
    fun `what begins just before midnight is drawn a little earlier, so that it can be read`() {
        val blocks = listOf("23:15", "23:50", "23:59").map { blocks(event("A", it)).single() }

        assertEquals(List(3) { 1395 to 1440 }, blocks.map { it.from to it.to })
    }

    @Test
    fun `deadlines and entries without an hour are not between the hours`() {
        val deadline = event("Tugas", "23:59").copy(kind = Kind.DEADLINE)

        assertEquals(emptyList<WeekBlock>(), blocks(deadline, Event(title = "Rapat", date = day)))
    }

    @Test
    fun `a class that is gone keeps its old hour and its length`() {
        val moved = event("A", "13:00", "14:40").copy(date = day.plusDays(3))
        val block = blocksOf(day, listOf(DayLine(moved, LocalTime.of(8, 0), isGone = true))).single()

        assertEquals(listOf(480, 580), listOf(block.from, block.to))
    }

    @Test
    fun `a class that moved to an hour in words takes two hours on its old day`() {
        val moved = Event(title = "A", date = day.plusDays(2), end = LocalTime.of(21, 0), timeWords = "ba'da Isya")
        val block = blocksOf(day, listOf(DayLine(moved, LocalTime.of(8, 0), isGone = true))).single()

        assertEquals(listOf(480, 600), listOf(block.from, block.to))
    }

    @Test
    fun `a cancelled class is as long as it would have been`() {
        val block = blocks(event("A", "13:00", "14:40").copy(state = State.CANCELLED)).single()

        assertEquals(100, block.to - block.from)
    }

    private fun event(title: String, start: String, end: String? = null) =
        Event(title = title, date = day, start = LocalTime.parse(start), end = end?.let { LocalTime.parse(it) })

    private fun blocks(vararg events: Event): List<WeekBlock> = blocksOf(day, events.map { DayLine(it, it.start) })

    private fun lanes(vararg events: Event): List<String> =
        blocks(*events).map { "${it.line.event.title} ${it.lane}/${it.lanes}" }
}
