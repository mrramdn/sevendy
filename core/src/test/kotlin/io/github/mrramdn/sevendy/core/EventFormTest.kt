package io.github.mrramdn.sevendy.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EventFormTest {
    private val friday = LocalDate.of(2027, 1, 8)
    private val one = LocalTime.of(13, 0)

    private val quiz = Event(
        id = 7,
        title = "Kuis Jarkom",
        kind = Kind.EXAM,
        course = "Jarkom",
        date = friday,
        start = one,
        end = LocalTime.of(14, 40),
        place = "Lab 3B",
        link = "https://zoom.us/j/1?pwd=x",
        bring = listOf("laptop", "KTM"),
        note = "Buku tertutup.",
        message = "Kuis Jarkom Jumat jam 13.00",
        quotes = Quotes(title = "Kuis Jarkom"),
        movedFrom = LocalDate.of(2027, 1, 7),
        state = State.CANCELLED,
        savedAt = LocalDateTime.of(2027, 1, 4, 10, 0),
    )

    /** The smallest form that can be saved. */
    private val filled = EventForm(title = "Kuis Jarkom", date = friday)

    private fun EventForm.link(typed: String): String? = copy(link = typed).toEvent(null)?.link

    @Test
    fun `an entry goes through the form unchanged`() {
        assertEquals("laptop, KTM", quiz.toForm().bring)
        assertEquals(quiz, quiz.toForm().toEvent(quiz))
        val evening = quiz.copy(start = null, end = null, timeWords = "ba'da Isya")
        assertEquals(evening, evening.toForm().toEvent(evening))
    }

    @Test
    fun `a new entry has only what was typed`() {
        val form = filled.copy(course = " Jarkom ", title = " Kuis Jarkom ", place = "Lab 3B ", note = " Buku tertutup")
        assertEquals(
            Event(title = "Kuis Jarkom", course = "Jarkom", date = friday, place = "Lab 3B", note = "Buku tertutup"),
            form.toEvent(null),
        )
    }

    @Test
    fun `only a deadline has a priority`() {
        val task = Event(id = 7, title = "Laporan", kind = Kind.DEADLINE, date = friday, priority = Priority.HIGH)
        assertEquals(task, task.toForm().toEvent(task))
        assertEquals(Priority.MEDIUM, task.toForm().copy(kind = Kind.EXAM).toEvent(task)?.priority)
    }

    @Test
    fun `every mistake is named`() {
        val form = EventForm(title = " ", link = "zoom")
        assertEquals(setOf(Mistake.NO_TITLE, Mistake.NO_DATE, Mistake.NOT_A_LINK), form.mistakes)
        assertNull(form.toEvent(quiz))
        assertEquals(emptySet<Mistake>(), filled.mistakes)
        assertEquals(setOf(Mistake.NO_TITLE), filled.copy(title = "").mistakes)
        assertEquals(setOf(Mistake.NO_DATE), filled.copy(date = null).mistakes)
        assertNull(filled.copy(date = null).toEvent(quiz))
    }

    @Test
    fun `things to bring are cut at commas and new lines`() {
        val form = filled.copy(bring = "laptop, KTM,\n kalkulator\n\n,")
        assertEquals(listOf("laptop", "KTM", "kalkulator"), form.toEvent(null)?.bring)
        assertEquals(emptyList<String>(), filled.toEvent(null)?.bring)
    }

    @Test
    fun `a deadline has one hour and the end comes back`() {
        val form = quiz.toForm().copy(kind = Kind.DEADLINE)
        val deadline = form.toEvent(quiz)
        assertEquals(Kind.DEADLINE, deadline?.kind)
        assertEquals(one, deadline?.start)
        assertNull(deadline?.end)
        assertEquals(quiz, form.copy(kind = Kind.EXAM).toEvent(quiz))
    }

    @Test
    fun `something cancelled takes place after all when it gets another day or hour`() {
        val cancelled = quiz.copy(state = State.CANCELLED)
        assertEquals(State.CANCELLED, cancelled.toForm().copy(place = "Lab 2").toEvent(cancelled)?.state)
        assertEquals(State.ACTIVE, cancelled.toForm().copy(start = LocalTime.of(15, 0)).toEvent(cancelled)?.state)
        assertEquals(State.ACTIVE, cancelled.toForm().copy(date = quiz.date.plusDays(1)).toEvent(cancelled)?.state)
    }

    @Test
    fun `the kind is what the form says`() {
        assertEquals(Kind.EXAM, quiz.toForm().toEvent(quiz)?.kind)
        assertEquals(Kind.CLASS, quiz.toForm().copy(kind = Kind.CLASS).toEvent(quiz)?.kind)
        assertEquals(Kind.OTHER, filled.toEvent(null)?.kind)
    }

    @Test
    fun `a class on two days of the week is two weekly classes`() {
        val term = Term(friday, friday.plusWeeks(16))
        val days = setOf(DayOfWeek.WEDNESDAY, DayOfWeek.MONDAY)
        val form = EventForm(
            kind = Kind.CLASS, title = " PBO ", start = one, place = "420", isWeekly = true, weekdays = days, color = 4,
        )
        val classes = form.toClasses(null, term)

        assertEquals(listOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY), classes.map { it.weekday })
        assertEquals(setOf("PBO"), classes.map { it.name }.toSet())
        assertEquals(term.lastDay, classes[0].lastDay)
        assertNull(form.toEvent(null))
    }

    @Test
    fun `a weekly class goes through the form unchanged`() {
        val weekly = WeeklyClass(
            id = 3, name = "PBO", weekday = DayOfWeek.MONDAY, start = one, end = LocalTime.of(14, 40), place = "420",
            link = "https://zoom.us/j/1", bring = listOf("laptop", "kabel"), note = "Duduk per kelompok.", color = 4,
            firstDay = friday, lastDay = friday.plusWeeks(3),
        )
        assertEquals(listOf(weekly), weekly.toForm().toClasses(weekly, Term.from(friday)))

        // Until an hour takes the place of the words for it.
        val slot = weekly.copy(start = null, end = null, timeWords = "jam ke-3").toForm()
        assertEquals("jam ke-3", slot.timeWords)
        assertEquals("", slot.copy(start = one).toClasses(weekly, Term.from(friday)).single().timeWords)
    }

    @Test
    fun `what a message changed while the form was open stays`() {
        val opened = quiz.toForm()
        val moved = quiz.copy(date = LocalDate.of(2027, 1, 11), end = null, place = "Lab 2")

        val typed = opened.copy(bring = "laptop, KTM, kabel")
        val both = typed.onto(moved.toForm(), opened).toEvent(moved)
        assertEquals(moved.copy(bring = listOf("laptop", "KTM", "kabel")), both)

        // Whoever typed another hour meant it for the day that stood next to it.
        val later = opened.copy(start = LocalTime.of(14, 0))
        assertEquals(later.copy(place = "Lab 2"), later.onto(moved.toForm(), opened))
        // The usual case: nothing changed in the meantime.
        assertEquals(later, later.onto(opened, opened))
    }

    @Test
    fun `every week needs a weekday and an hour, but no date`() {
        val form = EventForm(kind = Kind.CLASS, title = "PBO", isWeekly = true)
        assertEquals(setOf(Mistake.NO_WEEKDAY, Mistake.NO_START), form.mistakes)
        assertEquals(emptyList<WeeklyClass>(), form.toClasses(null, Term.from(friday)))
        // An exam comes once, whatever the switch says.
        assertEquals(setOf(Mistake.NO_DATE), form.copy(kind = Kind.EXAM).mistakes)
    }

    @Test
    fun `an hour takes the place of the words for it`() {
        val evening = filled.copy(timeWords = "ba'da Isya")
        assertEquals("ba'da Isya", evening.toEvent(null)?.timeWords)
        assertEquals("", evening.copy(start = one).toEvent(null)?.timeWords)
    }

    @Test
    fun `an entry that is back on its old day was not moved`() {
        val back = quiz.toForm().copy(date = quiz.movedFrom).toEvent(quiz)
        assertEquals(quiz.movedFrom, back?.date)
        assertNull(back?.movedFrom)
        val further = quiz.toForm().copy(date = friday.plusDays(1)).toEvent(quiz)
        assertEquals(quiz.movedFrom, further?.movedFrom)
    }

    @Test
    fun `an end before the start is on the next day`() {
        val form = filled.copy(start = one, end = LocalTime.of(1, 40))
        assertTrue(form.endsNextDay)
        assertEquals(emptySet<Mistake>(), form.mistakes)
        assertFalse(form.copy(kind = Kind.DEADLINE).endsNextDay)
        assertFalse(form.copy(end = one).endsNextDay)
        assertFalse(form.copy(end = null).endsNextDay)
        assertFalse(form.copy(start = null).endsNextDay)
    }

    @Test
    fun `links that can be opened`() {
        assertEquals("", filled.link(" "))
        assertEquals("https://s.id/absen", filled.link(" s.id/absen "))
        assertEquals("http://kampus.ac.id:8080/a", filled.link("http://kampus.ac.id:8080/a"))
        assertEquals("https://s.id/Absen", filled.link("Https://s.id/Absen"))
        assertEquals("https://www.tiktok.com/@kampus", filled.link("www.tiktok.com/@kampus"))
    }

    @Test
    fun `what is no web address`() {
        val others = listOf(
            "zoom", "https://", "s.id/absen kelas", "rina@kampus.ac.id", "mailto:rina@kampus.ac.id",
            "https://rina@s.id/a", "tel:0812.345", "javascript:alert(1.0)",
        )
        for (typed in others) {
            assertEquals(typed, setOf(Mistake.NOT_A_LINK), filled.copy(link = typed).mistakes)
        }
    }
}
