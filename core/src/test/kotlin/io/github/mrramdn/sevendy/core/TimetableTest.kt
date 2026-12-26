package io.github.mrramdn.sevendy.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The weekly classes and what messages do to them. The 4th of January 2027 is a Monday. */
class TimetableTest {

    private val now = jan(4).atTime(10, 0)
    private val basdat = weekly(1, "Basis Data", DayOfWeek.TUESDAY, "08:00", "09:40", "Ruang 401")
    private val jarkom = weekly(2, "Jaringan Komputer", DayOfWeek.TUESDAY, "13:00", "14:40", "Ruang 305")
    private val lab = weekly(3, "Praktikum Jarkom", DayOfWeek.THURSDAY, "13:00", "15:00", "Lab 3B")
    private val pbo = weekly(4, "PBO", DayOfWeek.FRIDAY, "13:00", "14:40", "Ruang 201")
    private val table = Timetable(listOf(basdat, jarkom, lab, pbo))

    // The sessions.

    @Test
    fun `a class has a session on every day of it, from the first day to the last`() {
        val days = Timetable(listOf(basdat.copy(lastDay = jan(19)))).agenda(emptyList()).map { it.date }

        assertEquals(listOf(jan(5), jan(12), jan(19)), days)
    }

    @Test
    fun `a session has its own number, from which class and day can be told`() {
        val session = basdat.sessionOn(jan(5))

        assertEquals(1L, session.classId)
        assertEquals(jan(5), session.classDay)
        assertEquals(session, table.sessionOf(session))
        val numbers = table.agenda(emptyList()).map { it.id }
        assertEquals(numbers.size, numbers.distinct().size)
    }

    @Test
    fun `an ordinary entry is no session`() {
        val entry = Event(id = 7, title = "Rapat", date = jan(5))

        assertNull(entry.classId)
        assertNull(entry.classDay)
        assertFalse(table.isRegular(entry))
    }

    @Test
    fun `a session that is in the store stands in for the regular one`() {
        val cancelled = basdat.sessionOn(jan(5)).copy(state = State.CANCELLED)
        val agenda = table.agenda(listOf(cancelled))

        assertEquals(listOf(cancelled), agenda.filter { it.classId == 1L && it.date == jan(5) })
        assertEquals(table.agenda(emptyList()).size, agenda.size)
        assertFalse(table.isRegular(cancelled))
        assertTrue(table.isRegular(basdat.sessionOn(jan(12))))
    }

    @Test
    fun `in a break there are no classes`() {
        val exams = table.copy(breaks = listOf(Break(jan(11), jan(22))))
        val days = exams.agenda(emptyList()).filter { it.classId == 1L }.map { it.date }.take(2)

        assertEquals(listOf(jan(5), jan(26)), days)
        assertNull(exams.sessionOf(basdat.sessionOn(jan(12))))
    }

    @Test
    fun `a class goes on over the turn of the year`() {
        val friday = basdat.copy(
            weekday = DayOfWeek.FRIDAY, firstDay = LocalDate.of(2027, 12, 20), lastDay = LocalDate.of(2028, 1, 14),
        )
        val sessions = Timetable(listOf(friday)).agenda(emptyList())

        val days = listOf("2027-12-24", "2027-12-31", "2028-01-07", "2028-01-14")
        assertEquals(days, sessions.map { it.date.toString() })
        assertEquals(sessions.map { it.date }, sessions.map { it.classDay })
    }

    @Test
    fun `a weekly event that is added on 29 February goes on for a year`() {
        val leapDay = LocalDate.of(2028, 2, 29)
        val form = EventForm(
            title = "Latihan futsal", start = LocalTime.of(19, 0), isWeekly = true, weekdays = setOf(DayOfWeek.TUESDAY),
        )
        val after = checkNotNull(Agenda().adding(form, leapDay).timetable).after
        val days = after.agenda(emptyList()).map { it.date }

        assertEquals(leapDay to LocalDate.of(2029, 2, 27), days.first() to days.last())
    }

    @Test
    fun `a term of one day has only that day, and a longer term gives the other weeks back`() {
        val table = Timetable(listOf(basdat))
        val oneDay = table.during(Term(jan(5), jan(5)))
        assertEquals(listOf(jan(5)), oneDay.agenda(emptyList()).map { it.date })

        // A Monday, on which the class is not held.
        val none = table.during(Term(jan(4), jan(4)))
        assertEquals(emptyList<Event>(), none.agenda(emptyList()))
        assertEquals(table, none.during(Term(jan(4), april(25))))
    }

    @Test
    fun `a break over the whole term leaves no class, and a class that is added then gets a new term`() {
        val allOff = table.copy(breaks = listOf(Break(jan(4), april(25))))

        assertEquals(emptyList<Event>(), allOff.agenda(emptyList()))
        assertEquals(Term.from(jan(20)), allOff.termFrom(jan(20), listOf(DayOfWeek.TUESDAY)))
    }

    // Changing the timetable by hand.

    @Test
    fun `a new class gets the next number and a colour that nobody has`() {
        val both = Timetable() + basdat + jarkom

        assertEquals(listOf(1L, 2L), both.classes.map { it.id })
        assertEquals(listOf(0, 1), both.classes.map { it.color })
    }

    @Test
    fun `lecture and lab of one course have the same colour`() {
        val classes = (Timetable() + jarkom + basdat + lab).classes

        assertEquals(classes[0].color, classes[2].color)
    }

    @Test
    fun `with more courses than colours the least used one comes back`() {
        val many = (1..COURSE_COLORS + 1).fold(Timetable()) { table, n -> table + basdat.copy(name = "Matkul$n") }

        assertEquals((0 until COURSE_COLORS).toList() + 0, many.classes.map { it.color })
    }

    @Test
    fun `an entry has the colour of its course`() {
        val table = Timetable() + basdat + jarkom
        fun colorOf(title: String, course: String) =
            table.colorOf(Event(id = 7, title = title, course = course, date = jan(5)))

        assertEquals(1, colorOf("Laporan praktikum", "Jarkom"))
        assertEquals(1, colorOf("Kuis Jarkom", ""))
        assertNull(colorOf("Rapat himpunan", ""))
        assertEquals(colorOf("Kuis 1", "Statistika"), colorOf("Kuis 2", "statistika"))
    }

    @Test
    fun `a class that changes for good keeps what was before`() {
        val moved = table.changedTo(basdat.copy(weekday = DayOfWeek.WEDNESDAY, firstDay = jan(11)))

        val days = moved.agenda(emptyList()).filter { it.classId == 1L }.map { it.date }.take(3)
        assertEquals(listOf(jan(5), jan(13), jan(20)), days)
    }

    @Test
    fun `two edits on the same day leave nothing in between`() {
        val once = table.changedTo(basdat.copy(place = "A", firstDay = jan(12)))
        val twice = once.changedTo(basdat.copy(place = "B", firstDay = jan(12)))

        assertEquals(listOf("Ruang 401", "B"), twice.classes.filter { it.id == 1L }.map { it.place })
    }

    @Test
    fun `a class that is deleted takes its changed sessions along`() {
        val cancelled = basdat.sessionOn(jan(5)).copy(state = State.CANCELLED)
        val agenda = table.agenda(listOf(cancelled))

        assertEquals(listOf(cancelled), table.leftOver(agenda, table.without(1)))
        assertEquals(emptyList<Event>(), table.leftOver(agenda, table))
        assertEquals(emptyList<Event>(), table.leftOver(agenda, table.changedTo(basdat.copy(lastDay = jan(20)))))
    }

    @Test
    fun `a break hides the changed sessions in it until it is deleted, but not one that was moved out of it`() {
        val inside = basdat.sessionOn(jan(12)).copy(state = State.CANCELLED)
        val movedOut = jarkom.sessionOn(jan(12)).copy(date = jan(28))
        val movedIn = pbo.sessionOn(jan(29)).copy(date = jan(13))
        val saved = listOf(inside, movedOut, movedIn)
        val exams = table.copy(breaks = listOf(Break(jan(11), jan(22))))

        assertEquals(emptyList<Event>(), table.leftOver(table.agenda(saved), exams))
        val during = exams.agenda(saved)
        assertFalse(inside in during)
        assertTrue(during.containsAll(listOf(movedOut, movedIn)))
        assertTrue(inside in exams.copy(breaks = emptyList()).agenda(saved))
    }

    @Test
    fun `a training of your own goes on in a break and after the term`() {
        val form = EventForm(
            title = "Latihan futsal", start = LocalTime.of(19, 0), isWeekly = true, weekdays = setOf(DayOfWeek.FRIDAY),
        )
        val exams = table.copy(breaks = listOf(Break(jan(11), jan(22))))
        val after = checkNotNull(Agenda(emptyList(), exams).adding(form, jan(6)).timetable).after
        val days = after.agenda(emptyList()).filter { it.title == "Latihan futsal" }.map { it.date }

        assertEquals(listOf(jan(8), jan(15), jan(22)), days.take(3))
        assertEquals(LocalDate.of(2027, 12, 31), days.last())
        // It says nothing about the term, and another term says nothing about it.
        assertEquals(exams.term, after.term)
        assertEquals(after.classes.last(), after.until(jan(18)).classes.last())
        assertEquals(after.classes.last(), after.during(Term(jan(4), feb(28))).classes.last())
        assertNull(after.without(1).without(2).without(3).without(4).term)
    }

    @Test
    fun `another term moves the classes that follow it`() {
        val late = pbo.copy(firstDay = jan(18))
        val table = Timetable(listOf(basdat, late)).during(Term(jan(6), april(30)))

        assertEquals(listOf(jan(6), jan(18)), table.classes.map { it.firstDay })
        assertEquals(listOf(april(30), april(30)), table.classes.map { it.lastDay })
    }

    @Test
    fun `another term cuts off or leaves out the parts of a class that changed for good`() {
        val changed = table.changedTo(basdat.copy(place = "A", firstDay = jan(12)))
        fun parts(from: LocalDate, to: LocalDate) = changed.during(Term(from, to)).classes.filter { it.id == 1L }
            .map { Triple(it.place, it.firstDay, it.lastDay) }

        assertEquals(listOf(Triple("A", jan(12), april(25))), parts(jan(12), april(25)))
        assertEquals(listOf(Triple("A", jan(18), april(25))), parts(jan(18), april(25)))
        // What comes after the term waits there, for a longer one.
        val short = listOf(Triple("Ruang 401", jan(4), jan(8)), Triple("A", jan(12), jan(8)))
        assertEquals(short, parts(jan(4), jan(8)))
    }

    @Test
    fun `no class is held outside the term that was set`() {
        val term = Term(LocalDate.of(2027, 2, 8), LocalDate.of(2027, 5, 30))
        val addedLater = Timetable(listOf(basdat, jarkom.copy(firstDay = jan(5)))).during(term)
        assertEquals(term, addedLater.term)
        assertEquals(listOf(term.firstDay, term.firstDay), addedLater.classes.map { it.firstDay })

        val split = Timetable(listOf(basdat)).changedTo(basdat.copy(place = "Lab 2", color = 0, firstDay = jan(11)))
        val renewed = split.during(Term(LocalDate.of(2027, 9, 6), LocalDate.of(2027, 12, 26)))
        val next = basdat.copy(
            place = "Lab 2", color = 0, firstDay = LocalDate.of(2027, 9, 6), lastDay = LocalDate.of(2027, 12, 26),
        )
        assertEquals(listOf(next), renewed.classes)

        val march = LocalDate.of(2027, 3, 18)
        val shorter = Timetable(listOf(basdat)).changedTo(basdat.copy(place = "Lab 2", firstDay = march))
            .during(Term(jan(4), LocalDate.of(2027, 2, 28)))
        val rooms = shorter.agenda(emptyList()).map { it.place }
        assertEquals(List(8) { "Ruang 401" }, rooms)
    }

    @Test
    fun `a class that is wholly outside the term has no sessions, but is not deleted`() {
        val late = pbo.copy(firstDay = jan(18))
        val table = Timetable(listOf(basdat, late))
        val short = table.during(Term(jan(4), jan(15)))

        assertEquals(listOf(jan(5), jan(12)), short.agenda(emptyList()).map { it.date })
        assertEquals(table, short.during(Term(jan(4), april(25))))
        val renamed = short.corrected(short.classes.last().copy(name = "PBO A"))
        assertEquals(listOf("Basis Data", "PBO A"), renamed.classes.map { it.name })
    }

    @Test
    fun `a longer term goes on with the class as it was changed last`() {
        val basdat = this.basdat.copy(color = 0)
        val lab = basdat.copy(place = "Lab 2", firstDay = april(26))
        val longer = Timetable(listOf(basdat)).changedTo(lab).during(Term(jan(4), LocalDate.of(2027, 5, 30)))

        assertEquals(listOf(basdat, lab.copy(lastDay = LocalDate.of(2027, 5, 30))), longer.classes)
    }

    @Test
    fun `a longer term gives back what a shorter one took away`() {
        val random = Random(1)
        repeat(300) {
            var changed = Timetable(listOf(basdat, pbo.copy(firstDay = jan(4 + random.nextInt(28)))))
            repeat(3) {
                val day = jan(4).plusDays(random.nextLong(111))
                val old = checkNotNull(changed.classOn(listOf(basdat, pbo).random(random).id, day))
                val new = old.copy(place = "R${random.nextInt(9)}", firstDay = maxOf(day, old.firstDay))
                changed = changed.changedTo(new)
            }
            val saved = changed.copy(classes = changed.classes.sortedWith(compareBy({ it.id }, { it.firstDay })))
            val short = saved.during(Term(jan(4), jan(4).plusDays(random.nextLong(111))))

            assertEquals(saved, short.during(checkNotNull(saved.term)))
            val sessions = saved.agenda(emptyList()).filter { it.date <= checkNotNull(short.term).lastDay }
            assertEquals(sessions, short.agenda(emptyList()))
            val other = short.during(Term(jan(4).plusDays(random.nextLong(200)), LocalDate.of(2027, 12, 1)))
            assertEquals(setOf(basdat.id, pbo.id), other.classes.map { it.id }.toSet())
            assertEquals(other.classes.size, other.classes.distinctBy { it.id to it.firstDay }.size)
        }
    }

    @Test
    fun `a session that lost its place already stays when something else changes`() {
        val changed = table.changedTo(basdat.copy(weekday = DayOfWeek.WEDNESDAY, firstDay = jan(11)))
        // It was moved by the same message that moved its class.
        val moved = basdat.sessionOn(jan(12)).copy(date = jan(14))
        val agenda = changed.agenda(listOf(moved))

        assertEquals(emptyList<Event>(), changed.leftOver(agenda, changed + pbo.copy(name = "Kalkulus")))
        assertEquals(listOf(moved), changed.leftOver(agenda, changed.without(basdat.id)))
    }

    @Test
    fun `a class has one colour, also what it was before a change`() {
        val table = Timetable() + basdat
        val color = checkNotNull(table.classes.single().color) + 1
        val changed = table.changedTo(table.classes.single().copy(color = color, firstDay = jan(18)))
        assertEquals(listOf(color, color), changed.classes.map { it.color })
    }

    @Test
    fun `a session that was moved to a day inside a shorter term stays`() {
        val moved = basdat.sessionOn(april(20)).copy(date = april(15))
        val notMoved = basdat.sessionOn(april(20)).copy(place = "Lab 2")
        val movedLater = basdat.sessionOn(april(20)).copy(date = april(22))
        val after = table.during(Term(jan(4), april(18)))

        assertEquals(emptyList<Event>(), table.leftOver(table.agenda(listOf(moved)), after))
        assertEquals(listOf(notMoved), table.leftOver(table.agenda(listOf(notMoved)), after))
        assertEquals(listOf(movedLater), table.leftOver(table.agenda(listOf(movedLater)), after))
        assertEquals(listOf(moved), table.leftOver(table.agenda(listOf(moved)), after.without(1)))
    }

    @Test
    fun `a class that was added before the term begins with it`() {
        // Written down on two days in the holidays, and only then the first day of the term.
        val table = Timetable(listOf(basdat, pbo.copy(firstDay = jan(5))))
        val new = Term(jan(11), basdat.lastDay)
        val after = table.during(new)
        assertEquals(new, after.term)
        assertEquals(listOf(jan(11), jan(11)), after.classes.map { it.firstDay })
    }

    @Test
    fun `a part of a class that is outside the term goes, but never the whole class`() {
        val table = Timetable(listOf(basdat, pbo.copy(firstDay = jan(25))))
            .changedTo(basdat.copy(place = "Ruang 512", firstDay = jan(18)))
        val late = table.during(Term(jan(20), basdat.lastDay))
        assertEquals("Ruang 512", late.classes.single { it.id == basdat.id }.place)
        val short = table.during(Term(jan(4), jan(22)))
        assertEquals(pbo.copy(firstDay = jan(25), lastDay = jan(22)), short.classes.single { it.id == pbo.id })
        assertEquals(2, short.classes.count { it.id == basdat.id })
    }

    @Test
    fun `the same period again changes nothing`() {
        val table = Timetable(listOf(basdat, pbo)).changedTo(basdat.copy(place = "Ruang 512", firstDay = jan(18)))
        val saved = table.copy(classes = table.classes.sortedWith(compareBy({ it.id }, { it.firstDay })))
        assertEquals(saved, saved.during(checkNotNull(saved.term)))
    }

    @Test
    fun `classes of an earlier term do not count for a new one`() {
        val august = LocalDate.of(2027, 8, 20)
        val old = Timetable(listOf(basdat, pbo))
        val begun = old.termFrom(august)
        val table = old + pbo.copy(name = "Kalkulus", firstDay = begun.firstDay, lastDay = begun.lastDay)
        assertEquals(begun, table.term)

        val picked = Term(LocalDate.of(2027, 8, 30), LocalDate.of(2027, 12, 19))
        val after = table.during(picked)
        assertEquals(picked, after.term)
        assertEquals(old.classes.toSet(), after.classes.filter { it.name != "Kalkulus" }.toSet())
    }

    @Test
    fun `in the next term every class begins again as it was at the end`() {
        val table = Timetable(listOf(basdat, pbo.copy(firstDay = jan(12))))
            .changedTo(basdat.copy(place = "Ruang 512", firstDay = jan(18)))
        val next = Term(LocalDate.of(2027, 8, 30), LocalDate.of(2027, 12, 19))
        val after = table.during(next)

        assertEquals(2, after.classes.size)
        assertEquals(setOf(next.firstDay), after.classes.map { it.firstDay }.toSet())
        assertEquals("Ruang 512", after.classes.single { it.id == basdat.id }.place)
        assertEquals(next, after.term)
        // Not one session in the holidays between the two.
        assertTrue(after.agenda(emptyList()).all { it.date >= next.firstDay })
    }

    @Test
    fun `a class that is added belongs to the whole term, or to a new one`() {
        assertEquals(Term(jan(4), april(25)), table.termFrom(jan(20)))
        assertEquals(Term(jan(4), april(25)), table.termFrom(jan(1)))
        assertEquals(LocalDate.of(2027, 9, 6), table.termFrom(LocalDate.of(2027, 9, 6)).firstDay)
        assertEquals(Term(jan(4), april(25)), Timetable().termFrom(jan(4)))
    }

    @Test
    fun `a change for good from the day before an earlier change is not lost`() {
        val room = table.changedTo(basdat.copy(place = "Lab 2", firstDay = jan(12)))
        // From Sunday the 10th up to the change of the room there is no Tuesday.
        val before = checkNotNull(room.classOn(1, jan(10)))
        val hour = room.changedTo(before.copy(start = LocalTime.of(10, 0), firstDay = jan(10)))

        val sessions = hour.agenda(emptyList()).filter { it.classId == 1L }.take(2)
        assertEquals(listOf("08:00", "10:00"), sessions.map { it.start.toString() })
        assertEquals(listOf("Ruang 401", "Lab 2"), sessions.map { it.place })
    }

    @Test
    fun `what waits after a shorter term is not forgotten when the class changes`() {
        val changed = table.changedTo(basdat.copy(place = "Lab 2", firstDay = jan(19)))
            .changedTo(basdat.copy(place = "Aula", firstDay = jan(26)))
        val short = changed.during(Term(jan(4), jan(15)))
        val before = checkNotNull(short.classOn(1, jan(12)))
        val hour = short.changedTo(before.copy(start = LocalTime.of(10, 0), firstDay = jan(12)))

        val sessions = hour.during(Term(jan(4), april(25))).agenda(emptyList()).filter { it.classId == 1L }
        assertEquals(listOf("Ruang 401", "Ruang 401", "Lab 2", "Aula"), sessions.map { it.place }.take(4))
    }

    // What messages do to one session.

    @Test
    fun `a message moves one session and leaves the other weeks`() {
        val world = World(table)
        val item = change("basdat", on(SaidWeekday.FRIDAY), tomorrow, "13:00")
        val sheet = world.sheet("kelas basdat besok pindah ke Jumat jam 1", item)
        val row = sheet.rows.single() as Row.Moved

        assertEquals(jan(8), row.after.date)
        assertEquals(LocalTime.of(14, 40), row.after.end)
        assertEquals("PBO", row.clash?.event?.title)

        world.save(sheet)
        assertEquals(1, world.saved.size)
        assertEquals(listOf("Jaringan Komputer"), world.on(jan(5)).map { it.title })
        assertEquals(setOf("PBO", "Basis Data"), world.on(jan(8)).map { it.title }.toSet())
        assertEquals(setOf("Basis Data", "Jaringan Komputer"), world.on(jan(12)).map { it.title }.toSet())
    }

    @Test
    fun `the same news from another group is known`() {
        val world = World(table)
        val item = change("basdat", on(SaidWeekday.FRIDAY), tomorrow, "13:00")
        world.save(world.sheet("kelas basdat besok pindah ke Jumat jam 1", item))

        assertTrue(world.sheet("Info: basdat besok jadi Jumat 13.00", item).rows.single() is Row.Known)
    }

    @Test
    fun `undo is taking the row away`() {
        val world = World(table)
        world.save(world.sheet("besok ga ada kelas basdat", cancel("basdat", tomorrow)))
        assertEquals(State.CANCELLED, world.on(jan(5)).first().state)

        world.saved = emptyList()
        assertTrue(world.on(jan(5)).all { table.isRegular(it) })
    }

    @Test
    fun `cancelled, and back again`() {
        val world = World(table)
        world.save(world.sheet("besok ga ada kelas jarkom", cancel("jarkom", tomorrow)))
        assertTrue(world.on(jan(12)).all { it.state == State.ACTIVE })

        val back = FoundItem(kind = Kind.CLASS, title = "Kelas jarkom", course = "jarkom", date = tomorrow)
        val sheet = world.sheet("jarkom besok jadi ada ya", back)
        assertEquals("tidak jadi batal", SheetWording.additions(sheet.rows.single() as Row.Completed))
        world.save(sheet)
        assertTrue(world.saved.isEmpty())
        assertTrue(world.agenda.all { it.state == State.ACTIVE })
    }

    @Test
    fun `without a day it is about the next session, not about every week`() {
        val sheet = World(table).sheet("kelas basdat jadi di Lab 2", change("basdat", place = "Lab 2"))

        assertEquals(jan(5), (sheet.rows.single() as Row.Moved).before.date)
    }

    @Test
    fun `a day in the wrong field never leads to the class of another day`() {
        val nextTuesday = on(SaidWeekday.TUESDAY, Relative.NEXT_WEEK)
        val off = cancel("basdat", SaidDate()).copy(date = nextTuesday, startTime = "08:00")
        val row = World(table).sheet("basdat selasa minggu depan jam 8 kosong", off).rows.single() as Row.Cancelled
        assertEquals(jan(12), row.changed.single().before.date)

        val twice = change("basdat", nextTuesday, nextTuesday, "10:00")
        val moved = World(table).sheet("basdat selasa minggu depan jam 10", twice).rows.single() as Row.Moved
        assertEquals(jan(12), moved.before.date)
        assertEquals(jan(12).atTime(10, 0), moved.after.date.atTime(moved.after.start))
        // "Selasa depan" twice is no move from the one Tuesday to the other.
        val quiz = Event(9, "Kuis Basis Data", Kind.EXAM, "Basis Data", jan(12), LocalTime.of(10, 0))
        val next = on(SaidWeekday.TUESDAY, Relative.NEXT)
        val later = change("basdat", next, next, "13:00").copy(title = "Kuis basdat", kind = Kind.EXAM)
        val sheet = World(table, listOf(quiz)).sheet("kuis basdat selasa depan jam 1", later)
        assertEquals(jan(12), (sheet.rows.single() as Row.Moved).after.date)
        // A class that is over is not meant when its day stays.
        val again = change("basdat", on(SaidWeekday.TUESDAY), on(SaidWeekday.TUESDAY), "10:00")
        val wednesday = World(table, now = jan(6).atTime(9, 0)).sheet("basdat selasa jadi selasa jam 10", again)
        assertEquals(jan(12), (wednesday.rows.single() as Row.Moved).after.date)
    }

    @Test
    fun `a new day on which the class is held already can be the day that it has`() {
        val item = change("basdat", on(SaidWeekday.TUESDAY, Relative.NEXT_WEEK), start = "10:00")
        val sheet = World(table).sheet("basdat selasa minggu depan jam 10", item)
        val asked = sheet.rows.single() as Row.WhichEntry
        assertEquals(listOf(jan(5), jan(12)), asked.entries.map { it.date })

        val picked = sheet.pickEntries(0, setOf(sessionId(basdat.id, jan(12)))).rows.single() as Row.Moved
        assertEquals(jan(12).atTime(8, 0) to jan(12).atTime(10, 0), picked.before.at() to picked.after.at())
        // Every week it is only the day of the week.
        val good = World(table).sheet("mulai selasa minggu depan basdat jam 10", item.copy(weekly = true))
        assertEquals(jan(12), (good.rows.single() as Row.ClassChanged).after.firstDay.plusDays(1))
    }

    @Test
    fun `a new day in a week that has its own class can be about that one`() {
        val item = change("basdat", on(SaidWeekday.THURSDAY, Relative.NEXT_WEEK), start = "10:00")
        val sheet = World(table).sheet("Minggu depan basdat hari Kamis jam 10", item)
        assertEquals(listOf(jan(5), jan(12)), (sheet.rows.single() as Row.WhichEntry).entries.map { it.date })

        // In the week of the next class there is no other one.
        val thisWeek = item.copy(date = on(SaidWeekday.THURSDAY, Relative.THIS_WEEK))
        val moved = World(table).sheet("Minggu ini basdat hari Kamis jam 10", thisWeek).rows.single() as Row.Moved
        assertEquals(jan(5) to jan(7), moved.before.date to moved.after.date)
    }

    private fun Event.at(): LocalDateTime = date.atTime(start)

    @Test
    fun `lecture and lab are kept apart`() {
        val thisWeek = SaidDate(relative = Relative.THIS_WEEK)
        val world = World(table)
        val labIsOff = world.sheet("praktikum jarkom minggu ini kosong", cancel("jarkom", thisWeek, "Praktikum jarkom"))
        val classIsOff = world.sheet("kelas jarkom minggu ini kosong", cancel("jarkom", thisWeek))

        assertEquals(3L, (labIsOff.rows.single() as Row.Cancelled).changed.single().before.classId)
        assertEquals(2L, (classIsOff.rows.single() as Row.Cancelled).changed.single().before.classId)
    }

    @Test
    fun `moved twice it is still one entry, and the old day stays empty`() {
        val world = World(table)
        val friday = change("basdat", on(SaidWeekday.FRIDAY), tomorrow, "09:00")
        world.save(world.sheet("kelas basdat besok pindah ke Jumat jam 9", friday))
        val saturday = change("basdat", on(SaidWeekday.SATURDAY), on(SaidWeekday.FRIDAY))
        world.save(world.sheet("kelas basdat Jumat pindah ke Sabtu", saturday))

        val moved = world.saved.single()
        assertEquals(jan(9), moved.date)
        assertEquals(jan(8), moved.movedFrom)
        assertEquals(jan(5), moved.classDay)
        assertEquals(listOf("Jaringan Komputer"), world.on(jan(5)).map { it.title })
    }

    @Test
    fun `a quiz during the class itself is no clash`() {
        val quiz = FoundItem(
            kind = Kind.EXAM, title = "Kuis Jarkom", course = "Jarkom", date = tomorrow, startTime = "13:00",
        )
        val own = World(table).sheet("kuis jarkom besok jam 1", quiz)
        val other = World(table).sheet("kuis PBO besok jam 1", quiz.copy(title = "Kuis PBO", course = "PBO"))

        assertNull((own.rows.single() as Row.New).clash)
        assertEquals("Jaringan Komputer", (other.rows.single() as Row.New).clash?.event?.title)
    }

    @Test
    fun `a message about all classes of a week offers each of them`() {
        val nextWeek = SaidDate(relative = Relative.NEXT_WEEK)
        val sheet = World(table).sheet("minggu depan semua kelas libur", cancel("", nextWeek, "Semua kelas"))
        val entries = (sheet.rows.single() as Row.WhichEntry).entries

        assertEquals(listOf(jan(12), jan(12), jan(14), jan(15)), entries.map { it.date })
        assertEquals(4, (sheet.all().rows.single() as Row.Cancelled).changed.size)
    }

    /** "Semuanya" in the first row. */
    private fun MessageSheet.all(): MessageSheet {
        val asked = rows[0] as Row.WhichEntry
        assertTrue(asked.canBeAll)
        return pickEntries(0, asked.entries.map { it.id }.toSet())
    }

    @Test
    fun `a change for all classes of a day is a row for each of them`() {
        val world = World(table)
        val online = change("", old = tomorrow, place = "Zoom").copy(title = "Semua kelas")
        val room = change("pbo", place = "Lab 2")
        val message = "Besok semua kelas online via Zoom. Kelas PBO di Lab 2"
        val sheet = world.sheet(message, online, room).all()
        assertEquals(listOf(1L, 2L, 4L), sheet.rows.map { (it as Row.Moved).before.classId })
        assertEquals("3 jadwal berubah", SheetWording.title(sheet))
        assertEquals("Simpan 3 perubahan", SheetWording.saveButton(sheet))
        // Each of them is a row like any other.
        val withoutJarkom = sheet.include(1, false)
        assertEquals(2, withoutJarkom.changes().changed.size)

        world.save(sheet)
        assertEquals(listOf("Zoom", "Zoom"), world.on(jan(5)).map { it.place })
        assertTrue(world.sheet(message, online, room).rows.all { it is Row.Known })
    }

    @Test
    fun `an answer from before stays with its row when another one becomes several`() {
        val online = change("", old = tomorrow, place = "Zoom").copy(title = "Semua kelas")
        val quiz = FoundItem(kind = Kind.EXAM, title = "Kuis PBO", course = "PBO", startTime = "13:00")
        val sheet = World(table).sheet("Besok semua online. Kuis PBO jam 1", online, quiz).pickDay(1, jan(8)).all()
        assertEquals(jan(8), (sheet.rows[2] as Row.New).event.date)
        // The same question is answered once for all of them.
        val nextTuesday = on(SaidWeekday.TUESDAY, Relative.NEXT_WEEK)
        val toMonday = online.copy(oldDate = nextTuesday, date = on(SaidWeekday.MONDAY))
        val asked = World(table).sheet("Semua kelas Selasa depan jadi Senin", toMonday).all()
        assertEquals(2, asked.rows.filterIsInstance<Row.WhichDay>().size)
        val day = (asked.rows[0] as Row.WhichDay).ask.options.last()
        assertEquals(listOf(day, day), asked.pickDay(0, day).rows.map { (it as Row.Moved).after.date })
    }

    @Test
    fun `an entry has the colour of the course that its title names`() {
        val table = Timetable() + weekly(0, "Statistika", DayOfWeek.MONDAY, "08:00", "09:40", "305") +
            weekly(0, "Statistika Lanjut", DayOfWeek.TUESDAY, "08:00", "09:40", "306")
        fun color(title: String, course: String = "") =
            table.colorOf(Event(title = title, course = course, date = jan(5)))

        assertEquals(0, color("Tugas 3 Statistika"))
        assertEquals(1, color("Kuis Statistika Lanjut"))
        assertEquals(0, color("Kuis", course = "statistika"))
        assertNull(color("Rapat himpunan"))
    }

    @Test
    fun `tgl 20 is the coming 20th, and not the one in April that is a Tuesday`() {
        val sheet = World(table).sheet("kelas basdat tgl 20 kosong", cancel("basdat", SaidDate(day = 20)))
        assertEquals(DayOfWeek.TUESDAY, april(20).dayOfWeek)
        assertTrue(april(20) !in (sheet.rows.single() as Row.WhichEntry).entries.map { it.date })

        val april = World(table).sheet("kelas basdat 20 April kosong", cancel("basdat", SaidDate(day = 20, month = 4)))
        assertEquals(april(20), (april.rows.single() as Row.Cancelled).changed.single().before.date)
    }

    // Which session, and which day.

    @Test
    fun `a class that moved a week already does not move another week`() {
        val world = World(table)
        world.save(world.sheet("kelas basdat besok diundur seminggu", change("basdat", old = tomorrow, days = 7)))
        assertEquals(jan(12), world.saved.single().date)

        val again = world.sheet("Info: basdat besok mundur seminggu", change("basdat", old = tomorrow, days = 7))
        assertTrue(again.rows.single() is Row.Known)
    }

    @Test
    fun `the class of yesterday can still get another day`() {
        val news = change("basdat", on(SaidWeekday.FRIDAY, Relative.THIS), on(SaidWeekday.TUESDAY), "10:00")
        val message = "Kelas basdat Selasa kemarin diganti Jumat ini jam 10"
        for (sentOn in listOf(jan(6), jan(9))) {
            val sheet = World(table).sheet(message, news, now = sentOn.atTime(9, 0))
            assertEquals(listOf(jan(5), jan(12)), (sheet.rows.single() as Row.WhichEntry).entries.map { it.date })
        }
        // Another room for a class that is over is no news.
        val room = change("basdat", old = on(SaidWeekday.TUESDAY), place = "Lab 2")
        val sheet = World(table).sheet("Kelas basdat Selasa di Lab 2", room, now = jan(6).atTime(9, 0))
        assertEquals(jan(12), (sheet.rows.single() as Row.Moved).before.date)
    }

    @Test
    fun `a cancellation that comes late does not cancel the class of next week`() {
        val world = World(table)
        world.save(world.sheet("besok ga ada kelas basdat", cancel("basdat", tomorrow)))
        val late = cancel("basdat", on(SaidWeekday.TUESDAY))
        val sheet = world.sheet("Info: kelas basdat Selasa kosong", late, now = jan(6).atTime(9, 0))

        assertEquals(listOf(jan(5), jan(12)), (sheet.rows.single() as Row.WhichEntry).entries.map { it.date })
    }

    private val toThursday = change("basdat", on(SaidWeekday.THURSDAY), tomorrow, "10:00", place = "Lab 2")
    private val basdatTomorrow = FoundItem(
        kind = Kind.CLASS, title = "Basis Data", course = "Basis Data", date = tomorrow, startTime = "08:00",
    )

    private fun afterMove() =
        World(table).also { it.save(it.sheet("basdat besok diundur ke Kamis jam 10 di Lab 2", toThursday)) }

    @Test
    fun `a reminder that the old day is off does not cancel the new one`() {
        val world = afterMove()
        val late = world.sheet("Ingat ya, besok basdat kosong", cancel("basdat", tomorrow))
        assertEquals(jan(7), (late.rows.single() as Row.Known).events.single().date)
        // Perhaps it is off after all, and only the user knows.
        val id = sessionId(basdat.id, jan(5))
        val off = late.pickEntries(0, setOf(id)).rows.single() as Row.Cancelled
        assertEquals(jan(7), off.changed.single().after.date)
        val all = world.sheet("Besok semua kelas libur", cancel("", tomorrow, "Semua kelas"))
        assertEquals(listOf("Jaringan Komputer"), (all.rows.single() as Row.WhichEntry).entries.map { it.title })
        // The day that it has now is another matter.
        val thursday = world.sheet("Basdat Kamis kosong", cancel("basdat", on(SaidWeekday.THURSDAY)))
        assertTrue(thursday.rows.single() is Row.Cancelled)

        val quiz = Event(9, "Kuis Jarkom", Kind.EXAM, "Jarkom", jan(15), LocalTime.of(13, 0), movedFrom = jan(14))
        val fourteenth = SaidDate(SaidWeekday.THURSDAY, day = 14)
        val noQuiz = cancel("jarkom", fourteenth, "Kuis jarkom").copy(kind = Kind.EXAM)
        val sheet = World(table, listOf(quiz)).sheet("Kuis jarkom Kamis 14 ditiadakan", noQuiz)
        assertEquals(listOf(quiz), (sheet.rows.single() as Row.Known).events)
    }

    @Test
    fun `an old list does not bring back the day from before`() {
        val world = afterMove()
        val list = "Jadwal besok: Basis Data 08.00"
        assertTrue(world.sheet(list, basdatTomorrow).rows.single() is Row.Known)
        // It moved once more, and still knows the day that its class has.
        val again = change("basdat", on(SaidWeekday.FRIDAY), on(SaidWeekday.THURSDAY), "15:30")
        world.save(world.sheet("Basdat Kamis jadi Jumat jam 15.30", again))
        val known = world.sheet(list, basdatTomorrow).rows.single() as Row.Known
        assertEquals(jan(8), known.events.single().date)

        val later = World(table)
        later.save(later.sheet("Besok basdat jam 10", change("basdat", old = tomorrow, start = "10:00")))
        // A newer list that takes the new hour back looks the same, so nobody may hear that all is well.
        assertTrue(later.sheet(list, basdatTomorrow).rows.single() is Row.New)
    }

    @Test
    fun `a class that gets its own day back is as every week again`() {
        val back = change("basdat", tomorrow, on(SaidWeekday.THURSDAY))
        val world = afterMove()
        world.save(world.sheet("Basdat ga jadi Kamis, tetap besok", back))
        assertEquals(emptyList<Event>(), world.saved)

        // What the message says about that day still counts.
        val other = afterMove()
        other.save(other.sheet("Basdat ga jadi Kamis, tetap besok tapi jam 9", back.copy(startTime = "09:00")))
        assertEquals("09:00 Ruang 401", other.on(jan(5)).first().let { "${it.start} ${it.place}" })
    }

    @Test
    fun `a class that was brought forward is held, also when its class changes from the week after`() {
        val world = World(table)
        val nextWeek = SaidDate(relative = Relative.NEXT_WEEK)
        val forward = change("basdat", on(SaidWeekday.FRIDAY, Relative.THIS_WEEK), nextWeek, "15:30")
        world.save(world.sheet("Basdat minggu depan dimajukan ke Jumat ini jam 15.30", forward))
        val good = change("basdat", on(SaidWeekday.WEDNESDAY, Relative.NEXT_WEEK), start = "10:00", weekly = true)
        world.save(world.sheet("Mulai minggu depan basdat hari Rabu jam 10", good, now = jan(6).atTime(8, 0)))
        assertEquals(listOf(jan(5), jan(8), jan(13), jan(20)), world.of(basdat.id).take(4).map { it.date })
        assertEquals(LocalTime.of(15, 30), world.on(jan(8)).first { it.classId == basdat.id }.start)
    }

    @Test
    fun `after the class of today a message without a day can be about the next one`() {
        val room = change("basdat", place = "Lab 2")
        fun row(hour: Int) =
            World(table).sheet("Kelas basdat pindah ke Lab 2 ya", room, now = jan(5).atTime(hour, 0)).rows.single()

        assertEquals(jan(5), (row(hour = 9) as Row.Moved).before.date)
        assertEquals(listOf(jan(5), jan(12)), (row(hour = 20) as Row.WhichEntry).entries.map { it.date })
        val evening = jan(5).atTime(20, 0)
        val cancelled = World(table).sheet("Kelas basdat kosong ya", cancel("basdat", SaidDate()), now = evening)
        assertTrue(cancelled.rows.single() is Row.WhichEntry)
        // For good it is about what comes.
        val always = World(table).sheet("Seterusnya basdat di Lab 2", room.copy(weekly = true), now = evening)
        assertEquals(jan(12), (always.rows.single() as Row.ClassChanged).after.firstDay)
    }

    @Test
    fun `the same distance from another group is marked`() {
        val world = World(table)
        val later = change("basdat", old = tomorrow, minutes = 30, quotes = Quotes(time = "mundur 30 menit"))
        val first = world.sheet("Kelas basdat besok mundur 30 menit", later)
        assertTrue(Field.TIME !in first.rows.single().draft.check)
        world.save(first)

        val again = world.sheet("Info: basdat besok mundur 30 menit", later)
        assertTrue(Field.TIME in again.rows.single().draft.check)
    }

    // From which day a change for good counts.

    @Test
    fun `a change for good can begin with a month`() {
        val february = SaidDate(SaidWeekday.WEDNESDAY, month = 2)
        val nextMonth = on(SaidWeekday.WEDNESDAY, Relative.NEXT_MONTH)
        for (date in listOf(february, nextMonth)) {
            val world = World(table)
            world.save(world.sheet("Mulai Februari basdat jadi Rabu", change("basdat", date, weekly = true)))
            val days = world.of(1).map { it.date }
            assertEquals(listOf(jan(5), jan(12), jan(19), jan(26), feb(3), feb(10)), days.take(6))
        }
        val thisMonth = change("basdat", SaidDate(relative = Relative.THIS_MONTH), start = "10:00", weekly = true)
        val row = World(table).sheet("Mulai bulan ini basdat jam 10", thisMonth).rows.single() as Row.ClassChanged
        assertEquals(jan(4), row.after.firstDay)
    }

    @Test
    fun `when a change for good can begin on two days, the app asks`() {
        val sunday = jan(10).atTime(20, 0)
        val nextWeek = change("basdat", on(SaidWeekday.WEDNESDAY, Relative.NEXT_WEEK), weekly = true)
        val opened = World(table).sheet("Mulai minggu depan basdat pindah ke Rabu", nextWeek, now = sunday)
        assertEquals(listOf(jan(13), jan(20)), (opened.rows.single() as Row.WhichDay).ask.options)
        assertEquals(jan(11), (opened.pickDay(0, jan(13)).rows.single() as Row.ClassChanged).after.firstDay)
        assertEquals(jan(18), (opened.pickDay(0, jan(20)).rows.single() as Row.ClassChanged).after.firstDay)

        // "Selasa depan" is tomorrow or a week later, and the 2nd was two days ago or is next month.
        val tuesday = change("basdat", on(SaidWeekday.TUESDAY, Relative.NEXT), place = "Lab 2", weekly = true)
        val onTuesday = World(table).sheet("Mulai Selasa depan basdat di Lab 2", tuesday).rows.single()
        assertEquals(listOf(jan(5), jan(12)), (onTuesday as Row.WhichDay).ask.options)
        val second = change("basdat", SaidDate(day = 2), place = "Lab 2", weekly = true)
        val onSecond = World(table).sheet("Mulai tanggal 2 basdat di Lab 2", second).rows.single()
        assertEquals(listOf(jan(2), feb(2)), (onSecond as Row.WhichDay).ask.options)
    }

    @Test
    fun `a new class asks for its first day as well`() {
        val item = line("Kalkulus", SaidWeekday.WEDNESDAY, "08:00", "09:40", "401")
            .copy(date = on(SaidWeekday.WEDNESDAY, Relative.NEXT_WEEK))
        val opened = World(table).sheet("Mulai minggu depan Kalkulus tiap Rabu", item, now = jan(10).atTime(20, 0))
        assertEquals(listOf(jan(13), jan(20)), (opened.rows.single() as Row.WhichDay).ask.options)
        assertEquals(jan(20), (opened.pickDay(0, jan(20)).rows.single() as Row.NewClass).new.firstDay)
    }

    @Test
    fun `a class stays on its old day until the day that was named`() {
        val item = change("basdat", SaidDate(SaidWeekday.WEDNESDAY, day = 1, month = 4), weekly = true)
        val world = World(table)
        val message = "Mulai 1 April kelas basdat jadi hari Rabu"
        world.save(world.sheet(message, item, now = LocalDate.of(2027, 3, 22).atTime(10, 0)))

        // The 1st is a Thursday.
        val days = world.of(1).map { it.date }.filter { it >= LocalDate.of(2027, 3, 23) }
        assertEquals(listOf(LocalDate.of(2027, 3, 23), LocalDate.of(2027, 3, 30), april(7)), days.take(3))
    }

    @Test
    fun `seterusnya on a change for next week leaves the class of this week`() {
        val nextTuesday = on(SaidWeekday.TUESDAY, Relative.NEXT_WEEK)
        val hour = World(table)
        val atTen = change("basdat", old = nextTuesday, start = "10:00")
        hour.save(hour.sheet("Kelas basdat Selasa minggu depan jadi jam 10", atTen).forGood(0, true))
        assertEquals(listOf("08:00", "10:00", "10:00"), hour.of(1).map { it.start.toString() }.take(3))

        val day = World(table)
        val toThursday = change("basdat", on(SaidWeekday.THURSDAY), nextTuesday)
        day.save(day.sheet("Kelas basdat Selasa minggu depan pindah ke Kamis", toThursday).forGood(0, true))
        assertEquals(listOf(jan(5), jan(14), jan(21)), day.of(1).map { it.date }.take(3))
    }

    @Test
    fun `a change for good without the name of a weekday`() {
        val nextWeek = SaidDate(relative = Relative.NEXT_WEEK)
        val shift = change("basdat", nextWeek, weekly = true, days = 1)
        val dayLater = World(table).sheet("Mulai minggu depan kelas basdat dimundurin sehari", shift)
        val after = (dayLater.rows.single() as Row.ClassChanged).after
        assertEquals(DayOfWeek.WEDNESDAY to jan(11), after.weekday to after.firstDay)

        val dates = listOf(SaidDate(relative = Relative.DAY_AFTER_TOMORROW), SaidDate(day = 6, month = 1))
        for (date in dates) {
            val news = change("basdat", date, tomorrow, "10:00")
            val once = World(table).sheet("Basdat besok pindah ke lusa jam 10", news)
            assertEquals(jan(6), (once.rows.single() as Row.Moved).after.date)
            val always = (once.forGood(0, true).rows.single() as Row.ClassChanged).after
            assertEquals(DayOfWeek.WEDNESDAY to LocalTime.of(10, 0), always.weekday to always.start)
        }

        // The 9th is a Saturday.
        val open = SaidDate(SaidWeekday.FRIDAY, day = 9, month = 1)
        val asks = World(table).sheet("Basdat besok pindah ke Jumat 9 Januari", change("basdat", open, tomorrow))
            .forGood(0, true)
        assertTrue(asks.rows.single() is Row.WhichDay)
        val picked = asks.pickDay(0, jan(9)).rows.single() as Row.ClassChanged
        assertEquals(DayOfWeek.SATURDAY, picked.after.weekday)
    }

    @Test
    fun `diundur seminggu has no meaning for every week`() {
        val sheet = World(table).sheet("Basdat besok diundur seminggu", change("basdat", old = tomorrow, days = 7))
        assertEquals(jan(12), (sheet.forGood(0, true).rows.single() as Row.Moved).after.date)
    }

    @Test
    fun `the same message does not change a class for good twice`() {
        val nextWeek = SaidDate(relative = Relative.NEXT_WEEK)
        val later = change("basdat", nextWeek, weekly = true, minutes = 30)
        val message = "Mulai minggu depan kelas basdat mundur 30 menit"
        val world = World(table)
        world.save(world.sheet(message, later))
        for (day in listOf(jan(4), jan(13))) {
            assertTrue(world.sheet(message, later, now = day.atTime(12, 0)).rows.single() is Row.Known)
        }
        // In other words nobody can tell, so it is marked.
        val other = world.sheet("Info: mulai minggu depan basdat mundur 30 menit", later).rows.single()
        assertTrue(Field.TIME in (other as Row.ClassChanged).draft.check)

        val byHand = World(table)
        val tomorrowLater = change("basdat", old = tomorrow, minutes = 30)
        byHand.save(byHand.sheet("Kelas basdat besok mundur 30 menit", tomorrowLater).forGood(0, true))
        assertTrue(byHand.sheet("Kelas basdat besok mundur 30 menit", tomorrowLater).rows.single() is Row.Known)
    }

    // What the user answers about a weekly class.

    @Test
    fun `the hour that is picked counts for every week`() {
        val seven = Quotes(time = "jam 7")
        val item = line("Alpro", SaidWeekday.WEDNESDAY, "07:00", "", "")
            .copy(quotes = seven, unsure = listOf(Field.TIME))
        val opened = World(table).sheet("Kelas tambahan alpro tiap Rabu jam 7", item)
        assertEquals(LocalTime.of(19, 0), opened.rows.single().draft.otherStart)
        val evening = opened.pickHour(0, LocalTime.of(19, 0))
        assertEquals(LocalTime.of(19, 0), (evening.rows.single() as Row.NewClass).new.start)

        val news = change("basdat", start = "07:00", quotes = seven).copy(unsure = listOf(Field.TIME))
        val once = World(table).sheet("Kelas basdat jadi jam 7", news).pickHour(0, LocalTime.of(19, 0))
        assertEquals(LocalTime.of(19, 0), (once.rows.single() as Row.Moved).after.start)
        // It is about the words, so it holds for "Seterusnya" too, and the other way round.
        val always = once.forGood(0, true)
        assertEquals(LocalTime.of(19, 0), (always.rows.single() as Row.ClassChanged).after.start)
        val morning = always.pickHour(0, LocalTime.of(7, 0)).forGood(0, false)
        assertEquals(LocalTime.of(7, 0), (morning.rows.single() as Row.Moved).after.start)
    }

    @Test
    fun `a line of a timetable without a day becomes a weekly class`() {
        val item = line("Basis Data", SaidWeekday.NONE, "08:00", "09:40", "401")
        val dates = listOf(SaidDate() to jan(4), SaidDate(day = 11, month = 1) to jan(11))
        for ((date, firstDay) in dates) {
            val opened = World(Timetable()).sheet("??? 08.00 Basis Data 401", item.copy(date = date))
            assertEquals(Why.NOT_SAID, (opened.rows.single() as Row.WhichDay).ask.why)
            val new = (opened.pickDay(0, jan(18)).rows.single() as Row.NewClass).new
            assertEquals(DayOfWeek.MONDAY to firstDay, new.weekday to new.firstDay)
        }
    }

    @Test
    fun `a time in words stays with a weekly class`() {
        val world = World(Timetable())
        val slot = Quotes(time = "jam ke-3")
        val item = line("Basis Data", SaidWeekday.MONDAY, "", "", "401").copy(timeWords = "jam ke-3", quotes = slot)
        val sheet = world.sheet("Senin, jam ke-3, Basis Data, 401", item)
        assertTrue(Field.TIME in sheet.rows.single().draft.check)
        world.save(sheet)
        assertEquals("jam ke-3", world.on(jan(4)).single().timeWords)

        val changed = World(table)
        val evening = change("basdat", SaidDate(relative = Relative.NEXT_WEEK), weekly = true)
            .copy(timeWords = "ba'da Isya", quotes = Quotes(time = "ba'da Isya"))
        val news = changed.sheet("Mulai minggu depan kelas basdat jadi ba'da Isya", evening)
        assertTrue(Field.TIME in news.rows.single().draft.check)
        changed.save(news)
        assertEquals("ba'da Isya", changed.of(1)[1].timeWords)
        assertNull(changed.of(1)[1].start)
    }

    @Test
    fun `a class without an hour that moves by half an hour for good`() {
        val world = World(Timetable(listOf(basdat.copy(start = null, end = null))))
        val item = change("basdat", SaidDate(relative = Relative.NEXT_WEEK), weekly = true, minutes = 30)
        val sheet = world.sheet("Mulai minggu depan kelas basdat mundur 30 menit", item)
        assertTrue(sheet.rows.single() is Row.WhichHour)
        val picked = sheet.pickHour(0, LocalTime.of(8, 30)).rows.single() as Row.ClassChanged
        assertEquals(LocalTime.of(8, 30), picked.after.start)
    }

    // The same timetable again, and one after the term.

    @Test
    fun `during a break the same timetable is still known`() {
        val item = line("Basis Data", SaidWeekday.TUESDAY, "08:00", "09:40", "Ruang 401")
        val exams = table.copy(breaks = listOf(Break(LocalDate.of(2027, 3, 1), LocalDate.of(2027, 3, 12))))
        val third = LocalDate.of(2027, 3, 3).atTime(9, 0)
        val inBreak = World(exams).sheet("Selasa 08.00 Basis Data 401", item, now = third)
        assertTrue(inBreak.rows.single() is Row.Known)

        // Nor does another hour on one day make it a new class, or a first day that is still to come.
        val world = World(table)
        world.save(world.sheet("kelas basdat besok jam 10", change("basdat", old = tomorrow, start = "10:00")))
        assertTrue(world.sheet("Selasa 08.00 Basis Data 401", item).rows.single() is Row.Known)
        val later = World(Timetable(listOf(basdat.copy(firstDay = jan(18)), pbo)))
        assertTrue(later.sheet("Selasa 08.00 Basis Data 401", item).rows.single() is Row.Known)
    }

    @Test
    fun `a class that begins after the term has a term of its own`() {
        val item = line("Kalkulus", SaidWeekday.MONDAY, "08:00", "09:40", "401")
        val may = LocalDate.of(2027, 5, 3)
        val world = World(table)
        val named = item.copy(date = SaidDate(SaidWeekday.MONDAY, day = 3, month = 5))
        val message = "Semester pendek mulai 3 Mei: Senin 08.00 Kalkulus"
        val sheet = world.sheet(message, named, now = april(20).atTime(9, 0))
        assertEquals(Term.from(may), sheet.term)
        world.save(sheet)
        assertEquals(may, world.of(5).first().date)
        val until = Term(may, LocalDate.of(2027, 6, 30))
        assertEquals(until.lastDay, (sheet.during(until).rows.single() as Row.NewClass).new.lastDay)

        // The last Monday of the term was the 19th.
        val late = World(table).sheet("Senin 08.00 Kalkulus", item, now = april(22).atTime(9, 0))
        assertTrue(Timetable(listOf((late.rows.single() as Row.NewClass).new)).agenda(emptyList()).isNotEmpty())
    }

    /** Three classes of another term. The second one is at the same hour as one there is now. */
    private val nextTerm = arrayOf(
        line("Kalkulus", SaidWeekday.MONDAY, "08:00", "09:40", "401"),
        line("Basis Data", SaidWeekday.TUESDAY, "08:00", "09:40", "512"),
        line("Statistika", SaidWeekday.FRIDAY, "13:00", "14:40", "305"),
    )

    @Test
    fun `the timetable of a new term while the old one still goes on`() {
        val march = LocalDate.of(2027, 3, 29)
        val world = World(table)
        world.save(world.sheet("basdat tgl 6 kosong", cancel("basdat", SaidDate(day = 6)), now = april(1).atTime(9, 0)))
        val asked = world.sheet("jadwal semester depan", *nextTerm, now = march.atTime(9, 0))
        assertTrue(asked.needsTerm)
        assertFalse(asked.isReady)
        assertEquals("Pilih semesternya dulu", SheetWording.saveButton(asked))
        assertEquals(april(25), asked.lastDayOfOldClasses)

        val sheet = asked.inNewTerm(april(5))
        assertTrue(sheet.isReady)
        assertEquals(april(4), sheet.lastDayOfOldClasses)
        assertEquals(Term.from(april(5)), sheet.term)
        // The old class on Tuesday at eight is over by then, so this is another one.
        assertEquals(3, sheet.rows.count { it is Row.NewClass && it.clash == null })
        assertEquals("Simpan 3 kelas", SheetWording.saveButton(sheet))

        world.save(sheet)
        assertEquals(setOf(april(4)), world.table.classes.take(4).map { it.lastDay }.toSet())
        assertEquals(listOf("Kalkulus"), world.on(april(5)).map { it.title })
        assertEquals(listOf("512"), world.on(april(6)).map { it.place })
        assertEquals(listOf("Basis Data", "Jaringan Komputer"), world.on(LocalDate.of(2027, 3, 30)).map { it.title })
    }

    @Test
    fun `more classes for the term that goes on already`() {
        val sheet = World(table).sheet("sisanya", *nextTerm, now = LocalDate.of(2027, 3, 29).atTime(9, 0)).inThisTerm()
        assertTrue(sheet.isReady)
        // They were held in the weeks before as well, so the classes that were missed then can still be marked.
        val term = Term(jan(4), april(25))
        assertEquals(term, sheet.term)
        val added = checkNotNull(sheet.changes().timetable).after.classes.filter { it.id > 4 }
        assertEquals(listOf("Kalkulus", "Statistika"), added.map { it.name })
        assertEquals(setOf(term), added.map { Term(it.firstDay, it.lastDay) }.toSet())
    }

    @Test
    fun `a single class that is announced begins now`() {
        val extra = line("Asistensi Kalkulus", SaidWeekday.MONDAY, "08:00", "09:40", "401")
        val sheet = World(table).sheet("mulai sekarang asistensi tiap Senin jam 8", extra, now = feb(3).atTime(9, 0))
        assertEquals(Term(feb(3), april(25)), sheet.term)
        assertEquals(feb(3), checkNotNull(sheet.changes().timetable).after.classes.last().firstDay)
        assertFalse(sheet.isTermGuessed)
    }

    @Test
    fun `it says when nobody knows on which day the term begins`() {
        fun World.guesses(day: LocalDate, vararg items: FoundItem) =
            sheet("jadwal", *items, now = day.atTime(9, 0)).isTermGuessed
        assertTrue("the first timetable", World(Timetable()).guesses(feb(15), *nextTerm))
        assertTrue("in the holidays", World(table).guesses(LocalDate.of(2027, 7, 12), *nextTerm))
        assertFalse("the term goes on", World(table).guesses(jan(10), *nextTerm))

        // A message can say it, and then there is nothing to guess.
        val pbo = line("PBO", SaidWeekday.MONDAY, "08:00", "09:40", "401")
            .copy(date = on(SaidWeekday.MONDAY, Relative.NEXT_WEEK))
        assertFalse("the message says it", World(Timetable()).guesses(feb(3), pbo))

        val asked = World(Timetable()).sheet("jadwal", *nextTerm, now = feb(15).atTime(9, 0))
        val chosen = asked.during(Term(jan(4), april(25)))
        assertFalse(chosen.isTermGuessed)
        assertEquals(setOf(jan(4)), chosen.rows.map { (it as Row.NewClass).new.firstDay }.toSet())
    }

    @Test
    fun `nobody is asked about the term when it can only be one of them`() {
        fun needsTerm(day: LocalDate, vararg items: FoundItem) =
            World(table).sheet("jadwal", *items, now = day.atTime(9, 0)).needsTerm
        assertFalse("still filling it in", needsTerm(jan(17), *nextTerm))
        assertTrue(needsTerm(jan(18), *nextTerm))
        assertFalse("two classes that were forgotten", needsTerm(jan(18), nextTerm[0], nextTerm[2]))
        val same = line("Praktikum Jarkom", SaidWeekday.THURSDAY, "13:00", "15:00", "Lab 3B")
        assertFalse("half of it is there", needsTerm(jan(18), nextTerm[0], nextTerm[1], nextTerm[2], same))
        assertTrue(needsTerm(april(25), *nextTerm))
        assertFalse("the old one is over", needsTerm(april(26), *nextTerm))
        assertFalse("there is no timetable", World(Timetable()).sheet("jadwal", *nextTerm).needsTerm)
        val may = nextTerm.map { it.copy(date = it.date.copy(day = 0, month = 5)) }.toTypedArray()
        assertFalse("the message says that it is after the old one", needsTerm(april(12), *may))
    }

    @Test
    fun `without a new class the old ones go on`() {
        val exam = FoundItem(kind = Kind.EXAM, title = "UTS PBO", date = SaidDate(day = 7, month = 4))
        val sheet = World(table).sheet("jadwal", exam, *nextTerm, now = LocalDate.of(2027, 3, 29).atTime(9, 0))
            .inNewTerm(april(5)).include(1, false).include(2, false).include(3, false)
        assertTrue(sheet.isReady)
        assertNull(sheet.changes().timetable)
        assertEquals(listOf("UTS PBO"), sheet.changes().added.map { it.title })
    }

    // What messages do to the timetable itself.

    @Test
    fun `a whole timetable in one message`() {
        val world = World(Timetable())
        val items = arrayOf(
            line("Basis Data", SaidWeekday.MONDAY, "08:00", "09:40", "401"),
            line("Jaringan Komputer", SaidWeekday.TUESDAY, "13:00", "14:40", "305"),
            line("Praktikum Jarkom", SaidWeekday.THURSDAY, "13:00", "15:00", "Lab 3B"),
        )
        val sheet = world.sheet("Senin 08.00 Basis Data 401 dan seterusnya", *items)

        assertTrue(sheet.isReady)
        assertFalse(sheet.showsSendingDay)
        assertEquals("Ada 3 kelas mingguan", SheetWording.title(sheet))
        assertEquals("Simpan 3 kelas", SheetWording.saveButton(sheet))
        assertEquals(listOf(0, 1, 1), sheet.rows.map { (it as Row.NewClass).new.color })

        world.save(sheet)
        assertEquals(listOf(1L, 2L, 3L), world.table.classes.map { it.id })
        assertEquals(48, world.agenda.size)
        assertTrue(world.sheet("jadwalnya lagi", *items).rows.all { it is Row.Known })
        val otherRoom = world.sheet("ralat ruangan", items[0].copy(place = "Lab 9")).rows.single()
        assertEquals("Lab 9", (otherRoom as Row.ClassChanged).after.place)
    }

    @Test
    fun `what to bring every week stands in every session`() {
        val world = World(Timetable())
        val new = line("PBO", SaidWeekday.WEDNESDAY, "13:20", "15:00", "Lab 420").copy(bring = listOf("laptop"))
        world.save(world.sheet("PBO Rabu 13.20 Lab 420, bawa laptop", new))
        assertEquals(setOf(listOf("laptop")), world.of(1).map { it.bring }.toSet())

        val once = change("PBO", old = SaidDate(relative = Relative.NEXT_WEEK)).copy(bring = listOf("KTM"))
        world.save(world.sheet("minggu depan PBO bawa KTM", once))
        val forGood = change("PBO", SaidDate(relative = Relative.NEXT_WEEK), weekly = true)
            .copy(bring = listOf("kabel"), note = "Baru.")
        world.save(world.sheet("mulai minggu depan PBO bawa kabel", forGood))

        assertEquals(listOf("laptop", "KTM", "kabel", "kabel"), world.of(1).map { it.bring.single() }.take(4))
        assertEquals(listOf("", "Baru.", "Baru.", "Baru."), world.of(1).map { it.note }.take(4))
    }

    @Test
    fun `the new classes are held during the term that was chosen`() {
        val item = line("Basis Data", SaidWeekday.MONDAY, "08:00", "09:40", "401")
        val sheet = World(Timetable()).sheet("Senin 08.00 Basis Data 401", item)
        assertEquals(Term(jan(4), april(25)), sheet.term)

        val later = sheet.during(Term(LocalDate.of(2027, 2, 8), LocalDate.of(2027, 5, 30)))
        val new = (later.rows.single() as Row.NewClass).new
        assertEquals(LocalDate.of(2027, 2, 8), new.firstDay)
        assertEquals(LocalDate.of(2027, 5, 30), new.lastDay)
        assertEquals(new.copy(id = 1), later.changes().timetable?.after?.classes?.single())
    }

    @Test
    fun `a new class remembers the message that brought it, also when it changes later`() {
        val world = World(table)
        val message = "Kalkulus tiap Senin jam 8"
        world.save(world.sheet(message, line("Kalkulus", SaidWeekday.MONDAY, "08:00", "09:40", "Ruang 420")))
        assertEquals(message to "", world.table.classes.last().run { origin to this.message })
        // That message says nothing about one session, so the details have nothing to show.
        assertEquals("", world.of(5).first().message)

        val later = "Mulai minggu depan kalkulus jam 10"
        val nextWeek = SaidDate(relative = Relative.NEXT_WEEK)
        world.save(world.sheet(later, change("kalkulus", nextWeek, start = "10:00", weekly = true)))
        val session = world.of(5).last()
        val form = Agenda(world.agenda, world.table).formFor(session).copy(place = "Lab 2", isWeekly = true)
        world.save(Agenda(world.agenda, world.table).changing(session, form))
        assertEquals(List(3) { message }, world.table.classes.filter { it.id == 5L }.map { it.origin })
        assertEquals(later, world.table.classes.last().message)
    }

    @Test
    fun `a class that changes for good can clash with another one, but not with itself`() {
        val statistika = weekly(5, "Statistika", DayOfWeek.WEDNESDAY, "09:20", "11:00", "Ruang 305")
        val world = World(table + statistika)
        val wednesday = on(SaidWeekday.WEDNESDAY, Relative.NEXT_WEEK)
        val moves = change("basdat", wednesday, start = "09:20", weekly = true)
        val message = "Mulai minggu depan basdat jadi Rabu jam 9.20"
        val row = world.sheet(message, moves).rows.single() as Row.ClassChanged
        assertEquals(Clash(statistika.sessionOn(jan(13)), isSure = true), row.clash)

        // Of the class itself there is one session on that Wednesday already, moved there before.
        val alone = World(table)
        val extra = change("basdat", SaidDate(day = 13), old = SaidDate(day = 12), start = "09:20")
        alone.save(alone.sheet("basdat tgl 12 pindah ke tgl 13 jam 9.20", extra))
        assertNull((alone.sheet(message, moves).rows.single() as Row.ClassChanged).clash)
        // Another hour on its own day is no clash with what it was either.
        val shorter = change("basdat", start = "09:00", weekly = true)
        assertNull((alone.sheet("Mulai sekarang basdat jam 9", shorter).rows.single() as Row.ClassChanged).clash)
    }

    @Test
    fun `mulai minggu depan changes the class for good, and what was changed on single days`() {
        val world = World(table)
        world.save(world.sheet("kelas basdat besok ga ada", cancel("basdat", tomorrow)))
        world.save(world.sheet("kelas basdat tgl 19 kosong", cancel("basdat", SaidDate(day = 19))))
        val wednesday = on(SaidWeekday.WEDNESDAY, Relative.NEXT_WEEK)
        val sheet = world.sheet("mulai minggu depan basdat pindah ke Rabu", change("basdat", wednesday, weekly = true))

        assertEquals(jan(11), (sheet.rows.single() as Row.ClassChanged).after.firstDay)
        assertEquals("Satu kelas mingguan berubah", SheetWording.title(sheet))
        assertEquals("Ubah kelas", SheetWording.saveButton(sheet))
        // The 19th is a Tuesday, and that is no day of this class any more.
        assertEquals(listOf(jan(19)), sheet.changes().removed.map { it.date })

        world.save(sheet)
        assertEquals(listOf(jan(5), jan(13), jan(20)), world.of(1).map { it.date }.take(3))
        assertEquals(State.CANCELLED, world.of(1).first().state)
    }

    @Test
    fun `a session that the same message moves stays when its class changes for good`() {
        val world = World(table)
        world.save(world.sheet("basdat tgl 12 di Lab 2", change("basdat", old = SaidDate(day = 12), place = "Lab 2")))
        val moved = change("basdat", SaidDate(day = 14), SaidDate(day = 12))
        val forGood = change("basdat", on(SaidWeekday.WEDNESDAY, Relative.NEXT_WEEK), weekly = true)
        val message = "basdat tgl 12 pindah ke tgl 14, mulai minggu depan jadi Rabu"
        val sheet = world.sheet(message, moved, forGood)

        assertEquals(listOf(jan(14)), sheet.changes().changed.map { it.after.date })
        world.save(sheet)
        assertEquals(listOf(jan(5) to "Ruang 401", jan(14) to "Lab 2", jan(20) to "Ruang 401"),
            world.of(1).take(3).map { it.date to it.place })
    }

    @Test
    fun `one message can move a session and change its class from a later day on`() {
        val world = World(table)
        // The 20th is a Wednesday, so the session that was just moved is the nearest one to it.
        val moved = change("basdat", SaidDate(day = 7), old = SaidDate(day = 5))
        val room = change("basdat", SaidDate(day = 20), place = "Lab 2", weekly = true)
        world.save(world.sheet("basdat tgl 5 pindah ke tgl 7, mulai tgl 20 di Lab 2", moved, room))

        assertEquals(listOf("Ruang 401", "Ruang 401", "Ruang 401", "Lab 2"), world.of(1).map { it.place }.take(4))
        assertEquals(jan(7), world.of(1).first().date)
    }

    @Test
    fun `a message can take a class back to the weekday that it still has this week`() {
        val world = World(table.changedTo(basdat.copy(weekday = DayOfWeek.WEDNESDAY, firstDay = jan(18))))
        val tuesday = change("basdat", SaidDate(SaidWeekday.TUESDAY, day = 25, month = 1), weekly = true)
        world.save(world.sheet("mulai 25 Januari basdat jadi Selasa", tuesday))

        assertEquals(listOf(jan(5), jan(12), jan(20), jan(26)), world.of(1).map { it.date }.take(4))
    }

    @Test
    fun `only another hour leaves what was changed on single days`() {
        val world = World(table)
        world.save(world.sheet("kelas basdat tgl 19 kosong", cancel("basdat", SaidDate(day = 19))))
        val item = change("basdat", SaidDate(relative = Relative.NEXT_WEEK), start = "10:00", weekly = true)
        world.save(world.sheet("mulai minggu depan basdat jam 10", item))

        // The cancelled one too, or it would come back at the old hour.
        assertEquals(listOf("08:00", "10:00", "10:00", "10:00"), world.of(1).map { it.start.toString() }.take(4))
        assertEquals(State.CANCELLED, world.on(jan(19)).first { it.classId == 1L }.state)
    }

    @Test
    fun `a class that is cancelled for good is cancelled on every day that is left`() {
        val world = World(table)
        val tuesday = cancel("basdat", on(SaidWeekday.TUESDAY)).copy(weekly = true)
        val sheet = world.sheet("kelas basdat Selasa ditiadakan seterusnya", tuesday)
        assertEquals("16 jadwal batal", SheetWording.title(sheet))
        assertEquals("Satu jadwal batal", SheetWording.title(sheet.forGood(0, false)))

        world.save(sheet)
        assertTrue(world.of(1).all { it.state == State.CANCELLED })
        assertTrue((world.agenda - world.of(1).toSet()).all { it.state == State.ACTIVE })
        assertTrue(world.sheet("kelas basdat Selasa ditiadakan seterusnya", tuesday).rows.single() is Row.Known)
    }

    @Test
    fun `a class that is cancelled for good keeps the days before that`() {
        fun left(old: SaidDate): List<LocalDate> {
            val world = World(table)
            val opened = world.sheet("kelas basdat ditiadakan seterusnya", cancel("basdat", old).copy(weekly = true))
            val asked = opened.rows.single() as? Row.WhichEntry
            world.save(if (asked == null) opened else opened.pickEntries(0, setOf(asked.entries.first().id)))
            return world.of(1).filter { it.state == State.ACTIVE }.map { it.date }
        }

        assertEquals(listOf(jan(5)), left(SaidDate(relative = Relative.NEXT_WEEK)))
        // The 20th is a Wednesday, so no class is on the day itself.
        assertEquals(listOf(jan(5), jan(12), jan(19)), left(SaidDate(day = 20, month = 1)))
        assertEquals(listOf(jan(5), jan(12), jan(19)), left(SaidDate(day = 20)))
    }

    @Test
    fun `a session with another room goes along to the new hour of its class`() {
        val world = World(table)
        world.saved = listOf(
            basdat.sessionOn(jan(12)).copy(place = "Lab 2"),
            basdat.sessionOn(jan(19)).copy(start = LocalTime.of(13, 0), end = LocalTime.of(14, 40)),
            basdat.sessionOn(jan(26)).copy(date = jan(29)),
        )
        val item = change("basdat", SaidDate(relative = Relative.NEXT_WEEK), start = "10:00", weekly = true)
        world.save(world.sheet("mulai minggu depan basdat jam 10", item))

        val lab = world.on(jan(12)).first { it.classId == 1L }
        assertEquals("Lab 2", lab.place)
        assertEquals(listOf("10:00", "11:40"), listOf(lab.start, lab.end).map { it.toString() })
        // An hour of its own stays, and so does the one that was announced together with another day.
        assertEquals(LocalTime.of(13, 0), world.on(jan(19)).first { it.classId == 1L }.start)
        assertEquals(LocalTime.of(8, 0), world.on(jan(29)).first { it.classId == 1L }.start)
    }

    @Test
    fun `one message can change a session and its class`() {
        val world = World(table)
        val nextWeek = SaidDate(relative = Relative.NEXT_WEEK)
        val sheet = world.sheet(
            "mulai minggu depan basdat jam 10, tgl 12 di Lab 2",
            change("basdat", nextWeek, start = "10:00", weekly = true),
            change("basdat", old = SaidDate(day = 12), place = "Lab 2"),
        )
        world.save(sheet)

        val lab = world.on(jan(12)).first { it.classId == 1L }
        assertEquals("Lab 2", lab.place)
        assertEquals(LocalTime.of(10, 0), lab.start)
        assertEquals(1, world.saved.size)
    }

    @Test
    fun `one message can change the same class twice`() {
        val nextWeek = SaidDate(relative = Relative.NEXT_WEEK)
        val february = SaidDate(relative = Relative.NEXT_MONTH)
        val hour = change("basdat", nextWeek, start = "10:00", weekly = true)
        val room = change("basdat", february, place = "Lab 2", weekly = true)
        for (items in listOf(arrayOf(hour, room), arrayOf(room, hour))) {
            val world = World(table)
            val message = "mulai minggu depan basdat jam 10, mulai bulan depan di Lab 2"
            world.save(world.sheet(message, *items))

            val sessions = world.of(1)
            assertEquals(listOf(jan(5)), sessions.filter { it.start != LocalTime.of(10, 0) }.map { it.date })
            assertEquals(LocalDate.of(2027, 2, 2), sessions.first { it.place == "Lab 2" }.date)
            assertEquals(12, sessions.count { it.place == "Lab 2" })
            assertTrue(world.sheet(message, *items).rows.all { it is Row.Known })
        }
    }

    @Test
    fun `news for good counts from the day it says, also when the class changes again later`() {
        val february = LocalDate.of(2027, 2, 1)
        val world = World(table.changedTo(basdat.copy(weekday = DayOfWeek.WEDNESDAY, firstDay = february)))
        val item = change("basdat", SaidDate(relative = Relative.NEXT_WEEK), start = "10:00", weekly = true)
        val sheet = world.sheet("mulai minggu depan basdat jam 10", item)
        assertEquals(DayOfWeek.TUESDAY, (sheet.rows.single() as Row.ClassChanged).before.weekday)

        world.save(sheet)
        val sessions = world.of(1)
        assertEquals(listOf(jan(5), jan(12), jan(19), jan(26)), sessions.map { it.date }.take(4))
        assertEquals(LocalDate.of(2027, 2, 3), sessions[4].date)
        assertEquals(listOf(jan(5)), sessions.filter { it.start != LocalTime.of(10, 0) }.map { it.date })
    }

    @Test
    fun `news of an earlier weekday loses no week, also when the class changed in that week already`() {
        val world = World(table)
        val room = change("basdat", SaidDate(day = 12), place = "Lab 2", weekly = true)
        world.save(world.sheet("mulai tgl 12 basdat di Lab 2", room))
        val monday = change("basdat", on(SaidWeekday.MONDAY, Relative.NEXT_WEEK), weekly = true)
        world.save(world.sheet("mulai minggu depan basdat jadi tiap Senin", monday))

        assertEquals(listOf(jan(5), jan(11), jan(18)), world.of(1).map { it.date }.take(3))
    }

    @Test
    fun `a new class for which the term has no day left begins a new term`() {
        val world = World(Timetable(listOf(basdat.copy(lastDay = jan(6)))))
        val thursday = line("PBO", SaidWeekday.THURSDAY, "13:00", "14:40", "201")
        assertEquals(Term(jan(4), april(25)), world.sheet("PBO tiap Kamis jam 1", thursday).term)
        val tuesday = line("PBO", SaidWeekday.TUESDAY, "13:00", "14:40", "201")
        assertEquals(Term(jan(4), jan(6)), world.sheet("PBO tiap Selasa jam 1", tuesday).term)
    }

    @Test
    fun `the user can say that a change is for good`() {
        val sheet = World(table).sheet("kelas basdat jadi di Lab 2", change("basdat", place = "Lab 2"))
        assertTrue(sheet.rows.single() is Row.Moved)

        val forGood = sheet.forGood(0, true)
        assertEquals("Lab 2", (forGood.rows.single() as Row.ClassChanged).after.place)
        assertTrue(forGood.forGood(0, false).rows.single() is Row.Moved)
    }

    @Test
    fun `an own event can come back every week as well`() {
        val item = line("Rapat himpunan", SaidWeekday.FRIDAY, "16:00", "", "Sekre")
            .copy(kind = Kind.MEETING, course = "")
        val sheet = World(table).sheet("rapat himpunan tiap Jumat jam 4 di sekre", item)
        val new = (sheet.rows.single() as Row.NewClass).new

        assertEquals(Kind.MEETING, new.kind)
        assertNull(new.color)
        assertEquals("Ada satu jadwal mingguan", SheetWording.title(sheet))
        // An exam comes once, whatever the message says.
        val exam = World(table).sheet("kuis tiap Jumat jam 4", item.copy(kind = Kind.EXAM)).rows.single()
        assertTrue(exam is Row.New)
    }

    @Test
    fun `an own weekly event that becomes a lecture ends with the term`() {
        val futsal = weekly(5, "Latihan futsal", DayOfWeek.SATURDAY, "15:00", "17:00", "GOR")
            .copy(kind = Kind.OTHER, lastDay = LocalDate.of(2028, 1, 4))
        val news = change("futsal", SaidDate(relative = Relative.NEXT_WEEK), place = "Aula", weekly = true)
            .copy(kind = Kind.OTHER, title = "Latihan futsal")
        val parts = listOf(futsal.copy(lastDay = jan(31)), futsal.copy(firstDay = feb(1), start = LocalTime.of(16, 0)))
        for (classes in listOf(listOf(futsal), parts)) {
            val world = World(Timetable(table.classes + classes))
            val sheet = world.sheet("mulai minggu depan latihan futsal di Aula", news)
            world.save(sheet.edited { copy(kind = Kind.CLASS) })
            val after = world.table.classes.filter { it.id == 5L }
            assertTrue(after.all { it.isLecture })
            assertEquals(april(25), after.last().lastDay)
            assertEquals(april(25), world.table.term?.lastDay)
        }
    }

    @Test
    fun `random news never breaks a week`() {
        val random = Random(1)
        repeat(400) {
            val world = World(table)
            repeat(4) { n ->
                val before = world.agenda
                val sent = jan(4 + n * random.nextInt(3)).atTime(random.nextInt(24), 0)
                val sheet = world.sheet("pesan $n", randomNews(random), now = sent).countFrom(sent.toLocalDate())
                    .let { if (random.nextInt(4) == 0) it.forGood(0, true) else it }.answered(random)
                world.save(sheet)

                val numbers = world.agenda.map { it.id }
                assertEquals(numbers.size, numbers.distinct().size)
                // Only a class that is cancelled for good is off on more than one day.
                val news = world.agenda - before.toSet()
                val isOneClass = news.all { it.state == State.CANCELLED } && news.distinctBy { it.classId }.size == 1
                if (sheet.changes().timetable == null) assertTrue(news.size <= 1 || isOneClass)
                // One that was brought forward stays when its own day is gone.
                val lost = world.saved.filter { it.classId != null && world.table.sessionOf(it) == null }
                assertTrue(lost.all { it.date < checkNotNull(it.classDay) })
            }
        }
    }

    private fun randomNews(random: Random): FoundItem {
        val course = listOf("basdat", "jarkom", "PBO").random(random)
        fun day(): SaidDate = listOf(
            SaidDate(),
            on(SaidWeekday.entries.random(random)),
            on(SaidWeekday.entries.random(random), Relative.NEXT_WEEK),
        ).random(random)
        if (random.nextInt(3) == 0) return cancel(course, day())
        val start = listOf("", "10:00").random(random)
        val place = listOf("", "R9").random(random)
        val days = listOf(0, 0, 0, 1, 7, -1).random(random)
        val minutes = listOf(0, 0, 0, 30).random(random)
        return change(course, day(), day(), start, place, weekly = random.nextInt(4) == 0, days, minutes)
    }

    private fun MessageSheet.answered(random: Random): MessageSheet {
        var sheet = this
        (sheet.rows[0] as? Row.WhichEntry)?.let { sheet = sheet.pickEntries(0, setOf(it.entries.random(random).id)) }
        (sheet.rows[0] as? Row.WhichDay)?.let {
            sheet = sheet.pickDay(0, it.ask.options.randomOrNull(random) ?: jan(7))
        }
        if (sheet.rows[0] is Row.WhichHour) sheet = sheet.pickHour(0, null)
        return sheet
    }
}
