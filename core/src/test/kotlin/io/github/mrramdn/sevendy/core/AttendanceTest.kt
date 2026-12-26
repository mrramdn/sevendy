package io.github.mrramdn.sevendy.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which classes somebody missed. The 4th of January 2027 is a Monday, and so is the 1st of February. */
class AttendanceTest {

    private val basdat = weekly(1, "Basis Data", DayOfWeek.TUESDAY, "08:00", "09:40", "Ruang 401")
    private val jarkom = weekly(2, "Jaringan Komputer", DayOfWeek.TUESDAY, "13:00", "14:40", "Ruang 305")
    private val lab = weekly(3, "Praktikum Jarkom", DayOfWeek.THURSDAY, "13:00", "15:00", "Lab 3B")
    private val table = Timetable(listOf(basdat, jarkom, lab))

    /** Four weeks have passed. */
    private val now: LocalDateTime = feb(1).atTime(10, 0)

    private fun World.session(classId: Long, day: LocalDate) = agenda.first { it.id == sessionId(classId, day) }
    private fun World.miss(classId: Long, day: LocalDate) = miss(session(classId, day))
    private fun World.miss(event: Event) = save(now().missing(event))
    private fun World.now() = Agenda(agenda, table)

    /** "2 of 4" for each course. */
    private fun World.count(at: LocalDateTime = now): Map<String, String> =
        Agenda(agenda, table).attendance(at).associate { it.course to "${it.missed} of ${it.held}" }

    @Test
    fun `everybody was there until they say something else`() {
        val world = World(table)
        assertEquals(
            mapOf("Basis Data" to "0 of 4", "Jaringan Komputer" to "0 of 4", "Praktikum Jarkom" to "0 of 4"),
            world.count(),
        )
        world.miss(1, jan(5))
        world.miss(1, jan(19))
        assertEquals("2 of 4", world.count().getValue("Basis Data"))
        // The lab of a course has a rule of its own on most campuses.
        assertEquals("0 of 4", world.count().getValue("Praktikum Jarkom"))

        // Taking it back leaves nothing behind.
        world.save(Agenda(world.agenda, world.table).reopening(world.session(1, jan(5))))
        assertEquals(listOf(jan(19)), world.saved.map { it.date })
        assertEquals("1 of 4", world.count().getValue("Basis Data"))
    }

    @Test
    fun `only what was held counts, from the moment that it is over`() {
        val world = World(table)
        assertEquals("0 of 0", world.count(jan(5).atTime(9, 39)).getValue("Basis Data"))
        assertEquals("0 of 1", world.count(jan(5).atTime(9, 40)).getValue("Basis Data"))

        world.save(Agenda(world.agenda, table).cancelling(world.session(1, jan(12))))
        assertEquals("0 of 3", world.count().getValue("Basis Data"))
        world.table = table.copy(breaks = listOf(Break(jan(18), jan(23))))
        assertEquals("0 of 2", world.count().getValue("Basis Data"))
        assertEquals(emptyMap<String, String>(), World(Timetable()).count())
    }

    @Test
    fun `it only counts in words what was missed`() {
        fun course(held: Int, missed: Int): Attendance {
            val all = List(held) { if (it < missed) Presence.MISSED else Presence.ATTENDED } +
                Presence.CANCELLED + Presence.AHEAD
            return Attendance(1, "Basis Data", null, all.map { Session(basdat.sessionOn(feb(2)), it) })
        }
        assertEquals("2 dari 5 tidak masuk", course(5, 2).words)
        assertEquals("Basis Data, 2 dari 5 tidak masuk", course(5, 2).spoken)
        assertEquals("" to "Basis Data, masuk 5 dari 5 kelas", course(5, 0).run { words to spoken })
        assertEquals("" to "Basis Data, belum ada kelas", course(0, 0).run { words to spoken })
        assertEquals("3 dari 34 kelas tidak masuk", listOf(course(29, 0), course(5, 3)).words())
        assertEquals("", listOf(course(29, 0)).words())
    }

    @Test
    fun `a course with two classes a week is one course, and an extra class belongs to it`() {
        val friday = weekly(4, "basis data", DayOfWeek.FRIDAY, "08:00", "09:40", "Ruang 401")
        val extra = Event(1, "Kelas pengganti Basis Data", Kind.CLASS, "Basis Data", jan(9), LocalTime.of(9, 0))
        val extraLab = Event(2, "Praktikum pengganti Jarkom", Kind.CLASS, "Jarkom", jan(9), LocalTime.of(13, 0))
        val quiz = Event(3, "Kuis Basis Data", Kind.EXAM, "Basis Data", jan(11), LocalTime.of(17, 0))
        val guest = Event(4, "Kuliah umum", Kind.CLASS, date = jan(13), start = LocalTime.of(9, 0))
        val world = World(Timetable(listOf(basdat, jarkom, lab, friday)), listOf(extra, extraLab, quiz, guest))
        world.miss(extra)
        assertEquals(
            listOf("Basis Data" to "1 of 9", "Jaringan Komputer" to "0 of 4", "Praktikum Jarkom" to "0 of 5"),
            world.count().toList(),
        )
        val agenda = Agenda(world.agenda, world.table)
        assertFalse(agenda.canBeMissed(quiz, now))
        assertFalse(agenda.canBeMissed(guest, now))
    }

    @Test
    fun `the courses stand in the order of the week, whatever was missed`() {
        val monday = weekly(4, "Statistika", DayOfWeek.MONDAY, "13:00", "14:40", "305")
        val world = World(Timetable(listOf(lab, jarkom, basdat, monday)))
        world.miss(3, jan(7))
        val courses = Agenda(world.agenda, world.table).attendance(now)
        assertEquals(listOf(4L, 1L, 2L, 3L), courses.map { it.classId })
        assertEquals("Praktikum Jarkom" to 1, courses.last().let { it.course to it.missed })
    }

    @Test
    fun `the page of a course has its classes and what is coming for it`() {
        val friday = weekly(4, "Basis Data", DayOfWeek.FRIDAY, "08:00", "09:40", "Lab 2")
        val quiz = Event(1, "Kuis basdat", Kind.EXAM, "Basis Data", feb(9), LocalTime.of(17, 0))
        val late = Event(2, "ERD Basis Data", Kind.DEADLINE, "", jan(30), LocalTime.of(23, 59))
        val essay = Event(3, "Makalah", Kind.DEADLINE, "Basis Data", feb(28), LocalTime.of(23, 59))
        val other = Event(4, "Laporan", Kind.DEADLINE, "Jaringan Komputer", feb(3), LocalTime.of(23, 59))
        val moved = basdat.sessionOn(feb(2)).copy(date = feb(6))
        val world = World(Timetable(listOf(friday, basdat, jarkom)), listOf(quiz, late, essay, other, moved))
        val agenda = Agenda(world.agenda, world.table)

        val course = checkNotNull(agenda.course(4, now))
        assertEquals("Basis Data", course.attendance.course)
        assertEquals(listOf(basdat, friday), course.classes)
        val titles = course.toRemember.map { it.event.title }
        assertEquals(listOf("ERD Basis Data", "Basis Data", "Kuis basdat", "Makalah"), titles)
        assertEquals(course, agenda.course(1, now))
        assertEquals(null, agenda.course(9, now))
        assertEquals("Basis Data", agenda.courseNameOf(quiz))
    }

    @Test
    fun `a note is about the lecture that goes on or has just ended`() {
        fun lecture(at: LocalDateTime, table: Timetable = this.table, vararg saved: Event) =
            Agenda(table.agenda(saved.toList()), table).lectureToNote(at)?.title

        assertEquals(null, lecture(jan(5).atTime(7, 59)))
        assertEquals("Basis Data", lecture(jan(5).atTime(8, 0)))
        assertEquals("Basis Data", lecture(jan(5).atTime(10, 39)))
        assertEquals(null, lecture(jan(5).atTime(10, 40)))
        // The next one has begun already.
        val early = Timetable(listOf(basdat, jarkom.copy(start = LocalTime.of(10, 0))))
        assertEquals("Jaringan Komputer", lecture(jan(5).atTime(10, 5), early))
        val cancelled = basdat.sessionOn(jan(5)).copy(state = State.CANCELLED)
        assertEquals(null, lecture(jan(5).atTime(8, 30), table, cancelled))
        val futsal = weekly(4, "Latihan futsal", DayOfWeek.WEDNESDAY, "19:00", "21:00", "GOR").copy(kind = Kind.OTHER)
        assertEquals(null, lecture(jan(6).atTime(20, 0), Timetable(listOf(basdat, futsal))))
    }

    @Test
    fun `on the page of a course a note is about the lecture of that one, also when the next one has begun`() {
        val early = Timetable(listOf(basdat, jarkom.copy(start = LocalTime.of(10, 0))))
        val agenda = Agenda(early.agenda(emptyList()), early)
        fun lecture(course: String, hour: Int) = agenda.lectureToNote(jan(5).atTime(hour, 5), course)?.title

        assertEquals("Basis Data", lecture("basis data", 10))
        assertEquals("Jaringan Komputer", lecture("Jaringan Komputer", 10))
        assertEquals(null, lecture("Basis Data", 11))
        assertEquals(null, lecture("Statistika", 10))
    }

    @Test
    fun `an entry leads to its course, whatever it is called there`() {
        val quiz = Event(1, "Kuis basdat", Kind.EXAM, "basdat", feb(9), LocalTime.of(17, 0))
        val meeting = Event(2, "Rapat himpunan", Kind.MEETING, "", feb(9), LocalTime.of(19, 0))
        val world = World(table, listOf(quiz, meeting))
        world.miss(1, jan(5))
        val agenda = Agenda(world.agenda, table)
        assertEquals("Basis Data" to "1 dari 4 tidak masuk", agenda.attendanceOf(quiz, now)?.run { course to words })
        assertEquals(1L, agenda.attendanceOf(world.session(1, jan(12)), now)?.classId)
        assertEquals(null, agenda.attendanceOf(meeting, now))
    }

    @Test
    fun `how a class is every week`() {
        assertEquals("Selasa 08.00 sampai 09.40, Ruang 401", basdat.inWords())
        assertEquals("Selasa 08.00", basdat.copy(end = null, place = "").inWords())
        assertEquals("Selasa jam ke-3, online", basdat.copy(
            start = null, end = null, timeWords = "jam ke-3", place = "", link = "https://zoom.us/j/1",
        ).inWords())
        assertEquals("Selasa", basdat.copy(start = null, end = null, place = "").inWords())
    }

    @Test
    fun `it counts from the first day of this term`() {
        val old = weekly(1, "Kalkulus", DayOfWeek.MONDAY, "08:00", "09:40", "201")
            .copy(firstDay = LocalDate.of(2026, 9, 7), lastDay = jan(3))
        val world = World(Timetable(listOf(old, basdat.copy(id = 2))))
        assertEquals(mapOf("Basis Data" to "0 of 4"), world.count())
        // Until then the result of the last one stays.
        val before = World(Timetable(listOf(old)))
        assertEquals("0 of 17", before.count().getValue("Kalkulus"))
    }

    @Test
    fun `only what has begun and belongs to a course can be missed`() {
        val futsal = weekly(4, "Latihan futsal", DayOfWeek.WEDNESDAY, "19:00", "21:00", "GOR").copy(kind = Kind.OTHER)
        val world = World(Timetable(listOf(basdat, futsal)))
        fun canBeMissed(event: Event) = Agenda(world.agenda, world.table).canBeMissed(event, now)

        assertTrue(canBeMissed(world.session(1, jan(26))))
        val agenda = Agenda(world.agenda, world.table)
        assertFalse(agenda.canBeMissed(world.session(1, jan(26)), jan(26).atTime(7, 59)))
        assertTrue(agenda.canBeMissed(world.session(1, jan(26)), jan(26).atTime(8, 0)))
        assertFalse(canBeMissed(world.session(1, feb(2))))
        assertFalse(canBeMissed(world.session(4, jan(6))))
        world.save(Agenda(world.agenda, world.table).cancelling(world.session(1, jan(12))))
        assertFalse(canBeMissed(world.session(1, jan(12))))
    }

    @Test
    fun `with another day or hour a missed class is held again`() {
        val friday = change("basdat", on(SaidWeekday.FRIDAY, Relative.THIS), on(SaidWeekday.TUESDAY), "10:00")
        val message = "Kelas basdat Selasa kemarin diganti Jumat ini jam 10"
        val world = World(table)
        world.miss(1, jan(5))
        val sheet = world.sheet(message, friday, now = jan(6).atTime(9, 0))
        world.save(sheet.pickEntries(0, setOf(sessionId(1, jan(5)))))
        assertEquals(State.ACTIVE, world.session(1, jan(5)).state)
        assertEquals(jan(8), world.session(1, jan(5)).date)

        // The same in the form. What has nothing to do with when it is keeps the mark.
        val missed = basdat.sessionOn(jan(5)).copy(state = State.MISSED)
        assertEquals(State.ACTIVE, missed.toForm().copy(date = jan(8)).toEvent(missed)?.state)
        assertEquals(State.MISSED, missed.toForm().copy(note = "ERD").toEvent(missed)?.state)
        val extra = Event(id = 9, title = "Kelas pengganti Basdat", kind = Kind.CLASS, date = jan(8))
            .copy(state = State.MISSED)
        assertEquals(State.MISSED, extra.toForm().copy(place = "Lab 2").toEvent(extra)?.state)
        assertEquals(State.ACTIVE, extra.toForm().copy(kind = Kind.MEETING).toEvent(extra)?.state)
        val more = FoundItem(
            kind = Kind.CLASS, title = "Basis Data", course = "Basis Data", date = SaidDate(relative = Relative.TODAY),
            note = "materi ERD",
        )
        val evening = World(table).also { it.miss(1, jan(5)) }
        evening.save(evening.sheet("Basis Data hari ini: materi ERD", more, now = jan(5).atTime(20, 0)))
        assertEquals("materi ERD" to State.MISSED, evening.session(1, jan(5)).let { it.note to it.state })
    }

    @Test
    fun `the timetable of the next term does not take this one away before it is over`() {
        val may = { day: Int -> LocalDate.of(2027, 5, day) }
        val again = basdat.copy(id = 4, firstDay = may(3), lastDay = LocalDate.of(2027, 8, 22))
        val pemweb = again.copy(id = 5, name = "Pemweb", weekday = DayOfWeek.FRIDAY)
        val both = Timetable(table.until(may(3)).classes + again + pemweb)
        val makeUp = Event(1, "Kelas pengganti Basdat", Kind.CLASS, date = LocalDate.of(2027, 4, 30))
        val retake = Event(2, "Kelas pengganti Basdat", Kind.CLASS, date = may(5))
        val world = World(both, listOf(makeUp, retake))
        world.miss(1, jan(5))

        val april = LocalDate.of(2027, 4, 20).atTime(7, 0)
        assertEquals(listOf("Basis Data", "Jaringan Komputer", "Praktikum Jarkom"), world.count(april).keys.toList())
        assertEquals("1 of 15", world.count(april).getValue("Basis Data"))

        // Between the two it is about the new one already, also for the course that is taken once more.
        assertEquals(mapOf("Basis Data" to "0 of 0", "Pemweb" to "0 of 0"), world.count(may(1).atTime(7, 0)))
        assertEquals(mapOf("Basis Data" to "0 of 1", "Pemweb" to "0 of 0"), world.count(may(4).atTime(12, 0)))
        assertEquals("0 of 2", world.count(may(6).atTime(7, 0)).getValue("Basis Data"))

        // The page of a course is about the term in which it was opened.
        val agenda = Agenda(world.agenda, both)
        assertEquals("1 dari 17 tidak masuk", agenda.course(1, may(10).atTime(7, 0))?.attendance?.words)
        assertEquals("Pemweb", agenda.attendanceOf(world.agenda.first { it.classId == 5L }, april)?.course)
        assertEquals(listOf(1L, 4L), listOf(makeUp, retake).map { agenda.attendanceOf(it, april)?.classId })
    }

    @Test
    fun `in the weeks of the exams the count is still there, also when the next timetable is saved`() {
        val august = LocalDate.of(2027, 8, 30)
        val next = basdat.copy(id = 4, name = "Kalkulus", firstDay = august, lastDay = august.plusWeeks(16))
        val world = World(table + next)
        world.miss(1, jan(5))
        val both = world.table
        fun courses(day: LocalDate) =
            Agenda(world.agenda, both).attendance(day.atTime(7, 0)).associate { it.course to it.missed }

        val old = mapOf("Basis Data" to 1, "Jaringan Komputer" to 0, "Praktikum Jarkom" to 0)
        assertEquals(old, courses(april(26)))
        assertEquals(old, courses(LocalDate.of(2027, 5, 14)))
        // Closer to the new term it is about that one.
        assertEquals(mapOf("Kalkulus" to 0), courses(LocalDate.of(2027, 8, 1)))
    }

    @Test
    fun `a class that somebody adds later was held since the first day of the term`() {
        fun form(name: String) = EventForm(
            kind = Kind.CLASS, title = name, start = LocalTime.of(9, 20), end = LocalTime.of(11, 0),
            isWeekly = true, weekdays = setOf(DayOfWeek.MONDAY),
        )
        val world = World(Timetable())
        fun agenda() = Agenda(world.agenda, world.table)
        fun held() = agenda().attendance(feb(16).atTime(20, 0)).associate { it.course to it.held }

        // The app only begins to count on the day of the first one, until somebody corrects the term.
        world.save(agenda().adding(form("Statistika"), feb(15)))
        world.save(agenda().adding(form("Basis Data"), feb(16)))
        assertEquals(mapOf("Statistika" to 1, "Basis Data" to 1), held())
        world.save(agenda().during(Term(jan(4), april(25)), feb(16)))
        world.save(agenda().adding(form("PBO"), feb(16)))
        assertEquals(mapOf("Statistika" to 7, "Basis Data" to 7, "PBO" to 7), held())
    }

    @Test
    fun `a lecture and its lab keep their own entries`() {
        val lecture = weekly(1, "Basis Data", DayOfWeek.MONDAY, "08:00", "09:40", "401")
        val both = Timetable(listOf(lecture, lecture.copy(id = 2, name = "Praktikum Basis Data")))
        fun courseOf(title: String, course: String = "") =
            both.courseOf(Event(9, title, Kind.DEADLINE, course, jan(20)))?.name

        for (title in listOf("Tugas 4", "Laporan bab 2", "UTS", "Pertemuan tambahan")) {
            for (name in listOf("Basis Data", "Praktikum Basis Data")) assertEquals(title, name, courseOf(title, name))
        }
        // A message calls the course "Basis Data" for both of them, and then the title tells it.
        for (title in listOf("Praktikum pengganti Basis Data", "Ujian praktikum Basis Data", "Laporan praktikum")) {
            assertEquals(title, "Praktikum Basis Data", courseOf(title, "Basis Data"))
        }
        assertEquals("Praktikum Basis Data", courseOf("Lab basdat pengganti", "basdat"))
        assertEquals("Basis Data", courseOf("Kelas pengganti basdat", "basdat"))
        assertEquals("Basis Data", courseOf("UTS Basis Data"))
        assertEquals("Praktikum Basis Data", courseOf("Laporan praktikum basdat"))

        val extra = Event(7, "Pertemuan tambahan", Kind.CLASS, "Praktikum Basis Data", jan(19))
        val world = World(both, listOf(extra.copy(state = State.MISSED)))
        assertEquals("1 of 5", world.count(jan(27).atTime(9, 0)).getValue("Praktikum Basis Data"))
        assertEquals("0 of 4", world.count(jan(27).atTime(9, 0)).getValue("Basis Data"))
    }

    @Test
    fun `two terms that share a few days are counted apart`() {
        // The first day of the new term was corrected to an earlier one.
        val end = LocalDate.of(2027, 4, 25)
        val old = basdat.copy(lastDay = jan(31))
        val changed = basdat.copy(name = "Basis Data Lanjut", firstDay = feb(1))
        val new = weekly(4, "Basis Data", DayOfWeek.FRIDAY, "08:00", "09:40", "Ruang 401")
            .copy(firstDay = end.minusDays(2), lastDay = LocalDate.of(2027, 8, 15))
        val both = Timetable(listOf(old, changed, new))
        val agenda = Agenda(both.agenda(emptyList()), both)
        fun courses(day: LocalDate) = agenda.attendance(day.atTime(7, 0)).associate { it.course to it.held }

        assertEquals(mapOf("Basis Data Lanjut" to 16), courses(end.minusDays(3)))
        assertEquals(mapOf("Basis Data Lanjut" to 16, "Basis Data" to 1), courses(end))
        assertEquals(mapOf("Basis Data" to 1), courses(end.plusDays(1)))
        val may = LocalDate.of(2027, 5, 1).atTime(7, 0)
        assertEquals(listOf(16, 2), listOf(1L, 4L).map { agenda.course(it, may)?.attendance?.held })
    }

    @Test
    fun `a class that begins after the term is there without a session`() {
        // Its term was made shorter after it was added.
        val late = lab.copy(firstDay = LocalDate.of(2027, 5, 6))
        val short = Timetable(listOf(basdat, late))
        for (day in listOf(jan(1), feb(1), short.term!!.lastDay, LocalDate.of(2027, 5, 1), LocalDate.of(2027, 6, 1))) {
            val agenda = Agenda(short.agenda(emptyList()), short)
            val now = day.atTime(10, 0)
            assertEquals("$day", listOf("Basis Data", "Praktikum Jarkom"), agenda.attendance(now).map { it.course })
            assertEquals("$day", 0, agenda.course(3, now)?.attendance?.sessions?.size)
        }
    }

    @Test
    fun `a class that is held before the first day of the term counts as well`() {
        val world = World(table)
        val first = world.session(1, jan(5))
        val form = Agenda(world.agenda, table).formFor(first).copy(date = jan(2))
        world.save(Agenda(world.agenda, table).changing(first, form))
        assertEquals("0 of 4", world.count().getValue("Basis Data"))
    }

    @Test
    fun `the marks stay when the class is corrected or changes for good`() {
        fun World.correct(change: EventForm.() -> EventForm) {
            val weekly = table.classes.first { it.id == 1L }
            save(Agenda(agenda, table).changingClass(weekly, weekly.toForm().change(), feb(1)))
        }
        val world = World(table)
        world.miss(1, jan(5))
        world.miss(1, jan(19))
        world.correct { copy(place = "Lab 2", start = LocalTime.of(9, 0), end = LocalTime.of(10, 40)) }
        assertEquals("2 of 4", world.count().getValue("Basis Data"))
        assertEquals("Lab 2" to LocalTime.of(9, 0), world.session(1, jan(5)).let { it.place to it.start })

        // The timetable had the wrong day all along. In those weeks they were not there either way.
        world.correct { copy(weekdays = setOf(DayOfWeek.WEDNESDAY)) }
        assertEquals("2 of 4", world.count().getValue("Basis Data"))
        assertEquals(listOf(jan(6), jan(20)), world.saved.map { it.date })

        val good = change("basdat", on(SaidWeekday.FRIDAY, Relative.NEXT_WEEK), start = "10:00", weekly = true)
        world.save(world.sheet("Mulai minggu depan basdat hari Jumat jam 10", good, now = now))
        assertEquals("2 of 4", world.count().getValue("Basis Data"))
    }

    @Test
    fun `the mark stays when the missed class itself was different and becomes as every week`() {
        fun missedInLab() = World(table).also { world ->
            val session = world.session(1, jan(5))
            val form = world.now().formFor(session).copy(place = "Lab 2")
            world.save(world.now().changing(session, form))
            world.miss(1, jan(5))
        }
        fun World.sayForGood(change: EventForm.() -> EventForm) {
            val session = session(1, jan(5))
            save(now().changing(session, now().formFor(session).copy(isWeekly = true).change()))
        }
        val forGood = missedInLab().apply { sayForGood { this } }
        assertEquals("Lab 2", forGood.session(1, jan(12)).place)
        val later = missedInLab().apply { sayForGood { copy(start = LocalTime.of(9, 0), end = LocalTime.of(10, 40)) } }
        val back = missedInLab().apply { sayForGood { copy(place = basdat.place) } }
        val restored = missedInLab().apply { save(now().deleting(session(1, jan(5)))) }
        for (world in listOf(forGood, later, back, restored)) {
            assertEquals("1 of 4", world.count().getValue("Basis Data"))
            assertTrue(world.table.isRegular(world.session(1, jan(5))))
        }

        // It was missed at another hour. As every week again it is another class, and nobody has said anything of that.
        val evening = World(table)
        val session = evening.session(1, jan(5))
        val form = evening.now().formFor(session).copy(start = LocalTime.of(18, 0), end = null)
        evening.save(evening.now().changing(session, form))
        evening.miss(1, jan(5))
        assertEquals("1 of 4", evening.count().getValue("Basis Data"))
        evening.save(evening.now().deleting(evening.session(1, jan(5))))
        assertEquals("0 of 4", evening.count().getValue("Basis Data"))
    }

    @Test
    fun `a missed class is grey, says so, and is as every week for everything else`() {
        val missed = basdat.sessionOn(jan(5)).copy(state = State.MISSED, savedAt = jan(5).atTime(20, 0))
        assertTrue(table.isRegular(missed))
        assertFalse(table.isRegular(missed.copy(place = "Lab 2")))
        val line = listOf(missed).byDay(jan(5), jan(5), table).getValue(jan(5)).single()
        assertEquals(Look.PAST, table.lookOf(line, now))
        assertEquals(emptyList<DayLine>(), table.special(listOf(line)))
        assertEquals("Tidak masuk", line.text().extra)
        assertEquals("Basis Data, 08.00 sampai 09.40, Ruang 401, Tidak masuk", line.text().spoken)
        // Where it was before it moved, the way to the new day matters more.
        val moved = missed.copy(date = jan(8), movedFrom = jan(5))
        val old = listOf(moved).byDay(jan(5), jan(5), table).getValue(jan(5)).single()
        assertEquals("Pindah ke Jumat 8, 08.00", old.text().extra)
    }
}
