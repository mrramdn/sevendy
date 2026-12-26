package io.github.mrramdn.sevendy.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The 4th of January 2027 is a Monday. */
class AgendaTest {

    private val basdat = WeeklyClass(
        id = 1, name = "Basis Data", weekday = DayOfWeek.TUESDAY, start = LocalTime.of(8, 0), place = "401", color = 0,
        firstDay = jan(4), lastDay = april(25),
    )
    private val table = Timetable(listOf(basdat))
    private val session = basdat.sessionOn(jan(12))
    private val agenda = Agenda(table.agenda(emptyList()), table)

    @Test
    fun `an entry is added once, and a class for every weekday`() {
        val meeting = EventForm(title = "Rapat", date = jan(6))
        assertEquals(listOf("Rapat"), agenda.adding(meeting, jan(5)).added.map { it.title })

        val pbo = EventForm(
            kind = Kind.CLASS, title = "PBO", start = LocalTime.of(13, 0), isWeekly = true,
            weekdays = setOf(DayOfWeek.MONDAY, DayOfWeek.THURSDAY),
        )
        val after = agenda.adding(pbo, jan(5)).timetable?.after?.classes.orEmpty()
        assertEquals(listOf(1L, 2L, 3L), after.map { it.id })
        // Two days of one course have the same colour, and the term is the one that is there already.
        assertEquals(listOf(0, 1, 1), after.map { it.color })
        assertEquals(april(25), after.last().lastDay)
    }

    @Test
    fun `a form with a mistake changes nothing`() {
        assertTrue(agenda.adding(EventForm(title = "Rapat"), jan(5)).isEmpty)
        assertTrue(agenda.adding(EventForm(title = "PBO", isWeekly = true), jan(5)).isEmpty)
        assertTrue(agenda.changing(session, session.toForm().copy(title = "")).isEmpty)
    }

    @Test
    fun `the form of a session changes this one time`() {
        val changes = agenda.changing(session, agenda.formFor(session).copy(place = "Lab 2"))
        assertEquals("Lab 2", changes.changed.single().after.place)
        assertEquals(session.id, changes.changed.single().after.id)
        assertNull(changes.timetable)
    }

    @Test
    fun `switched to every week it changes the class from this day on`() {
        val form = agenda.formFor(session).copy(place = "Lab 2", isWeekly = true)
        val classes = agenda.changing(session, form).timetable?.after?.classes.orEmpty()

        assertEquals(listOf("401", "Lab 2"), classes.map { it.place })
        assertEquals(listOf(jan(11), april(25)), classes.map { it.lastDay })
        assertEquals(listOf(0, 0), classes.map { it.color })
    }

    @Test
    fun `on another weekday the whole week changes`() {
        val form = agenda.formFor(session).copy(weekdays = setOf(DayOfWeek.MONDAY), isWeekly = true)
        val after = agenda.changing(session, form).timetable?.after ?: Timetable()

        val days = after.agenda(emptyList()).map { it.date }.take(3)
        assertEquals(listOf(jan(5), jan(11), jan(18)), days)
    }

    @Test
    fun `a change from an earlier day on also reaches the part of the class that comes later`() {
        val wednesday = basdat.copy(weekday = DayOfWeek.WEDNESDAY, firstDay = february(1))
        val agenda = agendaOf(table.changedTo(wednesday))
        val form = agenda.formFor(session).copy(place = "Lab 2", isWeekly = true)
        val classes = agenda.changing(session, form).timetable?.after?.classes.orEmpty()

        assertEquals(listOf("401", "Lab 2", "Lab 2"), classes.map { it.place })
        // What was not changed now stays different.
        assertEquals(listOf(DayOfWeek.TUESDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY), classes.map { it.weekday })
        assertEquals(listOf(jan(11), jan(31), april(25)), classes.map { it.lastDay })
    }

    @Test
    fun `no week is lost when a class that changed in this week goes to an earlier weekday`() {
        val once = agendaOf(table.changedTo(basdat.copy(place = "Lab 2", firstDay = jan(12))))
        val lab = checkNotNull(once.classOf(session))
        val form = once.formFor(lab.sessionOn(jan(12))).copy(weekdays = setOf(DayOfWeek.MONDAY), isWeekly = true)

        val changed = checkNotNull(once.changing(lab.sessionOn(jan(12)), form).timetable).after
        assertEquals(listOf(jan(5), jan(11), jan(18)), changed.agenda(emptyList()).map { it.date }.take(3))
        val corrected = checkNotNull(once.changingClass(lab, form, LocalDate.of(2027, 1, 4)).timetable).after
        assertEquals(listOf(jan(5), jan(11), jan(18)), corrected.agenda(emptyList()).map { it.date }.take(3))
    }

    @Test
    fun `a class that goes to another weekday twice leaves no day without a part of it`() {
        var agenda = agendaOf(table.changedTo(basdat.copy(place = "Lab 2", firstDay = jan(13))))
        for ((day, weekday) in listOf(jan(19) to DayOfWeek.MONDAY, jan(12) to DayOfWeek.SATURDAY)) {
            val session = agenda.events.single { it.date == day }
            val form = agenda.formFor(session).copy(weekdays = setOf(weekday), isWeekly = true)
            agenda = agendaOf(checkNotNull(agenda.changing(session, form).timetable).after)
        }

        // Such a day would be missing when the class goes to its weekday later.
        val parts = agenda.timetable.classes
        assertEquals(parts.dropLast(1).map { it.lastDay.plusDays(1) }, parts.drop(1).map { it.firstDay })
    }

    @Test
    fun `changes for good never lose or double a week`() {
        val random = Random(1)
        repeat(300) {
            var agenda = agendaOf(table)
            repeat(4) {
                val session = agenda.events.random(random)
                val form = agenda.formFor(session).copy(
                    place = listOf("401", "Lab 2").random(random), weekdays = setOf(DayOfWeek.entries.random(random)),
                    isWeekly = true,
                )
                agenda = agendaOf(agenda.changing(session, form).timetable?.after ?: agenda.timetable)
                assertEquals((0L until 16).map { jan(4).plusWeeks(it) }, agenda.events.map { it.date.monday() })
            }
        }
    }

    @Test
    fun `a session from after the end of its class is changed alone`() {
        val moved = basdat.sessionOn(april(20)).copy(date = april(15))
        val agenda = agendaOf(table.during(Term(jan(4), april(18))), moved)
        val changes = agenda.changing(moved, agenda.formFor(moved).copy(place = "Lab 2", isWeekly = true))

        assertEquals(listOf(Changed(moved, moved.copy(place = "Lab 2"))), changes.changed)
        assertEquals(emptyList<Event>(), changes.removed)
        assertNull(changes.timetable)
    }

    @Test
    fun `what happened to a session before goes when its class changes`() {
        val cancelled = session.copy(state = State.CANCELLED)
        val agenda = Agenda(table.agenda(listOf(cancelled)), table)
        val form = agenda.formFor(cancelled).copy(place = "Lab 2", isWeekly = true)
        assertEquals(listOf(cancelled), agenda.changing(cancelled, form).removed)
    }

    @Test
    fun `a correction counts from the first day`() {
        val changes = agenda.changingClass(basdat, basdat.toForm().copy(place = "402"), LocalDate.of(2027, 1, 4))
        assertEquals(listOf(basdat.copy(place = "402")), changes.timetable?.after?.classes)
        assertTrue(agenda.changingClass(basdat, basdat.toForm(), LocalDate.of(2027, 1, 4)).isEmpty)
    }

    @Test
    fun `what belongs to a course goes along when it gets another name`() {
        val quiz = Event(1, "Kuis 1", Kind.EXAM, "Basis Data", jan(6), LocalTime.of(9, 0))
        val task = Event(2, "Tugas basdat", Kind.DEADLINE, date = jan(7))
        val other = Event(3, "Tugas PBO", Kind.DEADLINE, "PBO", jan(7))
        val agenda = agendaOf(table, quiz, task, other)
        val form = basdat.toForm().copy(title = "Database")

        val changes = agenda.changingClass(basdat, form, jan(4))
        val renamed = listOf(Renamed("Basis Data", "Database"))
        assertEquals(renamed, changes.renamed)
        assertEquals(
            listOf(Changed(quiz, quiz.copy(course = "Database")), Changed(task, task.copy(course = "Database"))),
            changes.changed,
        )
        // The same when it is called so from one of its sessions on.
        val session = agenda.events.first { it.classId == basdat.id }
        val fromNowOn = agenda.formFor(session).copy(title = "Database", isWeekly = true)
        assertEquals(renamed, agenda.changing(session, fromNowOn).renamed)

        // Also when the new name has the old one in it, but not while another class still has that.
        val longer = agenda.changingClass(basdat, form.copy(title = "Basis Data Lanjut"), jan(4))
        assertEquals(listOf(quiz, task), longer.changed.map { it.before })
        val twice = agendaOf(table + basdat.copy(weekday = DayOfWeek.THURSDAY), quiz)
        val onlyOne = twice.changingClass(basdat, form, jan(4))
        assertEquals(emptyList<Renamed>(), onlyOne.renamed)
        assertEquals(emptyList<Changed>(), onlyOne.changed)
        val inOtherRoom = agenda.changingClass(basdat, basdat.toForm().copy(place = "402"), jan(4))
        assertEquals(emptyList<Renamed>(), inOtherRoom.renamed)
    }

    @Test
    fun `it goes along as well when the name is changed on the sheet of a message`() {
        val quiz = Event(1, "Kuis 1", Kind.EXAM, "Basis Data", jan(6), LocalTime.of(9, 0))
        val world = World(table, listOf(quiz))
        val room = change("basdat", SaidDate(relative = Relative.NEXT_WEEK), place = "Lab 2", weekly = true)
        val sheet = world.sheet("mulai minggu depan basdat di Lab 2", room)
        assertEquals(emptyList<Renamed>(), sheet.changes().renamed)

        val changes = sheet.edited { copy(title = "Database") }.changes()
        assertEquals(listOf(Renamed("Basis Data", "Database")), changes.renamed)
        world.save(changes)
        assertEquals("Database", world.saved.single { it.title == "Kuis 1" }.course)
    }

    @Test
    fun `a new name on the sheet holds for all that the message says about the course`() {
        val report = Event(1, "Laporan 3", Kind.DEADLINE, "Basis Data", jan(8))
        val world = World(table, listOf(report))
        val room = change("basdat", SaidDate(relative = Relative.NEXT_WEEK), place = "Lab 2", weekly = true)
        val later = FoundItem(
            action = Action.CHANGE, kind = Kind.DEADLINE, title = "Laporan 3", course = "basdat",
            date = on(SaidWeekday.MONDAY, Relative.NEXT_WEEK), oldDate = on(SaidWeekday.FRIDAY),
        )
        // In the holidays before the first class, so that nothing is left with the old name.
        val before = LocalDate.of(2026, 12, 30).atTime(9, 0)
        val sheet = world.sheet("mulai minggu depan basdat di Lab 2", room, now = before)
        world.save(sheet.edited { copy(title = "Database") }.changes())
        assertEquals("Database", world.saved.single { it.title == "Laporan 3" }.course)

        val other = World(table, listOf(report))
        val both = other.sheet("mulai minggu depan basdat di Lab 2, laporan 3 basdat diundur Senin", room, later)
        val named = both.edit(0, checkNotNull(both.rows[0].toForm()).copy(title = "Database"))
        other.save(named.changes())
        val saved = other.saved.single { it.title == "Laporan 3" }
        assertEquals("Database" to jan(11), saved.course to saved.date)
    }

    @Test
    fun `another term is a correction in the first weeks, and later one that comes after it`() {
        val agenda = agendaOf(table)
        val next = Term(LocalDate.of(2027, 8, 30), LocalDate.of(2027, 12, 19))
        val moved = checkNotNull(agenda.during(next, jan(17)).timetable).after
        assertEquals(table.classes.map { it.id to next.firstDay }, moved.classes.map { it.id to it.firstDay })

        // What was missed stays with the old classes.
        val missed = agenda.events.first { it.classId == basdat.id }.copy(state = State.MISSED)
        val changes = agendaOf(table, missed).during(next, LocalDate.of(2027, 5, 3))
        assertEquals(emptyList<Event>(), changes.removed)
        val after = checkNotNull(changes.timetable).after
        assertEquals(table.classes, after.classes.take(table.classes.size))
        val new = after.classes.drop(table.classes.size)
        assertEquals(table.classes.map { it.name to it.color }, new.map { it.name to it.color })
        assertEquals(setOf(next), new.map { Term(it.firstDay, it.lastDay) }.toSet())
        assertEquals(next, after.term)

        // Two weeks more are the same term, and that can be said when it is over too.
        val longer = agendaOf(table, missed).during(Term(jan(4), LocalDate.of(2027, 5, 9)), april(26))
        assertEquals(emptyList<Event>(), longer.removed)
        assertEquals(table.classes.map { it.id }, checkNotNull(longer.timetable).after.classes.map { it.id })
    }

    @Test
    fun `another kind for the first part of a class leaves the part after it`() {
        val agenda = agendaOf(table.changedTo(basdat.copy(place = "Lab 2", firstDay = jan(12))))
        val first = agenda.timetable.classes.first()
        val form = first.toForm().copy(kind = Kind.OTHER)
        val after = checkNotNull(agenda.changingClass(first, form, jan(4)).timetable).after

        assertEquals(listOf("401", "Lab 2"), after.classes.map { it.place })
        // It is no lecture any more, so it goes on after the term.
        assertEquals(LocalDate.of(2028, 1, 4), after.classes.last().lastDay)
    }

    @Test
    fun `an own weekly event that becomes a lecture gets a colour`() {
        val futsal = basdat.copy(id = 2, name = "Futsal", kind = Kind.OTHER, color = null)
        val agenda = agendaOf(table + futsal)
        val session = agenda.events.first { it.classId == 2L }
        val once = agenda.formFor(session).copy(kind = Kind.CLASS, isWeekly = true)
        val corrected = futsal.toForm().copy(kind = Kind.CLASS)

        for (changes in listOf(agenda.changing(session, once), agenda.changingClass(futsal, corrected, jan(4)))) {
            assertEquals(listOf(0, 1), checkNotNull(changes.timetable).after.classes.map { it.color })
        }
    }

    @Test
    fun `a corrected hour also counts for a session that only has another room`() {
        val lab = session.copy(place = "Lab 2")
        val form = basdat.toForm().copy(start = LocalTime.of(10, 0))
        val changes = agendaOf(table, lab).changingClass(basdat, form, LocalDate.of(2027, 1, 4))
        assertEquals(listOf(Changed(lab, lab.copy(start = LocalTime.of(10, 0)))), changes.changed)
    }

    @Test
    fun `a class for which the term has no day left begins a new one`() {
        val monday = EventForm(
            kind = Kind.CLASS, title = "PBO", start = LocalTime.of(13, 0), isWeekly = true,
            weekdays = setOf(DayOfWeek.MONDAY, DayOfWeek.SATURDAY),
        )
        fun lastDays(form: EventForm) =
            agenda.adding(form, april(23)).timetable?.after?.classes.orEmpty().drop(1).map { it.lastDay }

        val nextTerm = Term.from(april(23)).lastDay
        assertEquals(listOf(nextTerm, nextTerm), lastDays(monday))
        assertEquals(listOf(april(25)), lastDays(monday.copy(weekdays = setOf(DayOfWeek.SATURDAY))))
    }

    @Test
    fun `cancelled, and as usual again`() {
        val cancelled = agenda.cancelling(session).changed.single().after
        assertEquals(State.CANCELLED, cancelled.state)
        val later = Agenda(table.agenda(listOf(cancelled)), table)
        assertEquals(listOf(cancelled), later.deleting(cancelled).removed)
    }

    @Test
    fun `the class of a session is the part of it that holds on that day`() {
        val lab = basdat.copy(place = "Lab 2", firstDay = jan(12))
        val changed = table.changedTo(lab)
        val agenda = Agenda(changed.agenda(emptyList()), changed)
        assertEquals("401", agenda.classOf(basdat.sessionOn(jan(5)))?.place)
        assertEquals("Lab 2", agenda.classOf(session)?.place)
        assertNull(agenda.classOf(Event(id = 3, title = "Rapat", date = jan(5))))
    }

    private fun agendaOf(table: Timetable, vararg saved: Event) = Agenda(table.agenda(saved.toList()), table)

    private fun jan(day: Int): LocalDate = LocalDate.of(2027, 1, day)
    private fun february(day: Int): LocalDate = LocalDate.of(2027, 2, day)
    private fun april(day: Int): LocalDate = LocalDate.of(2027, 4, day)
}
