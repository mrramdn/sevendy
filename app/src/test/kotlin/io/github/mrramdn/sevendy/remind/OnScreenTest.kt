package io.github.mrramdn.sevendy.remind

import io.github.mrramdn.sevendy.core.DueReminder
import io.github.mrramdn.sevendy.core.Event
import io.github.mrramdn.sevendy.core.Notice
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OnScreenTest {

    private val monday = LocalDate.of(2027, 1, 4)
    private val tuesday = monday.plusDays(1)
    private val saved = monday.atTime(10, 0)

    private val lecture = Event(1, "Kelas Basis Data", date = tuesday, start = LocalTime.of(13, 0), savedAt = saved)
    private val quiz = Event(2, "Kuis Jarkom", date = tuesday, start = LocalTime.of(8, 0), savedAt = saved)
    private val meeting = Event(3, "Rapat himpunan", date = tuesday, savedAt = saved)
    private val stamps = listOf(lecture, quiz, meeting).map { it.stamp() }

    @Test
    fun `an evening stays while nothing happened to its entries`() {
        val other = Event(4, "Tugas 3", date = tuesday, savedAt = saved)
        assertEquals(listOf(quiz, lecture, meeting), stillTrue(stamps, listOf(quiz, lecture, meeting, other)))
    }

    @Test
    fun `an entry that was written again or is gone does not count`() {
        val moved = lecture.copy(start = LocalTime.of(15, 0), savedAt = monday.atTime(19, 30))
        assertEquals(listOf(quiz), stillTrue(stamps, listOf(quiz, moved)))
    }

    @Test
    fun `an evening is shown again with what is left`() {
        assertEquals(Notice.Evening(tuesday, listOf(quiz, meeting)), eveningWith(listOf(meeting, quiz)))
    }

    @Test
    fun `with one entry left it is an ordinary reminder`() {
        val reminder = DueReminder(quiz, monday.atTime(19, 0), eveningBefore = true)
        assertEquals(Notice.One(reminder), eveningWith(listOf(quiz)))
    }

    @Test
    fun `with nothing left there is nothing to show`() {
        assertNull(eveningWith(emptyList()))
    }
}
