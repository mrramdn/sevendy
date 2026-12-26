package io.github.mrramdn.sevendy.form

import io.github.mrramdn.sevendy.core.Agenda
import io.github.mrramdn.sevendy.core.Event
import io.github.mrramdn.sevendy.core.EventForm
import io.github.mrramdn.sevendy.core.Kind
import io.github.mrramdn.sevendy.core.Priority
import io.github.mrramdn.sevendy.core.State
import io.github.mrramdn.sevendy.core.Timetable
import io.github.mrramdn.sevendy.core.WeeklyClass
import io.github.mrramdn.sevendy.core.classDay
import io.github.mrramdn.sevendy.core.classId
import io.github.mrramdn.sevendy.core.toForm
import io.github.mrramdn.sevendy.ui.dayFromPicker
import io.github.mrramdn.sevendy.ui.toPicker
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FormRulesTest {

    private val monday = LocalDate.of(2027, 1, 4)
    private val now: LocalDateTime = monday.atTime(10, 32)
    private val basdat = WeeklyClass(
        id = 1, name = "Basis Data", weekday = DayOfWeek.MONDAY,
        start = LocalTime.of(13, 20), end = LocalTime.of(15, 0),
        firstDay = monday, lastDay = LocalDate.of(2027, 4, 25),
    )
    private val agenda = Timetable(listOf(basdat)).let { Agenda(it.agenda(emptyList()), it) }

    private fun event(start: LocalTime?, end: LocalTime? = null, title: String = "Rapat", date: LocalDate = monday) =
        EventForm(title = title, date = date, start = start, end = end)

    // What the priority of a task does.

    @Test
    fun `a task says when the app reminds of it, and that follows the priority`() {
        val task = event(LocalTime.of(23, 59), date = LocalDate.of(2027, 1, 8)).copy(kind = Kind.DEADLINE, title = "")
        assertEquals("Kamis 19.00 dan Jumat 20.00", task.reminders(before = null, now))
        val high = task.copy(priority = Priority.HIGH)
        assertEquals("Selasa 19.00, Kamis 19.00, dan Jumat 20.00", high.reminders(before = null, now))
        assertEquals("Kamis 19.00", task.copy(priority = Priority.LOW).reminders(before = null, now))
    }

    @Test
    fun `it says nothing without a day, for something else, and for a task that is done`() {
        val task = event(LocalTime.of(23, 59), date = LocalDate.of(2027, 1, 8)).copy(kind = Kind.DEADLINE)
        assertEquals("", task.copy(date = null).reminders(before = null, now))
        assertEquals("", task.copy(kind = Kind.EXAM).reminders(before = null, now))
        val done = Event(id = 1, title = "Rapat", kind = Kind.DEADLINE, date = monday.plusDays(4), state = State.DONE)
        assertEquals("", task.reminders(before = done.copy(start = LocalTime.of(23, 59)), now))
    }

    // The kind, and coming back every week.

    @Test
    fun `a new class comes back every week by itself, and another kind does not`() {
        val asClass = EventForm().withKind(Kind.CLASS, setsWeekly = true)
        assertTrue(asClass.isWeekly)
        assertFalse(asClass.withKind(Kind.OTHER, setsWeekly = true).isWeekly)
    }

    @Test
    fun `the switch stays as the user left it`() {
        assertFalse(EventForm().withKind(Kind.CLASS, setsWeekly = false).isWeekly)
        assertTrue(EventForm(isWeekly = true).withKind(Kind.CLASS, setsWeekly = false).isWeekly)
    }

    @Test
    fun `a meeting stays a meeting until another kind is picked`() {
        val meeting = EventForm(kind = Kind.MEETING)
        assertEquals(meeting, meeting.withKind(Kind.OTHER, setsWeekly = true))
        assertEquals(Kind.EXAM, meeting.withKind(Kind.EXAM, setsWeekly = true).kind)
    }

    @Test
    fun `the date that was picked gives the day of the week`() {
        assertEquals(setOf(DayOfWeek.MONDAY), EventForm(date = monday).withWeekly(true).weekdays)
        assertEquals(emptySet<DayOfWeek>(), EventForm().withWeekly(true).weekdays)
        val friday = EventForm(date = monday, weekdays = setOf(DayOfWeek.FRIDAY))
        assertEquals(setOf(DayOfWeek.FRIDAY), friday.withWeekly(true).weekdays)
    }

    // The end that is filled in.

    @Test
    fun `the first start fills in the end when there is a length`() {
        assertEquals(LocalTime.of(9, 0), EventForm().withStart(LocalTime.of(7, 20), minutes = 100).end)
        assertNull(EventForm().withStart(LocalTime.of(7, 20), minutes = null).end)
    }

    @Test
    fun `an end that was filled in or taken out stays as it is`() {
        val filled = EventForm(end = LocalTime.of(12, 0)).withStart(LocalTime.of(7, 20), minutes = 100)
        assertEquals(LocalTime.of(12, 0), filled.end)
        val emptied = EventForm(start = LocalTime.of(7, 0)).withStart(LocalTime.of(7, 20), minutes = 100)
        assertNull(emptied.end)
    }

    @Test
    fun `the end moves along with the start`() {
        val statistics = EventForm(start = LocalTime.of(9, 20), end = LocalTime.of(11, 0))
        assertEquals(LocalTime.of(14, 40), statistics.withStart(LocalTime.of(13, 0), minutes = null).end)
        assertEquals(LocalTime.of(9, 0), statistics.withStart(LocalTime.of(7, 20), minutes = 60).end)
    }

    // What is said about the time.

    @Test
    fun `an entry during a class clashes, before it has a title`() {
        val notes = event(LocalTime.of(14, 0), title = "").timeNotes(agenda, now)
        assertEquals("Basis Data", notes.clash?.event?.title)
        assertNull(event(LocalTime.of(15, 0)).timeNotes(agenda, now).clash)
    }

    @Test
    fun `a link that is half typed changes nothing about the clash`() {
        val form = event(LocalTime.of(14, 0)).copy(link = "htt")
        assertEquals("Basis Data", form.timeNotes(agenda, now).clash?.event?.title)
    }

    @Test
    fun `an entry that is edited does not clash with itself`() {
        val session = agenda.events.first()
        val later = session.toForm().copy(start = LocalTime.of(14, 0))
        assertNull(later.timeNotes(agenda, now, entryId = session.id).clash)
        val weekly = basdat.toForm().copy(start = LocalTime.of(14, 0))
        assertNull(weekly.timeNotes(agenda, now, classId = basdat.id).clash)
    }

    @Test
    fun `a clash with another one of the same name is worth a line as well`() {
        val lab = basdat.copy(id = 2, weekday = DayOfWeek.TUESDAY)
        val table = Timetable(listOf(basdat, lab))
        val agenda = Agenda(table.agenda(emptyList()), table)
        val session = agenda.events.first { it.classId == lab.id }

        val moved = session.toForm().copy(date = monday)
        assertEquals(monday, moved.timeNotes(agenda, now, session.id, lab.id).clash?.event?.date)
        val onMonday = lab.toForm().copy(weekdays = setOf(DayOfWeek.MONDAY))
        assertEquals(basdat.id, onMonday.timeNotes(agenda, now, classId = lab.id).clash?.event?.classId)
    }

    @Test
    fun `a weekly class clashes with the other classes of that day`() {
        val pbo = EventForm(
            kind = Kind.CLASS, title = "PBO", start = LocalTime.of(14, 0), end = LocalTime.of(15, 40), isWeekly = true,
            weekdays = setOf(DayOfWeek.WEDNESDAY, DayOfWeek.MONDAY),
        )
        assertEquals("Basis Data", pbo.timeNotes(agenda, now).clash?.event?.title)
        val wednesday = pbo.copy(weekdays = setOf(DayOfWeek.WEDNESDAY))
        assertNull(wednesday.timeNotes(agenda, now).clash)
        // In the holidays nothing is in the way any more.
        assertNull(pbo.timeNotes(agenda, now.plusMonths(6)).clash)
    }

    @Test
    fun `an entry that is over already is worth a line`() {
        val morning = event(LocalTime.of(8, 0), LocalTime.of(9, 0))
        assertTrue(morning.timeNotes(agenda, now).isOver)
        assertFalse(morning.copy(date = monday.plusDays(1)).timeNotes(agenda, now).isOver)
        assertFalse(EventForm().timeNotes(agenda, now).isOver)
    }

    @Test
    fun `an end before the start is on the next day`() {
        assertTrue(event(LocalTime.of(22, 0), LocalTime.of(1, 0)).timeNotes(agenda, now).endsNextDay)
    }

    // From when "Seterusnya" counts.

    @Test
    fun `the first day is that of the session, or the new weekday in the same week`() {
        val opened = agenda.formFor(agenda.events[1])
        assertEquals(LocalDate.of(2027, 1, 11), agenda.firstDayOf(opened, DayOfWeek.MONDAY))
        assertEquals(LocalDate.of(2027, 1, 13), agenda.firstDayOf(opened, DayOfWeek.WEDNESDAY))
    }

    @Test
    fun `it does not count before the class has begun`() {
        val wednesday = basdat.copy(weekday = DayOfWeek.WEDNESDAY, firstDay = LocalDate.of(2027, 1, 6))
        val late = Timetable(listOf(wednesday)).let { Agenda(it.agenda(emptyList()), it) }
        val opened = late.formFor(late.events.first())
        assertEquals(LocalDate.of(2027, 1, 11), late.firstDayOf(opened, DayOfWeek.MONDAY))
        // The same as what is saved.
        val saved = late.changing(late.events.first(), opened.withWeekly(true).copy(weekdays = setOf(DayOfWeek.MONDAY)))
        val after = checkNotNull(saved.timetable).after
        assertEquals(LocalDate.of(2027, 1, 11), after.agenda(emptyList()).first().date)
    }

    @Test
    fun `a session that was moved counts for the day in the timetable`() {
        val moved: Event = agenda.events[1].let { it.copy(date = LocalDate.of(2027, 1, 22), movedFrom = it.date) }
        val after = agenda.copy(events = agenda.events.map { if (it.id == moved.id) moved else it })
        assertEquals(moved.classDay, after.firstDayOf(after.formFor(moved), DayOfWeek.MONDAY))
    }

    @Test
    fun `the date picker counts in days of UTC`() {
        assertEquals(1_799_020_800_000, monday.toPicker())
        assertEquals(monday, dayFromPicker(monday.toPicker()))
    }
}
