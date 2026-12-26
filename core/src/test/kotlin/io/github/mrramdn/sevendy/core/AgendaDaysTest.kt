package io.github.mrramdn.sevendy.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The 4th of January 2027 is a Monday. */
class AgendaDaysTest {

    private val basdat = WeeklyClass(
        id = 1, name = "Basis Data", weekday = DayOfWeek.TUESDAY, start = LocalTime.of(8, 0),
        end = LocalTime.of(9, 40), firstDay = jan(4), lastDay = jan(31),
    )
    private val table = Timetable(listOf(basdat))
    private val report = Event(
        id = 1, title = "Laporan", kind = Kind.DEADLINE, date = jan(5), start = LocalTime.of(23, 59),
    )

    @Test
    fun `days without anything are left out, and the hours are in order`() {
        val meeting = Event(id = 2, title = "Rapat", date = jan(5))
        val days = table.agenda(listOf(meeting, report)).byDay(jan(4), jan(12), table)

        assertEquals(listOf(jan(5), jan(12)), days.keys.toList())
        assertEquals(listOf("Basis Data", "Laporan", "Rapat"), days.getValue(jan(5)).map { it.event.title })
    }

    @Test
    fun `a class that moved stands on both days, on the old one with its old hour`() {
        val moved = basdat.sessionOn(jan(5))
            .copy(date = jan(8), start = LocalTime.of(13, 0), end = LocalTime.of(14, 40))
        val days = table.agenda(listOf(moved)).byDay(jan(4), jan(10), table)

        assertEquals(DayLine(moved, LocalTime.of(8, 0), isGone = true), days.getValue(jan(5)).single())
        val here = DayLine(moved, LocalTime.of(13, 0), regular = basdat.sessionOn(jan(5)))
        assertEquals(here, days.getValue(jan(8)).single())
    }

    @Test
    fun `a class that moved twice is missed on the day of the timetable`() {
        val moved = basdat.sessionOn(jan(5)).copy(date = jan(9), movedFrom = jan(8))

        assertEquals(jan(5), moved.goneFrom)
    }

    @Test
    fun `an ordinary entry is missed on the day before its last move, and nobody knows the hour`() {
        val quiz = Event(id = 3, title = "Kuis", date = jan(11), start = LocalTime.of(17, 20), movedFrom = jan(8))
        val line = listOf(quiz).byDay(jan(8), jan(8), table).getValue(jan(8)).single()

        assertEquals(DayLine(quiz, start = null, isGone = true), line)
    }

    @Test
    fun `a class at another hour of its own day is not missed anywhere`() {
        assertNull(basdat.sessionOn(jan(5)).copy(start = LocalTime.of(10, 0)).goneFrom)
        assertNull(report.goneFrom)
    }

    @Test
    fun `what is not as every week stands out`() {
        val session = basdat.sessionOn(jan(5))
        fun look(event: Event, isGone: Boolean = false, day: Int = 4) =
            table.lookOf(DayLine(event, event.start, isGone), jan(day).atTime(12, 0))

        assertEquals(Look.QUIET, look(session))
        assertEquals(Look.STRONG, look(session.copy(place = "Lab 2")))
        assertEquals(Look.OFF, look(session.copy(state = State.CANCELLED)))
        assertEquals(Look.OFF, look(session.copy(date = jan(8)), isGone = true))
        assertEquals(Look.PAST, look(session, day = 6))
        assertEquals(Look.STRONG, look(report))
        assertEquals(Look.PAST, look(report.copy(state = State.DONE)))
        assertEquals(Look.STRONG, look(Event(id = 4, title = "Kelas pengganti", kind = Kind.CLASS, date = jan(6))))
        assertEquals(Look.QUIET, look(Event(id = 5, title = "Rapat himpunan", kind = Kind.MEETING, date = jan(6))))
    }

    @Test
    fun `a deadline that nobody ticked off does not look like one that was handed in`() {
        val now = jan(20).atTime(12, 0)
        fun day(event: Event) = AgendaDay(event.date, listOf(event.line()))
        assertEquals(Look.STRONG, table.lookOf(report.line(), now))
        assertEquals(mapOf(report.id to "Sudah lewat batas"), timeLeft(day(report), now))

        val done = report.copy(state = State.DONE)
        assertEquals(Look.PAST, table.lookOf(done.line(), now))
        assertEquals(emptyMap<Long, String>(), timeLeft(day(done), now))
        // Before that hour there is nothing to say.
        assertEquals(emptyMap<Long, String>(), timeLeft(day(report), jan(4).atTime(12, 0)))
        // An exam is held without anybody ticking it off.
        assertEquals(Look.PAST, table.lookOf(report.copy(kind = Kind.EXAM).line(), now))
    }

    // The list of what is still to come.

    @Test
    fun `a deadline that got another day is gone from the old one, also when that is still to come`() {
        val moved = report.copy(date = jan(20), movedFrom = jan(9))
        val line = listOf(moved).byDay(jan(4), jan(31), table).getValue(jan(9)).single()

        assertEquals(Look.OFF, table.lookOf(line, jan(8).atTime(10, 0)))
        assertEquals(Look.OFF, table.lookOf(line, jan(10).atTime(10, 0)))
    }

    @Test
    fun `the first week is complete, and after that only what is not as every week`() {
        val quiz = Event(id = 4, title = "Kuis", kind = Kind.EXAM, date = jan(19), start = LocalTime.of(10, 0))
        val moved = basdat.sessionOn(jan(26)).copy(date = jan(28))
        val ahead = table.ahead(table.agenda(listOf(report, quiz, moved)), jan(5).atTime(7, 0))

        assertEquals(listOf(jan(5), jan(6)), ahead.week.map { it.date })
        assertEquals(listOf("Basis Data", "Laporan"), ahead.week[0].lines.map { it.event.title })
        assertEquals(emptyList<DayLine>(), ahead.week[1].lines)
        // The class of the 12th is as every week, and the one of the 26th is only shown where it is held.
        assertEquals(listOf(jan(19), jan(28)), ahead.later.map { it.date })
        assertEquals(listOf(quiz), ahead.later[0].lines.map { it.event })
    }

    @Test
    fun `what is over or done is gone from the list`() {
        val agenda = table.agenda(listOf(report))
        assertEquals(listOf("Laporan"), titlesOf(agenda, jan(5).atTime(9, 40)))
        val done = table.agenda(listOf(report.copy(state = State.DONE)))
        assertEquals(emptyList<String>(), titlesOf(done, jan(5).atTime(9, 40)))
    }

    @Test
    fun `a deadline that was moved and handed in is gone from its old day too`() {
        val moved = report.copy(date = jan(11), movedFrom = jan(7))
        fun days(event: Event) = table.ahead(listOf(event), jan(5).atTime(9, 0)).week.filter { it.lines.isNotEmpty() }
        assertEquals(listOf(jan(7), jan(11)), days(moved).map { it.date })
        assertEquals(emptyList<AgendaDay>(), days(moved.copy(state = State.DONE)))
    }

    @Test
    fun `a class that is not held today stays in sight for the whole day`() {
        val now = jan(5).atTime(20, 0)
        val cancelled = basdat.sessionOn(jan(5)).copy(state = State.CANCELLED)
        assertEquals(listOf("Basis Data"), titlesOf(table.agenda(listOf(cancelled)), now))
        // Moved to a day that has passed already.
        val earlier = basdat.sessionOn(jan(5)).copy(date = jan(4))
        assertEquals(listOf("Basis Data"), titlesOf(table.agenda(listOf(earlier)), now))
    }

    @Test
    fun `yesterday is there as long as something of it is going on`() {
        val poetry = Event(
            id = 5, title = "Malam puisi", date = jan(6), start = LocalTime.of(22, 0), end = LocalTime.of(1, 0),
        )
        val days = table.ahead(listOf(poetry), jan(7).atTime(0, 30)).week.map { it.date }
        assertEquals(listOf(jan(6), jan(7), jan(8)), days)
    }

    @Test
    fun `how long what is going on still takes, and when the next one begins`() {
        val quiz = Event(id = 4, title = "Kuis", kind = Kind.EXAM, date = jan(5), start = LocalTime.of(13, 0))
        val day = table.ahead(table.agenda(listOf(quiz, report)), jan(5).atTime(9, 12)).week.first()

        val left = timeLeft(day, jan(5).atTime(9, 12))
        assertEquals(setOf(basdat.sessionOn(jan(5)).id, 4L), left.keys)
        assertEquals(listOf("Selesai 28 menit lagi", "Mulai 3 jam 48 menit lagi"), left.values.toList())
        // Nobody said when the quiz ends.
        assertEquals("Sedang berlangsung", timeLeft(day, jan(5).atTime(13, 0))[4L])
        // On the day before there is nothing to count.
        assertEquals(emptyMap<Long, String>(), timeLeft(day, jan(4).atTime(9, 0)))
    }

    @Test
    fun `an end equal to the start says nothing about how long it takes`() {
        val meeting = Event(
            id = 4, title = "Rapat", date = jan(4), start = LocalTime.of(13, 0), end = LocalTime.of(13, 0),
        )
        val day = AgendaDay(jan(4), listOf(meeting.line()))
        assertEquals("Sedang berlangsung", timeLeft(day, jan(4).atTime(13, 30))[4L])
    }

    @Test
    fun `what happened to a line`() {
        val moved = basdat.sessionOn(jan(5)).copy(date = jan(8), start = LocalTime.of(13, 0))
        assertEquals("Pindah ke Jumat 8, 13.00", DayLine(moved, LocalTime.of(8, 0), isGone = true).news())
        assertEquals("Tadinya Selasa 5", DayLine(moved, moved.start).news())
        val february = moved.copy(date = LocalDate.of(2027, 2, 5), start = null)
        assertEquals("Pindah ke Jumat 5 Februari", DayLine(february, null, isGone = true).news())
        assertEquals("Batal", DayLine(moved.copy(state = State.CANCELLED), moved.start).news())
        // Nobody should go to the new day either.
        val cancelled = moved.copy(state = State.CANCELLED)
        assertEquals("Batal", DayLine(cancelled, LocalTime.of(8, 0), isGone = true).news())
        assertEquals("", DayLine(report, report.start).news())
    }

    @Test
    fun `a class with another hour or room says what it was`() {
        val weekly = basdat.copy(place = "Ruang 401")
        val withRoom = Timetable(listOf(weekly))
        fun newsOf(change: Event.() -> Event): String {
            val agenda = withRoom.agenda(listOf(weekly.sessionOn(jan(5)).change()))
            return agenda.byDay(jan(5), jan(5), withRoom).getValue(jan(5)).single().news()
        }
        assertEquals("", newsOf { this })
        assertEquals("Tadinya 08.00", newsOf { copy(start = LocalTime.of(9, 0)) })
        assertEquals("Tadinya Ruang 401", newsOf { copy(place = "Ruang 512") })
        assertEquals("Tadinya 08.00, Ruang 401", newsOf { copy(start = LocalTime.of(9, 0), place = "Ruang 512") })
        assertEquals("Tadinya sampai 09.40", newsOf { copy(end = LocalTime.of(10, 30)) })
        assertEquals("Tadinya sampai 09.40", newsOf { copy(end = null) })
        assertEquals("Tadinya sampai 09.40, Ruang 401", newsOf { copy(end = null, place = "Ruang 512") })
        assertEquals("Tadinya 08.00", newsOf { copy(start = LocalTime.of(9, 0), end = LocalTime.of(10, 40)) })
        assertEquals("Batal", newsOf { copy(place = "Ruang 512", state = State.CANCELLED) })
        // What was added can be read in the block itself.
        assertEquals("", newsOf { copy(bring = listOf("laptop")) })
    }

    @Test
    fun `a class that had no room or no end`() {
        val weekly = basdat.copy(place = "", end = null)
        val session = weekly.sessionOn(jan(5))
        fun newsOf(event: Event) = DayLine(event, event.start, regular = session).news()

        assertEquals("Tadinya tanpa ruang", newsOf(session.copy(place = "Ruang 101")))
        assertEquals(
            "Tadinya 08.00, tanpa ruang", newsOf(session.copy(start = LocalTime.of(9, 0), place = "Ruang 101")),
        )
        // There was no end that could be named.
        assertEquals("", newsOf(session.copy(end = LocalTime.of(9, 40))))
    }

    // The calendar of a month.

    @Test
    fun `exams come before deadlines, and ordinary classes are not named`() {
        val exam = Event(id = 4, title = "UTS Basis Data", kind = Kind.EXAM, date = jan(5))
        val lines = table.agenda(listOf(report, exam)).byDay(jan(5), jan(5), table).getValue(jan(5))
        assertEquals(listOf("UTS", "Tugas"), table.special(lines).map { it.label() })
    }

    @Test
    fun `one word for every kind of line`() {
        fun word(title: String, kind: Kind, state: State = State.ACTIVE) =
            DayLine(Event(title = title, kind = kind, date = jan(5), state = state), null).label()

        assertEquals("Kuis", word("kuis Jarkom", Kind.EXAM))
        assertEquals("Ujian", word("Ujian praktikum", Kind.EXAM))
        assertEquals("Ganti", word("Kelas pengganti PBO", Kind.CLASS))
        assertEquals("Rapat", word("Rapat himpunan", Kind.MEETING))
        assertEquals("Batal", word("Rapat himpunan", Kind.MEETING, State.CANCELLED))
    }

    private fun titlesOf(agenda: List<Event>, now: LocalDateTime): List<String> =
        table.ahead(agenda, now).week.first { it.date == now.toLocalDate() }.lines.map { it.event.title }

    private fun jan(day: Int): LocalDate = LocalDate.of(2027, 1, day)
}
