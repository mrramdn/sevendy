package io.github.mrramdn.sevendy.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The 1st and the 8th of February 2027 are Mondays. */
class HomeTest {

    private val statistics = weekly(1, "Statistika", DayOfWeek.MONDAY, "09:20", "11:00", "Ruang 305")
    private val basdat = weekly(2, "Basis Data", DayOfWeek.MONDAY, "13:20", "15:00", "Ruang 401")
    private val jarkom = weekly(3, "Jaringan Komputer", DayOfWeek.TUESDAY, "07:20", "09:00", "Ruang 512")
    private val futsal =
        weekly(4, "Latihan futsal", DayOfWeek.WEDNESDAY, "19:00", "21:00", "GOR").copy(kind = Kind.OTHER)
    private val table = Timetable(listOf(statistics, basdat, jarkom, futsal))

    private val report = deadline(1, "Laporan praktikum", feb(10), "Jaringan Komputer")
    private val meeting = event(2, "Rapat himpunan", feb(12), "19:00").copy(place = "Zoom")
    private val essay = deadline(3, "Makalah PBO", feb(22))
    private val exam = event(4, "UTS Basis Data", LocalDate.of(2027, 3, 1), "08:00").copy(kind = Kind.EXAM)

    /** In the middle of the first class. */
    private val now: LocalDateTime = feb(8).atTime(10, 32)

    private fun event(id: Long, title: String, day: LocalDate, start: String) =
        Event(id = id, title = title, date = day, start = LocalTime.parse(start))

    private fun deadline(id: Long, title: String, day: LocalDate, course: String = "") =
        event(id, title, day, "23:59").copy(kind = Kind.DEADLINE, course = course)

    private fun home(vararg saved: Event, at: LocalDateTime = now, with: Timetable = table) =
        Agenda(with.agenda(saved.toList()), with).home(at)

    /** "Mon 8 Basis Data", and a minus before the name on a day that it left. */
    private fun List<DayLine>.names() =
        map { "${it.day.dayOfMonth} ${if (it.isGone) "-" else ""}${it.event.title}" }

    @Test
    fun `now comes first, and below it the rest of the day`() {
        val home = home(report, meeting)
        assertEquals("Statistika", home.first?.event?.title)
        assertEquals(listOf("8 Basis Data"), home.rest.names())
        assertEquals(listOf("10 Laporan praktikum", "12 Rapat himpunan"), home.toRemember.names())
        assertEquals(emptyList<DayLine>(), home.over)
        assertEquals(listOf("Statistika", "Basis Data", "Jaringan Komputer"), home.courses.map { it.course })
    }

    @Test
    fun `what was held today stays in sight until midnight`() {
        val missed = basdat.sessionOn(feb(8)).copy(state = State.MISSED)
        // It is known before the class is over, and then the next one is what matters.
        val during = home(missed, at = feb(8).atTime(14, 0))
        assertEquals(listOf("8 Statistika", "8 Basis Data"), during.over.names())
        assertEquals("Jaringan Komputer" to feb(9), during.first?.event?.let { it.title to it.date })
        assertEquals(emptyList<DayLine>(), during.rest)

        assertEquals(emptyList<DayLine>(), home(missed, at = feb(9).atTime(0, 0)).over)
        val cancelled = statistics.sessionOn(feb(8)).copy(state = State.CANCELLED)
        assertEquals(emptyList<DayLine>(), home(cancelled).over)
    }

    @Test
    fun `what is over says whether somebody was in class, and only of a class`() {
        val lunch = event(5, "Makan siang", feb(8), "12:00").copy(place = "Kantin")
        val evening = feb(8).atTime(20, 0)
        val events = table.agenda(listOf(lunch, basdat.sessionOn(feb(8)).copy(state = State.MISSED)))
        val agenda = Agenda(events, table)
        val texts = agenda.home(evening).over.map { agenda.overText(it) }
        assertEquals(listOf("Masuk", "Kantin", "Tidak masuk"), texts.map { it.details })
        assertEquals(listOf("", "", ""), texts.map { it.extra })
        assertEquals("Basis Data, 13.20 sampai 15.00, Tidak masuk", texts.last().spoken)
    }

    @Test
    fun `a day with nothing left gives way to the next one that has something`() {
        val evening = home(at = feb(9).atTime(9, 0))
        assertEquals(feb(10), evening.first?.event?.date)
        // Two weeks without lectures.
        val holiday = table.copy(classes = table.classes - futsal, breaks = listOf(Break(feb(9), feb(28))))
        val away = home(with = holiday, at = feb(9).atTime(9, 0))
        assertEquals(LocalDate.of(2027, 3, 1), away.first?.event?.date)
        assertEquals(listOf("1 Basis Data"), away.rest.names())

        val nothing = home(report, with = Timetable())
        assertNull(nothing.first)
        assertEquals(listOf("10 Laporan praktikum"), nothing.toRemember.names())
        assertEquals(emptyList<Attendance>(), nothing.courses)
    }

    @Test
    fun `something that goes on after midnight stands above the new day`() {
        val party = event(5, "Begadang tugas", feb(7), "22:00").copy(end = LocalTime.of(2, 0))
        val home = home(party, at = feb(8).atTime(1, 0))
        assertEquals("Begadang tugas", home.first?.event?.title)
        assertEquals(listOf("8 Statistika", "8 Basis Data"), home.rest.names())
        assertEquals(emptyList<DayLine>(), home.toRemember)
    }

    @Test
    fun `a class that does not take place stands in one of the two lists`() {
        val cancelled = basdat.sessionOn(feb(8)).copy(state = State.CANCELLED)
        assertEquals(listOf("8 Basis Data"), home(cancelled).rest.names())
        assertEquals(emptyList<DayLine>(), home(cancelled).toRemember)
        // The large block is about tomorrow now, and today still has to say it.
        val later = home(cancelled, at = feb(8).atTime(11, 0))
        assertEquals(feb(9), later.first?.event?.date)
        assertEquals(listOf("8 Basis Data"), later.toRemember.names())

        val moved = basdat.sessionOn(feb(15)).copy(date = feb(13))
        val both = home(moved, at = feb(9).atTime(8, 0)).toRemember
        assertEquals(listOf("13 Basis Data", "15 -Basis Data"), both.names())
    }

    @Test
    fun `after a week it only says what there is, but never hides a single thing`() {
        val far = arrayOf(essay, exam, deadline(5, "Resume", LocalDate.of(2027, 3, 8)))
        val busy = home(report, meeting, deadline(6, "Tugas 3", feb(11)), deadline(7, "Poster", feb(14)), *far)
        val near = listOf("10 Laporan praktikum", "11 Tugas 3", "12 Rapat himpunan", "14 Poster")
        assertEquals(near, busy.toRemember.names())
        assertEquals(listOf("22 Makalah PBO", "1 UTS Basis Data", "8 Resume"), busy.later.names())
        assertEquals("Makalah PBO 22 Feb, UTS Basis Data 1 Mar, dan 1 lagi", laterText(busy.later, feb(8)))
        assertEquals("Makalah PBO 22 Feb dan UTS Basis Data 1 Mar", laterText(busy.later.take(2), feb(8)))

        // In a quiet week there is room for what comes after it.
        val quiet = home(report, *far)
        assertEquals(4, quiet.toRemember.size)
        assertEquals(emptyList<DayLine>(), quiet.later)
        val five = home(report, *far, deadline(8, "Proposal", LocalDate.of(2027, 3, 15)))
        assertEquals(3 to 2, five.toRemember.size to five.later.size)
    }

    @Test
    fun `a deadline that nobody ticked off stays on top for a week`() {
        val forgotten = deadline(5, "Resume bab 2", feb(4))
        assertEquals(listOf("4 Resume bab 2", "10 Laporan praktikum"), home(forgotten, report).toRemember.names())
        val done = forgotten.copy(state = State.DONE)
        assertEquals(listOf("10 Laporan praktikum"), home(done, report).toRemember.names())
        assertEquals("4 Resume bab 2", home(forgotten, at = feb(11).atTime(8, 0)).toRemember.names().first())
        assertEquals(emptyList<DayLine>(), home(forgotten, at = feb(12).atTime(8, 0)).toRemember)
    }

    @Test
    fun `whatever is saved, nothing is left out and nothing stands there twice`() {
        val random = Random(8)
        var checked = 0
        repeat(2_000) {
            val saved = List(random.nextInt(9)) { randomEntry(it + 10L, random) } + randomSessions(random)
            val at = feb(1).atTime(6, 0).plusMinutes(random.nextLong(14 * 24 * 60))
            val today = at.toLocalDate()
            val agenda = Agenda(table.agenda(saved), table)
            val home = agenda.home(at)

            val lines = listOfNotNull(home.first) + home.rest + home.toRemember + home.later
            assertEquals(lines, lines.distinctBy { listOf(it.event.id, it.day, it.isGone) })

            val shown = lines.filterNot { it.isGone }.map { it.event }.toSet()
            val isToday = agenda.events.any { it.date <= today && it.isPlaceToBe(at) }
            val wanted = agenda.events.filter { event ->
                val isForgotten = event.kind == Kind.DEADLINE && event.date >= today.minusDays(7)
                when {
                    event.state == State.DONE || event.state == State.MISSED -> false
                    event.isOver(at) -> isForgotten && event.state == State.ACTIVE
                    else -> !table.isRegular(event) || isToday && event.date == today
                }
            }
            assertEquals("At $at", emptyList<Event>(), wanted.filter { it !in shown })
            // Everything else that stands there is an ordinary class of the next day with something on it.
            val day = home.first?.event?.date
            assertEquals("At $at", emptyList<Event>(), (shown - wanted.toSet()).filter { it.date != day })
            checked += wanted.size
        }
        assertTrue("Only $checked", checked > 10_000)
    }

    private fun Event.isPlaceToBe(at: LocalDateTime) =
        kind != Kind.DEADLINE && state == State.ACTIVE && !isOver(at)

    private fun randomEntry(id: Long, random: Random): Event {
        val kind = Kind.entries.random(random)
        val start = if (random.nextInt(5) == 0) null else LocalTime.of(random.nextInt(24), 0)
        val day = feb(1).plusDays(random.nextLong(-3, 45))
        return Event(
            id = id, title = "Jadwal $id", kind = kind, date = day, start = start,
            end = start?.takeIf { kind != Kind.DEADLINE && random.nextBoolean() }?.plusHours(random.nextLong(1, 4)),
            movedFrom = day.minusDays(random.nextLong(1, 9)).takeIf { random.nextInt(4) == 0 },
            state = when (random.nextInt(8)) {
                0 -> State.CANCELLED
                1 -> if (kind == Kind.DEADLINE) State.DONE else State.ACTIVE
                else -> State.ACTIVE
            },
        )
    }

    /** Some classes that something happened to. */
    private fun randomSessions(random: Random): List<Event> = table.classes.flatMap { weekly ->
        val first = feb(1).plusDays(weekly.weekday.value - 1L)
        (0L..4L).filter { random.nextInt(4) == 0 }.map { week ->
            val session = weekly.sessionOn(first.plusWeeks(week))
            when (random.nextInt(4)) {
                0 -> session.copy(state = State.CANCELLED)
                1 -> session.copy(state = State.MISSED)
                2 -> session.copy(place = "Aula")
                else -> session.copy(date = session.date.plusDays(random.nextLong(1, 9)), movedFrom = session.date)
            }
        }
    }

    @Test
    fun `the large block counts the minutes`() {
        fun first(vararg saved: Event, at: LocalDateTime = now) =
            checkNotNull(home(*saved, at = at).first).firstText(at)

        val now = first()
        assertEquals("Sekarang" to "Statistika", now.moment to now.title)
        assertEquals("Ruang 305, sampai 11.00", now.details)
        assertEquals("28" to "menit lagi", now.number to now.unit)
        assertEquals(0.72f, now.passed, 0.001f)
        assertEquals("Sekarang, Statistika, 28 menit lagi, Ruang 305, sampai 11.00", now.spoken)

        val next = first(at = feb(8).atTime(12, 32))
        assertEquals("Berikutnya, 48 menit lagi", next.moment)
        assertEquals("13.20" to "", next.number to next.unit)
        assertEquals("Ruang 401, sampai 15.00", next.details)
        assertEquals(0f, next.passed, 0f)

        val tomorrow = first(at = feb(8).atTime(17, 0))
        assertEquals("Besok, Selasa 9 Februari" to "07.20", tomorrow.moment to tomorrow.number)
        val cancelled = jarkom.sessionOn(feb(9)).copy(state = State.CANCELLED)
        assertEquals("Rabu 10 Februari", first(cancelled, at = feb(8).atTime(17, 0)).moment)
    }

    @Test
    fun `the large block says no number that it does not know`() {
        fun text(event: Event, at: LocalDateTime = now) = event.line().firstText(at)

        val open = event(5, "Kerja kelompok", feb(8), "09:00").copy(place = "Perpustakaan")
        assertEquals("Sekarang" to "", text(open).let { it.moment to it.number })
        assertEquals("Perpustakaan, sejak 09.00", text(open).details)
        val long = open.copy(end = LocalTime.of(16, 0))
        assertEquals("" to "Selesai 5 jam 28 menit lagi", text(long).let { it.number to it.extra })
        assertEquals("Perpustakaan, sampai 16.00", text(long).details)
        assertEquals("120", text(long, feb(8).atTime(14, 0)).number)

        val words = open.copy(start = null, timeWords = "ba'da Isya", place = "Gazebo")
        assertEquals("Hari ini" to "", text(words).let { it.moment to it.number })
        assertEquals("Ba'da Isya, Gazebo", text(words).details)
        assertEquals("Hari ini, Kerja kelompok, Ba'da Isya, Gazebo", text(words).spoken)
        val moved = open.copy(date = feb(9), movedFrom = feb(8))
        assertEquals("Tadinya Senin 8", text(moved).extra)
    }
}
