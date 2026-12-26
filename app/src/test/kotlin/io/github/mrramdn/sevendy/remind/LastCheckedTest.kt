package io.github.mrramdn.sevendy.remind

import io.github.mrramdn.sevendy.core.DueReminder
import io.github.mrramdn.sevendy.core.Event
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Test

class LastCheckedTest {

    private val monday = LocalDate.of(2027, 1, 4)
    private val tuesday = monday.plusDays(1)

    /** Reminders on Monday at 19.00 and on Tuesday at 12.00. */
    private val lecture = Event(id = 1, title = "Kelas Basis Data", date = tuesday, start = LocalTime.of(13, 0))
    private val inTheEvening = DueReminder(lecture, monday.atTime(19, 0), eveningBefore = true)
    private val onTheDay = DueReminder(lecture, tuesday.atTime(12, 0), eveningBefore = false)

    private fun checkedAt(moment: LocalDateTime) = LastChecked(moment, moment)

    @Test
    fun `a reminder comes once`() {
        val before = checkedAt(monday.atTime(18, 0))
        val now = monday.atTime(19, 0)
        assertEquals(listOf(inTheEvening), before.due(listOf(lecture), now))

        val after = before.movedTo(now, eveningIsOn = true, sameDayIsOn = true)
        assertEquals(checkedAt(now), after)
        assertEquals(emptyList<DueReminder>(), after.due(listOf(lecture), monday.atTime(19, 5)))
    }

    @Test
    fun `what came due while notifications were off comes when they are on`() {
        val off = checkedAt(monday.atTime(18, 0))
            .movedTo(monday.atTime(20, 0), eveningIsOn = false, sameDayIsOn = false)

        assertEquals(listOf(inTheEvening), off.due(listOf(lecture), monday.atTime(21, 0)))
        assertEquals(emptyList<DueReminder>(), off.due(listOf(lecture), tuesday.atTime(15, 0)))
    }

    @Test
    fun `a channel that is off does not make the other one repeat itself`() {
        val exam = Event(id = 2, title = "Ujian", date = tuesday.plusDays(1), start = LocalTime.of(8, 0))
        val meeting = Event(id = 3, title = "Rapat", date = tuesday, start = LocalTime.of(20, 0))
        val events = listOf(meeting, exam)
        // Both have a reminder at 19.00 on Tuesday: the meeting an hour before it, the exam on the evening before.
        val before = checkedAt(tuesday.atTime(18, 0))
        val now = tuesday.atTime(19, 0)
        assertEquals(setOf(meeting, exam), before.due(events, now).map { it.event }.toSet())

        val after = before.movedTo(now, eveningIsOn = true, sameDayIsOn = false)
        assertEquals(listOf(meeting), after.due(events, tuesday.atTime(19, 10)).map { it.event })
    }

    @Test
    fun `an evening reminder that waited gives way to the one on the day`() {
        val now = tuesday.atTime(12, 0)
        val waiting = LastChecked(evening = monday.atTime(18, 0), sameDay = tuesday.atTime(11, 0))
        assertEquals(listOf(onTheDay), waiting.due(listOf(lecture), now))

        val after = waiting.movedTo(now, eveningIsOn = false, sameDayIsOn = true)
        assertEquals(emptyList<DueReminder>(), after.due(listOf(lecture), tuesday.atTime(12, 5)))
    }
}
