package io.github.mrramdn.sevendy.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Test

class BlockTextTest {

    private val tuesday = LocalDate.of(2027, 1, 5)
    private val lecture = Event(
        title = "Kelas pengganti Basis Data", kind = Kind.CLASS, course = "basdat", date = tuesday,
        start = LocalTime.of(13, 0), end = LocalTime.of(14, 40), place = "Ruang 401", bring = listOf("laptop"),
    )

    @Test
    fun `hours on the left, the name and the place next to them`() {
        val text = lecture.line().text()
        assertEquals("13.00", text.hour)
        assertEquals("14.40", text.end)
        assertEquals("Kelas pengganti Basis Data", text.title)
        // The title names the course already.
        assertEquals("Ruang 401, bawa laptop", text.details)
        assertEquals("", text.extra)
        val spoken = "Kelas pengganti Basis Data, 13.00 sampai 14.40, Ruang 401, bawa laptop, Selesai 28 menit lagi"
        assertEquals(spoken, lecture.line().text(left = "Selesai 28 menit lagi").spoken)
    }

    @Test
    fun `a deadline says batas, and its course when the title does not`() {
        val report = Event(
            title = "Laporan praktikum", kind = Kind.DEADLINE, course = "Jaringan Komputer", date = tuesday,
            start = LocalTime.of(23, 59),
        )
        val text = report.line().text()
        assertEquals("batas", text.end)
        assertEquals("Jaringan Komputer", text.details)
        assertEquals("Laporan praktikum, paling telat 23.59, Jaringan Komputer", text.spoken)
        assertEquals("", report.copy(title = "Tugas 3 Jarkom").line().text().details)
        val done = report.copy(state = State.DONE).line().text().spoken
        assertEquals("Laporan praktikum, paling telat 23.59, Jaringan Komputer, sudah selesai", done)
    }

    @Test
    fun `a time in words stands with the place`() {
        val meeting = Event(title = "Rapat himpunan", date = tuesday, timeWords = "ba'da Isya", place = "Gazebo")
        val text = meeting.line().text()
        assertEquals("", text.hour)
        assertEquals("Ba'da Isya, Gazebo", text.details)
        assertEquals("Rapat himpunan, Ba'da Isya, Gazebo", text.spoken)
        assertEquals("Online", meeting.copy(timeWords = "", place = "", link = "https://s.id/a").line().text().details)
    }

    @Test
    fun `where a class went stands on the day it left`() {
        val moved = lecture.copy(id = sessionId(1, tuesday), date = tuesday.plusDays(3), start = LocalTime.of(10, 0))
        val text = DayLine(moved, LocalTime.of(13, 20), isGone = true).text()
        assertEquals("13.20", text.hour)
        assertEquals("", text.end)
        assertEquals("", text.details)
        assertEquals("Pindah ke Jumat 8, 10.00", text.extra)
        assertEquals("Kelas pengganti Basis Data, 13.20, Pindah ke Jumat 8, 10.00", text.spoken)
    }

    @Test
    fun `how long it still takes hides nothing of what happened`() {
        val moved = lecture.copy(movedFrom = tuesday.minusDays(1))
        val text = moved.line().text(left = "Mulai 48 menit lagi")
        assertEquals("Mulai 48 menit lagi\nTadinya Senin 4", text.extra)
        val spoken = "Kelas pengganti Basis Data, 13.00 sampai 14.40, Ruang 401, bawa laptop, Mulai 48 menit lagi, " +
            "Tadinya Senin 4"
        assertEquals(spoken, text.spoken)
    }

    @Test
    fun `a weekly class`() {
        val weekly = WeeklyClass(
            name = "PBO", weekday = DayOfWeek.WEDNESDAY, start = LocalTime.of(13, 20), place = "420",
            firstDay = tuesday, lastDay = tuesday.plusWeeks(16),
        )
        assertEquals("PBO, 13.20, 420", weekly.line().text().spoken)
    }
}
