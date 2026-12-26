package io.github.mrramdn.sevendy.core

import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Test

class WordingTest {

    private val today = LocalDate.of(2027, 1, 7)
    private val tomorrow = LocalDate.of(2027, 1, 8)

    private fun text(event: Event): String {
        val reminder = DueReminder(event, today.atTime(19, 0), eveningBefore = true)
        return Wording.notificationText(reminder, today)
    }

    @Test
    fun `day names`() {
        val monday = LocalDate.of(2027, 1, 4)
        val week = (0L..6L).map { monday.plusDays(it) }
        assertEquals(
            listOf("Senin", "Selasa", "Rabu", "Kamis", "Jumat", "Sabtu", "Minggu"),
            week.map { Wording.day(it) },
        )
        assertEquals(listOf("Sen", "Sel", "Rab", "Kam", "Jum", "Sab", "Min"), week.map { Wording.shortDay(it) })
    }

    @Test
    fun `month names`() {
        val firstDays = (1..12).map { LocalDate.of(2027, it, 1) }
        assertEquals(
            "Januari Februari Maret April Mei Juni Juli Agustus September Oktober November Desember",
            firstDays.joinToString(" ") { Wording.month(it) },
        )
        assertEquals(
            "Jan Feb Mar Apr Mei Jun Jul Agu Sep Okt Nov Des",
            firstDays.joinToString(" ") { Wording.shortDate(it, today).substringAfterLast(' ') },
        )
    }

    @Test
    fun `the year is written only when it is another one`() {
        assertEquals("Senin 11 Januari", Wording.date(LocalDate.of(2027, 1, 11), today))
        assertEquals("Senin 10 Januari 2028", Wording.date(LocalDate.of(2028, 1, 10), today))
        assertEquals("Sen 11 Jan", Wording.shortDate(LocalDate.of(2027, 1, 11), today))
        assertEquals("Sen 10 Jan 2028", Wording.shortDate(LocalDate.of(2028, 1, 10), today))
        assertEquals("Sel 17 Agu", Wording.shortDate(LocalDate.of(2027, 8, 17), today))
    }

    @Test
    fun `how far away a day is`() {
        assertEquals("Hari ini", Wording.away(today, today))
        assertEquals("Besok", Wording.away(tomorrow, today))
        assertEquals("Lusa", Wording.away(LocalDate.of(2027, 1, 9), today))
        assertEquals("3 hari lagi", Wording.away(LocalDate.of(2027, 1, 10), today))
        assertEquals("Kemarin", Wording.away(LocalDate.of(2027, 1, 6), today))
        assertEquals("3 hari lalu", Wording.away(LocalDate.of(2027, 1, 4), today))
    }

    @Test
    fun `hours have two digits and a full stop`() {
        assertEquals("17.20", Wording.time(LocalTime.of(17, 20)))
        assertEquals("07.05", Wording.time(LocalTime.of(7, 5)))
    }

    @Test
    fun `the hours of an event`() {
        val event = Event(title = "Kelas Jarkom", kind = Kind.CLASS, date = tomorrow)
        val one = LocalTime.of(13, 0)
        assertEquals("13.00–14.40", Wording.hours(event.copy(start = one, end = LocalTime.of(14, 40))))
        assertEquals("13.00", Wording.hours(event.copy(start = one)))
        assertEquals("13.00", Wording.hours(event.copy(start = one, end = one)))
        assertEquals("ba'da Isya", Wording.hours(event.copy(timeWords = "ba'da Isya")))
        val withEnd = event.copy(timeWords = "ba'da Isya", end = LocalTime.of(21, 0))
        assertEquals("ba'da Isya sampai 21.00", Wording.hours(withEnd))
        assertEquals("", Wording.hours(event))
        assertEquals("sampai 17.00", Wording.hours(event.copy(end = LocalTime.of(17, 0))))
        assertEquals(
            "paling telat 23.59",
            Wording.hours(event.copy(kind = Kind.DEADLINE, start = LocalTime.of(23, 59))),
        )
    }

    @Test
    fun `lists read like a sentence`() {
        assertEquals("", Wording.list(emptyList()))
        assertEquals("laptop", Wording.list(listOf("laptop")))
        assertEquals("laptop dan KTM", Wording.list(listOf("laptop", "KTM")))
        assertEquals("a, b, dan c", Wording.list(listOf("a", "b", "c")))
    }

    @Test
    fun `notification for a class`() {
        val event = Event(
            title = "Kelas Jarkom",
            kind = Kind.CLASS,
            date = tomorrow,
            start = LocalTime.of(13, 0),
            place = "Ruang 401",
            bring = listOf("laptop"),
        )
        assertEquals("Besok (Jumat) 13.00, Ruang 401. Bawa laptop.", text(event))
        assertEquals("Hari ini 13.00, Ruang 401. Bawa laptop.", text(event.copy(date = today)))
        assertEquals("Besok (Jumat) 13.00.", text(event.copy(place = "", bring = emptyList())))
        assertEquals("Kelas Jarkom", Wording.notificationTitle(DueReminder(event, today.atTime(19, 0), true)))
    }

    @Test
    fun `notification without an hour`() {
        val event = Event(title = "Praktikum Jarkom", kind = Kind.CLASS, date = tomorrow, place = "Lab 3B")
        assertEquals("Besok (Jumat), Lab 3B.", text(event))
        assertEquals("Besok (Jumat) sampai 17.00, Lab 3B.", text(event.copy(end = LocalTime.of(17, 0))))
        assertEquals("Besok (Jumat) ba'da Isya, Lab 3B.", text(event.copy(timeWords = "ba'da Isya")))
    }

    @Test
    fun `notification for a deadline`() {
        val event = Event(
            title = "Laporan Jarkom",
            kind = Kind.DEADLINE,
            date = tomorrow,
            start = LocalTime.of(23, 59),
        )
        assertEquals("Paling telat besok (Jumat) 23.59.", text(event))
        assertEquals("Paling telat hari ini 23.59.", text(event.copy(date = today)))
        assertEquals("Paling telat besok (Jumat).", text(event.copy(start = null)))
    }

    @Test
    fun `an evening reminder that arrives the next morning says today`() {
        val event = Event(title = "Kelas Jarkom", kind = Kind.CLASS, date = tomorrow, start = LocalTime.of(17, 20))
        val reminder = DueReminder(event, today.atTime(19, 0), eveningBefore = true)
        assertEquals("Hari ini 17.20.", Wording.notificationText(reminder, tomorrow))
    }

    @Test
    fun `hours for a screen reader`() {
        val event = Event(title = "Kelas Jarkom", kind = Kind.CLASS, date = tomorrow, start = LocalTime.of(13, 0))
        assertEquals("13.00 sampai 14.40", Wording.spokenHours(event.copy(end = LocalTime.of(14, 40))))
        assertEquals("13.00", Wording.spokenHours(event))
        assertEquals("paling telat 13.00", Wording.spokenHours(event.copy(kind = Kind.DEADLINE)))
        assertEquals("ba'da Isya", Wording.spokenHours(event.copy(start = null, timeWords = "ba'da Isya")))
    }

    @Test
    fun `a date without its weekday`() {
        assertEquals("8 Januari", Wording.dayAndMonth(tomorrow, today))
        assertEquals("31 Desember 2026", Wording.dayAndMonth(LocalDate.of(2026, 12, 31), today))
        assertEquals("8 Januari 2027", Wording.fullDate(tomorrow))
    }

    @Test
    fun `one notification for the evening before`() {
        assertEquals("Besok (Jumat)", Wording.eveningTitle(tomorrow, today))
        assertEquals("Hari ini (Jumat)", Wording.eveningTitle(tomorrow, tomorrow))

        val quiz = Event(title = "Kuis Jarkom", date = tomorrow, start = LocalTime.of(8, 0), place = "Lab 3B")
        val task = Event(
            title = "Tugas 3 Statistika", kind = Kind.DEADLINE, date = tomorrow, start = LocalTime.of(7, 0),
        )
        val meeting = Event(title = "Rapat himpunan", date = tomorrow, timeWords = "ba'da Isya", place = "Gazebo")
        val events = listOf(task, quiz, meeting)
        assertEquals("07.00 Tugas 3 Statistika, 08.00 Kuis Jarkom, Rapat himpunan", Wording.eveningText(events))

        assertEquals("08.00 Kuis Jarkom, Lab 3B", Wording.eveningLine(quiz))
        assertEquals("07.00 Tugas 3 Statistika", Wording.eveningLine(task))
        assertEquals("Rapat himpunan, Gazebo", Wording.eveningLine(meeting))
    }

    @Test
    fun `an opened evening ends with everything to bring, each thing once`() {
        val quiz = Event(title = "Kuis Jarkom", date = tomorrow, start = LocalTime.of(8, 0))
        fun lines(vararg bring: List<String>, most: Int = 5) =
            Wording.eveningLines(bring.map { quiz.copy(bring = it) }, most).lines()

        assertEquals(List(2) { "08.00 Kuis Jarkom" }, lines(emptyList(), emptyList()))
        assertEquals(
            List(2) { "08.00 Kuis Jarkom" } + "Bawa laptop, KTM, dan kalkulator.",
            lines(listOf("laptop", "KTM"), listOf("Laptop", "kalkulator")),
        )
        assertEquals(
            listOf("08.00 Kuis Jarkom", "dan 2 jadwal lagi", "Bawa laptop dan KTM."),
            lines(emptyList(), listOf("laptop"), listOf("KTM"), most = 1),
        )
    }

    @Test
    fun `how far away the phone still was`() {
        val event = Event(title = "Basis Data", date = today, start = LocalTime.of(13, 20), place = "Ruang 401")
        val reminder = DueReminder(event, today.atTime(12, 20), eveningBefore = false, kilometres = 12)
        val text = Wording.notificationText(reminder, today)
        assertEquals("Hari ini 13.20, Ruang 401. Kamu masih sekitar 12 km dari kampus.", text)
    }

    @Test
    fun `how long something takes`() {
        assertEquals("28 menit", Wording.duration(Duration.ofMinutes(28)))
        assertEquals("28 menit", Wording.duration(Duration.ofSeconds(27 * 60 + 1)))
        assertEquals("satu menit", Wording.duration(Duration.ofSeconds(20)))
        assertEquals("satu jam", Wording.duration(Duration.ofMinutes(60)))
        assertEquals("satu jam 5 menit", Wording.duration(Duration.ofMinutes(65)))
        assertEquals("2 jam 5 menit", Wording.duration(Duration.ofMinutes(125)))
    }

    @Test
    fun `the days of a week`() {
        val january = Wording.week(LocalDate.of(2027, 1, 4), LocalDate.of(2027, 1, 8))
        assertEquals("4–8 Jan", january)
        assertEquals("4 sampai 8 Jan", Wording.spoken(january))
        assertEquals("28 Des–1 Jan", Wording.week(LocalDate.of(2026, 12, 28), LocalDate.of(2027, 1, 1)))
    }

    @Test
    fun `a period says every month and year once`() {
        fun period(from: String, to: String) = Wording.period(LocalDate.parse(from), LocalDate.parse(to))
        assertEquals("1 sampai 13 Maret 2027", period("2027-03-01", "2027-03-13"))
        assertEquals("4 Januari sampai 25 April 2027", period("2027-01-04", "2027-04-25"))
        assertEquals("7 September 2026 sampai 8 Januari 2027", period("2026-09-07", "2027-01-08"))
    }
}
