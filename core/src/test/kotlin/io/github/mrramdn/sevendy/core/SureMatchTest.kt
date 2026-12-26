package io.github.mrramdn.sevendy.core

import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Test

/** When the app may take an entry without asking, and when the user has to point it out. */
class SureMatchTest {

    private val monday = LocalDate.of(2027, 1, 4)
    private val tuesday = LocalDate.of(2027, 1, 5)
    private val friday = LocalDate.of(2027, 1, 8)

    private fun entry(
        course: String,
        date: LocalDate = friday,
        title: String = "Kelas $course",
        kind: Kind = Kind.CLASS,
    ) = Event(title = title, kind = kind, course = course, date = date, start = LocalTime.of(13, 0))

    private fun said(
        title: String,
        course: String = "",
        kind: Kind = Kind.CLASS,
        oldDate: SaidDate = SaidDate(),
        oldStart: String = "",
    ): Draft {
        val item = FoundItem(
            action = Action.CANCEL,
            kind = kind,
            title = title,
            course = course,
            oldDate = oldDate,
            oldStartTime = oldStart,
        )
        return draftOf(item, title, monday)
    }

    private fun find(draft: Draft, vararg events: Event): Match = EventMatcher.find(draft, events.toList(), monday)

    private fun sure(event: Event): Match = Match.One(event)

    private fun ask(vararg events: Event): Match = Match.Several(events.toList())

    @Test
    fun `another day or hour than announced has to be confirmed`() {
        val jarkom = entry("Jarkom", tuesday)
        val thursday = SaidDate(weekday = SaidWeekday.THURSDAY)
        assertEquals(ask(jarkom), find(said("Kelas Jarkom", "Jarkom", oldDate = thursday), jarkom))
        assertEquals(ask(jarkom), find(said("Kelas Jarkom", "Jarkom", oldStart = "10:00"), jarkom))
        assertEquals(sure(jarkom), find(said("Kelas Jarkom", "Jarkom", oldStart = "13:00"), jarkom))
    }

    @Test
    fun `the second assignment is not the first one`() {
        val first = entry("Jarkom", title = "Tugas 1 Jarkom", kind = Kind.DEADLINE)
        val second = entry("Jarkom", title = "Tugas 2 Jarkom", kind = Kind.DEADLINE)
        val draft = said("Tugas 2 Jarkom", "Jarkom", Kind.DEADLINE)
        assertEquals(ask(first), find(draft, first))
        assertEquals(sure(second), find(draft, first, second))
        assertEquals(sure(first), find(said("Tugas Jarkom", "Jarkom", Kind.DEADLINE), first))
        assertEquals(ask(first, second), find(said("Tugas Jarkom", "Jarkom", Kind.DEADLINE), first, second))
    }

    @Test
    fun `details that only one side gives do not stand in the way`() {
        val quiz = entry("Basis Data", title = "Kuis Basis Data", kind = Kind.EXAM)
        assertEquals(sure(quiz), find(said("Kuis normalisasi Basdat", "Basdat", Kind.EXAM), quiz))
        val talk = entry("Basdat", title = "Presentasi kelompok 3 Basdat", kind = Kind.OTHER)
        assertEquals(sure(talk), find(said("Presentasi Basis Data", "Basis Data", Kind.OTHER), talk))
    }

    @Test
    fun `a course with a longer name is another course`() {
        val basdat = entry("Basis Data")
        assertEquals(ask(basdat), find(said("Kelas Basis Data Lanjut", "Basis Data Lanjut"), basdat))
        val lanjut = entry("Basis Data Lanjut")
        assertEquals(ask(lanjut), find(said("Kelas Basis Data", "Basis Data"), lanjut))
        assertEquals(sure(basdat), find(said("Kelas Basdat", "Basdat"), basdat))
    }

    @Test
    fun `a word is not short for itself and the start of the next word`() {
        // "jaringan" is "jaringa" and "n", but that does not make it short for "Jaringan Nirkabel".
        val komputer = entry("Jaringan Komputer")
        val nirkabel = entry("Jaringan Nirkabel")
        val draft = said("Kelas Jaringan Nirkabel", "Jaringan Nirkabel")
        assertEquals(ask(komputer), find(draft, komputer))
        assertEquals(sure(nirkabel), find(draft, komputer, nirkabel))
    }

    @Test
    fun `everyday words do not name anything`() {
        val report = entry("Jarkom", title = "Laporan Jarkom", kind = Kind.DEADLINE)
        assertEquals(sure(report), find(said("Deadline pengumpulan laporan Jarkom", "Jarkom", Kind.DEADLINE), report))
        assertEquals(Match.None, find(said("Deadline pengumpulan", kind = Kind.MEETING), report))
    }

    @Test
    fun `a deadline is often extended when it has just passed`() {
        val report = entry("Jarkom", monday.minusDays(1), "Laporan Jarkom", Kind.DEADLINE)
        val draft = said("Laporan Jarkom", "Jarkom", Kind.DEADLINE)
        assertEquals(sure(report), find(draft, report))
        assertEquals(sure(report), find(said("Deadline laporan Jarkom diperpanjang", "Jarkom", Kind.DEADLINE), report))
    }

    @Test
    fun `the deadline that has just passed is offered next to the coming one`() {
        val passed = entry("Jarkom", monday.minusDays(1), "Tugas 1 Jarkom", Kind.DEADLINE)
        val coming = entry("Jarkom", LocalDate.of(2027, 1, 17), "Tugas 2 Jarkom", Kind.DEADLINE)
        assertEquals(ask(passed, coming), find(said("Tugas Jarkom", "Jarkom", Kind.DEADLINE), passed, coming))
        val onSunday = said("Tugas Jarkom", "Jarkom", Kind.DEADLINE, SaidDate(weekday = SaidWeekday.SUNDAY))
        assertEquals(sure(passed), find(onSunday, passed, coming))
    }

    @Test
    fun `a class that is over has to be confirmed`() {
        val yesterday = entry("Jarkom", monday.minusDays(1))
        val nextWeek = entry("Jarkom", LocalDate.of(2027, 1, 10))
        assertEquals(sure(nextWeek), find(said("Kelas Jarkom", "Jarkom"), yesterday, nextWeek))
        // "Kelas Minggu pindah ke Lab 3" is about the coming Sunday, but maybe only the last one was saved.
        val onSunday = said("Kelas Jarkom", "Jarkom", oldDate = SaidDate(weekday = SaidWeekday.SUNDAY))
        assertEquals(ask(yesterday), find(onSunday, yesterday))
        assertEquals(sure(nextWeek), find(onSunday, yesterday, nextWeek))
    }

    @Test
    fun `a practical is not the lecture of that course`() {
        val lecture = entry("Jaringan Komputer", tuesday, "Jaringan Komputer")
        val practical = entry("Jarkom", tuesday, "Praktikum Jarkom")
        val tomorrow = SaidDate(relative = Relative.TOMORROW)
        assertEquals(ask(lecture), find(said("Praktikum Jarkom", "Jarkom", oldDate = tomorrow), lecture))
        for (title in listOf("Kelas Jarkom", "Kuliah Jarkom", "Jarkom")) {
            assertEquals(title, sure(lecture), find(said(title, "Jarkom", oldDate = tomorrow), lecture, practical))
        }
        val uts = entry("Jarkom", title = "UTS Jarkom", kind = Kind.EXAM)
        assertEquals(ask(uts), find(said("Responsi Jarkom", "Jarkom", Kind.EXAM), uts))
        // But a paper is an assignment, whatever it is called.
        val paper = entry("Jarkom", title = "Makalah Jarkom", kind = Kind.DEADLINE)
        assertEquals(sure(paper), find(said("Tugas Jarkom", "Jarkom", Kind.DEADLINE), paper))
    }

    @Test
    fun `another kind has to be confirmed, an unknown kind does not`() {
        val quiz = entry("Jarkom", title = "Kuis Jarkom", kind = Kind.EXAM)
        val meeting = entry("Jarkom", title = "Jarkom", kind = Kind.MEETING)
        assertEquals(ask(quiz), find(said("Jarkom", "Jarkom", Kind.DEADLINE), quiz))
        assertEquals(sure(meeting), find(said("Jarkom", "Jarkom", Kind.OTHER), meeting))
        assertEquals(sure(quiz), find(said("Jarkom", "Jarkom", Kind.OTHER), quiz))
    }

    @Test
    fun `an entry that is one point ahead is not far enough ahead`() {
        val withHour = entry("Jarkom")
        val withoutHour = entry("Jarkom", tuesday).copy(start = null)
        val atOne = said("Kelas Jarkom", "Jarkom", oldStart = "13:00")
        assertEquals(ask(withoutHour, withHour), find(atOne, withHour, withoutHour))
        assertEquals(sure(withoutHour), find(atOne, withoutHour))
    }

    @Test
    fun `a short name has at least three letters`() {
        val pancasila = entry("", title = "Kelas Pancasila")
        assertEquals(Match.None, find(said("Kelas Pa"), pancasila))
        assertEquals(sure(pancasila), find(said("Kelas Pan"), pancasila))
    }

    @Test
    fun `another year is another day`() {
        val jarkom = entry("Jarkom")
        val lastYear = SaidDate(day = 8, month = 1, year = 2026)
        assertEquals(ask(jarkom), find(said("Kelas Jarkom", "Jarkom", oldDate = lastYear), jarkom))
    }

    @Test
    fun `only the word for its kind is not enough to be sure`() {
        val replacement = entry("Basdat", LocalDate.of(2027, 1, 19), "Kelas pengganti Basdat")
        assertEquals(ask(replacement), find(said("Kelas"), replacement))
        val tomorrow = said("Kelas", oldDate = SaidDate(relative = Relative.TOMORROW))
        val jarkom = entry("Jarkom", tuesday)
        assertEquals(sure(jarkom), find(tomorrow, replacement, jarkom))
    }

    @Test
    fun `a cancellation without a course offers everything of that day`() {
        val jarkom = entry("Jarkom")
        val basdat = entry("Basdat").copy(start = LocalTime.of(15, 0))
        val onFriday = SaidDate(weekday = SaidWeekday.FRIDAY)
        for (title in listOf("Semua kelas", "Perkuliahan", "Kelas dicancel", "Kelas via Zoom", "Kelas Bu Rina")) {
            val draft = said(title, oldDate = onFriday)
            assertEquals(title, ask(jarkom, basdat), find(draft, basdat, entry("PBO", tuesday), jarkom))
        }
        // A practical is no "kelas" by its name, but it does not take place either.
        val practical = entry("Basdat", title = "Praktikum Basdat").copy(start = LocalTime.of(15, 0))
        assertEquals(ask(jarkom, practical), find(said("Semua kelas", oldDate = onFriday), jarkom, practical))
        // The name of the lecturer is not in the agenda, so it can be another class than hers.
        assertEquals(ask(jarkom), find(said("Kelas Bu Rina", oldDate = onFriday), jarkom))
        assertEquals(sure(jarkom), find(said("Semua kelas", oldDate = onFriday), jarkom))
    }

    @Test
    fun `the lab of a course is not its lecture, whatever it is called`() {
        val lecture = entry("Jaringan Komputer", tuesday)
        val lab = entry("Praktikum Jaringan Komputer", friday)
        for (title in listOf("Praktikum Jarkom", "Kelas praktikum Jarkom", "Lab Jarkom", "Kelas LAB Jarkom")) {
            assertEquals(title, sure(lab), find(said(title, "Jarkom"), lecture, lab))
        }
        for (title in listOf("Jarkom", "Kelas Jarkom", "LEC Jarkom", "Kuliah Jarkom")) {
            assertEquals(title, sure(lecture), find(said(title, "Jarkom"), lecture, lab))
        }
    }

    @Test
    fun `an entry of that name on another day is offered too`() {
        val struktur = entry("Struktur Data", tuesday)
        val basdat = entry("Basis Data")
        val draft = said("Kelas Basis Data", "Basis Data", oldDate = SaidDate(relative = Relative.TOMORROW))
        assertEquals(ask(struktur, basdat), find(draft, basdat, struktur))
    }

    @Test
    fun `a weekday alone is the one close to the message`() {
        val soon = entry("Jarkom")
        val later = entry("Jarkom", LocalDate.of(2027, 1, 22))
        val onFriday = SaidDate(weekday = SaidWeekday.FRIDAY)
        assertEquals(sure(soon), find(said("Kelas Jarkom", "Jarkom", oldDate = onFriday), soon, later))
        assertEquals(ask(later), find(said("Kelas Jarkom", "Jarkom", oldDate = onFriday), later))
    }

    @Test
    fun `every way to name the old day finds the class of that day`() {
        val days = mapOf(
            SaidDate(relative = Relative.TODAY) to monday,
            SaidDate(relative = Relative.DAY_AFTER_TOMORROW) to LocalDate.of(2027, 1, 6),
            SaidDate(relative = Relative.IN_DAYS, inDays = 3) to LocalDate.of(2027, 1, 7),
            SaidDate(weekday = SaidWeekday.FRIDAY, relative = Relative.THIS_WEEK) to friday,
            SaidDate(day = 13) to LocalDate.of(2027, 1, 13),
            SaidDate(day = 14, month = 2) to LocalDate.of(2027, 2, 14),
            SaidDate(day = 5, relative = Relative.NEXT_MONTH) to LocalDate.of(2027, 2, 5),
            SaidDate(day = 20, relative = Relative.THIS_MONTH) to LocalDate.of(2027, 1, 20),
        )
        // A class on every day of two weeks, and in both months on the 5th, the 14th and the 20th.
        val dates = (0L..16L).map { monday.plusDays(it) } + listOf(5, 14, 20).map { LocalDate.of(2027, 2, it) }
        val classes = dates.map { entry("Jarkom", it) }
        for ((oldDate, date) in days) {
            val draft = said("Kelas Jarkom", "Jarkom", oldDate = oldDate)
            assertEquals("$oldDate", sure(classes.first { it.date == date }), find(draft, *classes.toTypedArray()))
        }
    }

    @Test
    fun `on a Sunday this week can be the one that ends or the one that begins`() {
        val sunday = LocalDate.of(2027, 1, 3)
        val old = SaidDate(weekday = SaidWeekday.FRIDAY, relative = Relative.THIS_WEEK)
        val draft = said("Kelas Jarkom", "Jarkom", oldDate = old)
        val jarkom = entry("Jarkom")
        assertEquals(sure(jarkom), EventMatcher.find(draft, listOf(jarkom), sunday))
        assertEquals(ask(jarkom), EventMatcher.find(draft, listOf(jarkom), sunday.minusDays(1)))
    }

    @Test
    fun `next Friday and Friday next week, on a Monday and on a Sunday`() {
        val sunday = LocalDate.of(2027, 1, 10)
        val fridays = listOf(8, 15, 22, 29).map { entry("Jarkom", LocalDate.of(2027, 1, it)) }
        fun sureOnes(relative: Relative, sentOn: LocalDate): List<Int> {
            val old = SaidDate(weekday = SaidWeekday.FRIDAY, relative = relative)
            val draft = said("Kelas Jarkom", "Jarkom", oldDate = old)
            val found = fridays.filter { EventMatcher.find(draft, listOf(it), sentOn) == sure(it) }
            return found.map { it.date.dayOfMonth }
        }
        assertEquals(listOf(8, 15), sureOnes(Relative.NEXT, monday))
        assertEquals(listOf(15), sureOnes(Relative.NEXT_WEEK, monday))
        assertEquals(listOf(15, 22), sureOnes(Relative.NEXT, sunday))
        assertEquals(listOf(15, 22), sureOnes(Relative.NEXT_WEEK, sunday))
    }
}
