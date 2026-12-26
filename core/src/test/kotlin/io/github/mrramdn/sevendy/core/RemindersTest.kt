package io.github.mrramdn.sevendy.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemindersTest {

    private val friday = LocalDate.of(2027, 1, 8)
    private val eveningBefore = LocalDateTime.of(2027, 1, 7, 19, 0)

    private fun event(
        title: String,
        start: LocalTime?,
        date: LocalDate = friday,
        kind: Kind = Kind.CLASS,
        savedAt: LocalDateTime? = null,
    ) = Event(title = title, kind = kind, date = date, start = start, savedAt = savedAt)

    @Test
    fun `the evening before and one hour before the start`() {
        val event = event("Kelas Jarkom", LocalTime.of(13, 0))
        assertEquals(listOf(eveningBefore, LocalDateTime.of(2027, 1, 8, 12, 0)), Reminders.times(event))
    }

    @Test
    fun `without an hour the second one comes at seven in the morning`() {
        val event = event("Kelas Jarkom", null)
        assertEquals(listOf(eveningBefore, LocalDateTime.of(2027, 1, 8, 7, 0)), Reminders.times(event))
    }

    @Test
    fun `without an hour and saved after seven it comes in the afternoon`() {
        val sevenOnTheDay = LocalDateTime.of(2027, 1, 8, 7, 0)
        val afternoon = listOf(LocalDateTime.of(2027, 1, 8, 17, 0))
        assertEquals(afternoon, Reminders.times(event("Rapat", null, savedAt = sevenOnTheDay)))
        assertEquals(afternoon, Reminders.times(event("Rapat", null, savedAt = sevenOnTheDay.plusHours(3))))
        val beforeSeven = event("Rapat", null, savedAt = sevenOnTheDay.minusMinutes(1))
        assertEquals(listOf(sevenOnTheDay), Reminders.times(beforeSeven))
        assertEquals(emptyList<LocalDateTime>(), Reminders.times(event("Rapat", null, savedAt = friday.atTime(17, 0))))
    }

    @Test
    fun `an hour before a start just after midnight is on the day before`() {
        val event = event("Nonton bareng", LocalTime.of(0, 30))
        assertEquals(listOf(eveningBefore, LocalDateTime.of(2027, 1, 7, 23, 30)), Reminders.times(event))
    }

    @Test
    fun `saved after the evening reminder`() {
        val event = event("Kelas Jarkom", LocalTime.of(13, 0), savedAt = LocalDateTime.of(2027, 1, 7, 20, 0))
        assertEquals(listOf(LocalDateTime.of(2027, 1, 8, 12, 0)), Reminders.times(event))
    }

    @Test
    fun `saved at the very moment of the evening reminder`() {
        val event = event("Kelas Jarkom", LocalTime.of(13, 0), savedAt = eveningBefore)
        assertEquals(listOf(LocalDateTime.of(2027, 1, 8, 12, 0)), Reminders.times(event))
    }

    @Test
    fun `due includes the last moment and not the first`() {
        val event = event("Kelas Jarkom", LocalTime.of(13, 0))
        val due = listOf(DueReminder(event, eveningBefore, true))
        assertEquals(due, Reminders.due(listOf(event), eveningBefore.minusMinutes(1), eveningBefore))
        assertEquals(
            emptyList<DueReminder>(),
            Reminders.due(listOf(event), eveningBefore, eveningBefore.plusMinutes(1)),
        )
    }

    @Test
    fun `when both are due only the later one is given`() {
        val event = event("Kelas Jarkom", LocalTime.of(13, 0))
        val due = Reminders.due(
            listOf(event),
            LocalDateTime.of(2027, 1, 7, 18, 0),
            LocalDateTime.of(2027, 1, 8, 12, 30),
        )
        assertEquals(listOf(DueReminder(event, LocalDateTime.of(2027, 1, 8, 12, 0), false)), due)
    }

    @Test
    fun `an evening reminder that is late still comes`() {
        val event = event("Kelas Jarkom", LocalTime.of(13, 0))
        val due = Reminders.due(
            listOf(event),
            LocalDateTime.of(2027, 1, 7, 18, 0),
            LocalDateTime.of(2027, 1, 8, 6, 0),
        )
        assertEquals(listOf(DueReminder(event, eveningBefore, true)), due)
    }

    @Test
    fun `an event that is already over is left out`() {
        val event = event("Kelas Jarkom", LocalTime.of(13, 0))
        val due = Reminders.due(
            listOf(event),
            LocalDateTime.of(2027, 1, 7, 18, 0),
            LocalDateTime.of(2027, 1, 8, 15, 0),
        )
        assertEquals(emptyList<DueReminder>(), due)
    }

    @Test
    fun `sorted by time and then by title`() {
        val jarkom = event("Kelas Jarkom", LocalTime.of(13, 0))
        val basdat = event("Kelas Basdat", LocalTime.of(10, 0))
        val lateMeeting = event("Rapat himpunan", LocalTime.of(20, 30), date = LocalDate.of(2027, 1, 7))
        val due = Reminders.due(
            listOf(lateMeeting, jarkom, basdat),
            LocalDateTime.of(2027, 1, 7, 18, 0),
            LocalDateTime.of(2027, 1, 7, 19, 30),
        )
        assertEquals(listOf(basdat, jarkom, lateMeeting), due.map { it.event })
    }

    @Test
    fun `the next alarm is the earliest one that is still to come`() {
        val jarkom = event("Kelas Jarkom", LocalTime.of(13, 0))
        val meeting = event("Rapat himpunan", LocalTime.of(17, 0), date = LocalDate.of(2027, 1, 7))
        val events = listOf(jarkom, meeting)
        assertEquals(LocalDateTime.of(2027, 1, 6, 19, 0), Reminders.next(events, LocalDateTime.of(2027, 1, 6, 9, 0)))
        assertEquals(LocalDateTime.of(2027, 1, 7, 16, 0), Reminders.next(events, LocalDateTime.of(2027, 1, 6, 19, 0)))
        assertEquals(eveningBefore, Reminders.next(events, LocalDateTime.of(2027, 1, 7, 16, 0)))
    }

    @Test
    fun `no alarm when nothing is left`() {
        val event = event("Kelas Jarkom", LocalTime.of(13, 0))
        assertNull(Reminders.next(listOf(event), LocalDateTime.of(2027, 1, 8, 12, 0)))
        assertNull(Reminders.next(emptyList(), eveningBefore))
    }

    private fun deadline(hour: Int, minute: Int, savedAt: LocalDateTime? = null): List<LocalDateTime> =
        Reminders.times(event("Tugas 3", LocalTime.of(hour, minute), kind = Kind.DEADLINE, savedAt = savedAt))

    @Test
    fun `a deadline is reminded four hours before`() {
        assertEquals(listOf(eveningBefore, friday.atTime(20, 0)), deadline(23, 59))
        assertEquals(listOf(eveningBefore, friday.atTime(8, 0)), deadline(12, 0))
        assertEquals(listOf(eveningBefore, friday.atTime(13, 30)), deadline(17, 30))
        // Only an hour in .59 is a full hour in other words.
        assertEquals(listOf(eveningBefore, friday.atTime(19, 58)), deadline(23, 58))
    }

    @Test
    fun `a deadline in the morning is reminded at seven when an hour is left`() {
        assertEquals(listOf(eveningBefore, friday.atTime(7, 0)), deadline(10, 0))
        assertEquals(listOf(eveningBefore, friday.atTime(7, 0)), deadline(8, 0))
        assertEquals(listOf(eveningBefore, friday.atTime(7, 0)), deadline(7, 59))
        assertEquals(listOf(eveningBefore), deadline(7, 30))
        assertEquals(listOf(eveningBefore), deadline(0, 0))
    }

    @Test
    fun `a deadline that was saved late is reminded one hour before`() {
        assertEquals(listOf(friday.atTime(20, 0)), deadline(23, 59, savedAt = friday.atTime(19, 59)))
        assertEquals(listOf(friday.atTime(23, 0)), deadline(23, 59, savedAt = friday.atTime(20, 0)))
        assertEquals(listOf(friday.atTime(23, 0)), deadline(23, 59, savedAt = friday.atTime(20, 30)))
        assertEquals(emptyList<LocalDateTime>(), deadline(23, 59, savedAt = friday.atTime(23, 0)))
        assertEquals(emptyList<LocalDateTime>(), deadline(8, 0, savedAt = friday.atTime(7, 0)))
        assertEquals(emptyList<LocalDateTime>(), deadline(7, 30, savedAt = friday.atTime(6, 0)))
    }

    @Test
    fun `a deadline without an hour is reminded like anything else`() {
        val event = event("Tugas 3", null, kind = Kind.DEADLINE)
        assertEquals(listOf(eveningBefore, friday.atTime(7, 0)), Reminders.times(event))
    }

    @Test
    fun `a deadline of high priority has one more reminder, and one of low priority only the first`() {
        val task = event("Laporan", LocalTime.of(23, 59), kind = Kind.DEADLINE)
        val atEight = friday.atTime(20, 0)
        fun times(priority: Priority, savedAt: LocalDateTime? = null) =
            Reminders.times(task.copy(priority = priority, savedAt = savedAt))

        val threeBefore = LocalDate.of(2027, 1, 5).atTime(19, 0)
        assertEquals(listOf(threeBefore, eveningBefore, atEight), times(Priority.HIGH))
        assertEquals(listOf(eveningBefore, atEight), times(Priority.HIGH, savedAt = threeBefore))
        assertEquals(listOf(eveningBefore, atEight), times(Priority.MEDIUM))
        assertEquals(listOf(eveningBefore), times(Priority.LOW))
        // When that evening is over it still gets one.
        assertEquals(listOf(atEight), times(Priority.LOW, savedAt = eveningBefore))

        val high = task.copy(priority = Priority.HIGH)
        val due = Reminders.due(listOf(high), after = threeBefore.minusHours(1), until = threeBefore).single()
        assertTrue(due.eveningBefore)
        // Still true when it is only read on the next day.
        assertEquals("Paling telat Jumat 8 Januari 23.59.", Wording.notificationText(due, threeBefore.toLocalDate()))
        assertEquals("Jumat 8 Januari", Wording.eveningTitle(friday, threeBefore.toLocalDate()))
    }

    @Test
    fun `only an active entry is reminded`() {
        val event = event("Tugas 3", LocalTime.of(23, 59), kind = Kind.DEADLINE)
        for (state in listOf(State.DONE, State.CANCELLED)) {
            val others = listOf(event.copy(state = state))
            assertEquals(emptyList<LocalDateTime>(), Reminders.times(others.single()))
            assertNull(Reminders.next(others, eveningBefore.minusDays(1)))
            assertEquals(emptyList<DueReminder>(), Reminders.due(others, eveningBefore.minusDays(1), eveningBefore))
        }
    }

    @Test
    fun `the evening reminders for one day are one notification`() {
        val meeting = event("Rapat himpunan", null).copy(timeWords = "ba'da Isya")
        val task = event("Tugas 3", LocalTime.of(23, 59), kind = Kind.DEADLINE)
        val jarkom = event("Kuis Jarkom", LocalTime.of(8, 0))
        val due = Reminders.due(listOf(meeting, task, jarkom), eveningBefore.minusHours(1), eveningBefore)
        assertEquals(listOf(Notice.Evening(friday, listOf(jarkom, task, meeting))), Reminders.notices(due))
    }

    @Test
    fun `one evening reminder and those of the day itself stay on their own`() {
        val jarkom = DueReminder(event("Kuis Jarkom", LocalTime.of(8, 0)), eveningBefore, true)
        val nextDay = event("Kelas PBO", LocalTime.of(8, 0), date = friday.plusDays(1))
        val pbo = DueReminder(nextDay, eveningBefore.plusDays(1), true)
        val first = DueReminder(event("Kelas Basdat", LocalTime.of(13, 0)), friday.atTime(12, 0), false)
        val second = DueReminder(event("Rapat", LocalTime.of(13, 0)), friday.atTime(12, 0), false)
        val due = listOf(jarkom, first, second, pbo)
        assertEquals(due.map { Notice.One(it) }.toSet(), Reminders.notices(due).toSet())
        assertEquals(emptyList<Notice>(), Reminders.notices(emptyList()))
    }

    // Classes that are held as every week.

    private val weekly = WeeklyClass(
        id = 1, name = "Basis Data", weekday = DayOfWeek.FRIDAY, start = LocalTime.of(13, 20),
        end = LocalTime.of(15, 0), firstDay = friday, lastDay = friday.plusWeeks(15),
    )
    private val rules = ReminderRules(Timetable(listOf(weekly)))
    private val session = weekly.sessionOn(friday)

    @Test
    fun `an ordinary class is reminded a quarter of an hour before, and not the evening before`() {
        assertEquals(listOf(friday.atTime(13, 5)), Reminders.times(session, rules))
        assertEquals(emptyList<LocalDateTime>(), Reminders.times(session, rules.copy(remindsOfClasses = false)))
    }

    @Test
    fun `an ordinary class without an hour is reminded at seven in the morning`() {
        val open = weekly.copy(start = null, end = null)
        val rules = ReminderRules(Timetable(listOf(open)), looksAtDistance = true)
        val session = open.sessionOn(friday)
        assertEquals(listOf(friday.atTime(7, 0)), Reminders.times(session, rules))
        assertEquals(friday.atTime(7, 0), Reminders.next(listOf(session), eveningBefore, rules))
        assertEquals(emptyList<LocalDateTime>(), Reminders.times(session, rules.copy(remindsOfClasses = false)))
    }

    @Test
    fun `a class that is not as every week is reminded like an exam`() {
        val moved = session.copy(place = "Lab 2")
        assertEquals(listOf(eveningBefore, friday.atTime(12, 20)), Reminders.times(moved, rules))
        val silent = rules.copy(remindsOfClasses = false)
        assertEquals(listOf(eveningBefore, friday.atTime(12, 20)), Reminders.times(moved, silent))
    }

    @Test
    fun `an hour before a class it is time to look how far away the phone is`() {
        val looking = rules.copy(looksAtDistance = true)
        val check = friday.atTime(12, 20)
        assertEquals(check, Reminders.next(listOf(session), friday.atTime(8, 0), looking))
        assertEquals(friday.atTime(13, 5), Reminders.next(listOf(session), check, looking))

        val due = Reminders.distanceChecks(listOf(session), friday.atTime(12, 0), check, looking)
        assertEquals(listOf(DueReminder(session, check, eveningBefore = false)), due)
        assertEquals(emptyList<DueReminder>(), Reminders.distanceChecks(listOf(session), check, check, looking))
    }

    @Test
    fun `nobody has to travel to an online class, a training, or a class that is not reminded`() {
        val online = weekly.copy(link = "https://zoom.us/j/1")
        val looking = ReminderRules(Timetable(listOf(online)), looksAtDistance = true)
        val morning = friday.atTime(8, 0)
        assertEquals(friday.atTime(13, 5), Reminders.next(listOf(online.sessionOn(friday)), morning, looking))

        // The server puts the service in the place, and mostly there is no link.
        val zoom = weekly.copy(place = "Zoom")
        val withoutLink = ReminderRules(Timetable(listOf(zoom)), looksAtDistance = true)
        assertEquals(friday.atTime(13, 5), Reminders.next(listOf(zoom.sessionOn(friday)), morning, withoutLink))

        val training = weekly.copy(kind = Kind.OTHER)
        val outside = ReminderRules(Timetable(listOf(training)), looksAtDistance = true)
        assertEquals(friday.atTime(13, 5), Reminders.next(listOf(training.sessionOn(friday)), morning, outside))

        val silent = rules.copy(remindsOfClasses = false, looksAtDistance = true)
        assertNull(Reminders.next(listOf(session), morning, silent))
    }
}
