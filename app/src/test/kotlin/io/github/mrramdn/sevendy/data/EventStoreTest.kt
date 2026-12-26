package io.github.mrramdn.sevendy.data

import android.database.SQLException
import io.github.mrramdn.sevendy.core.Action
import io.github.mrramdn.sevendy.core.Agenda
import io.github.mrramdn.sevendy.core.Backup
import io.github.mrramdn.sevendy.core.Break
import io.github.mrramdn.sevendy.core.Changed
import io.github.mrramdn.sevendy.core.Changes
import io.github.mrramdn.sevendy.core.ChatText
import io.github.mrramdn.sevendy.core.Event
import io.github.mrramdn.sevendy.core.EventForm
import io.github.mrramdn.sevendy.core.FoundItem
import io.github.mrramdn.sevendy.core.Kind
import io.github.mrramdn.sevendy.core.MessageSheet
import io.github.mrramdn.sevendy.core.Note
import io.github.mrramdn.sevendy.core.Priority
import io.github.mrramdn.sevendy.core.Quotes
import io.github.mrramdn.sevendy.core.Relative
import io.github.mrramdn.sevendy.core.SaidDate
import io.github.mrramdn.sevendy.core.SaidWeekday
import io.github.mrramdn.sevendy.core.State
import io.github.mrramdn.sevendy.core.Term
import io.github.mrramdn.sevendy.core.classId
import io.github.mrramdn.sevendy.core.toForm
import io.github.mrramdn.sevendy.setFull
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** With the real database of Android. */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [35])
class EventStoreTest {

    private val monday = LocalDate.of(2027, 1, 4)
    private val store = EventStore(RuntimeEnvironment.getApplication())

    private val quiz = Event(
        title = "Kuis PBO", kind = Kind.EXAM, course = "PBO", date = monday.plusDays(1), start = LocalTime.of(10, 0),
        end = LocalTime.of(11, 40), timeWords = "", place = "Ruang 401", link = "https://s.id/a",
        bring = listOf("laptop", "KTM"), note = "Buka buku.", priority = Priority.HIGH,
        message = "kuis PBO besok jam 10",
        quotes = Quotes(title = "kuis PBO", date = "besok"), movedFrom = monday,
    )
    private val basdat = EventForm(
        kind = Kind.CLASS, title = "Basis Data", start = LocalTime.of(13, 20), end = LocalTime.of(15, 0), place = "401",
        bring = "laptop, kabel", note = "Kelas gabungan.", isWeekly = true, weekdays = setOf(DayOfWeek.MONDAY),
    )

    private fun agenda(): Agenda = runBlocking { store.agenda() }
    private fun save(changes: Changes): Written = runBlocking { checkNotNull(store.apply(changes)) }
    private fun undo(version: Int): Boolean = runBlocking { store.undo(version) }
    private fun save(note: Note): Note? = runBlocking { store.save(note) }
    private fun notes(): List<Note> = runBlocking { store.notes() }

    @Test
    fun `an entry comes back with everything that was in it`() {
        val written = save(Changes(added = listOf(quiz)))
        val saved = agenda().events.single()
        assertEquals(quiz.copy(id = saved.id, savedAt = saved.savedAt), saved)
        assertEquals(listOf(saved), written.events)
    }

    @Test
    fun `a changed entry keeps its history, and undo takes the change back`() {
        val before = save(Changes(added = listOf(quiz))).events.single()
        val after = before.copy(date = monday.plusDays(3), message = "kuisnya jadi Kamis")
        val written = save(Changes(changed = listOf(Changed(before, after))))

        val history = runBlocking { store.history(before.id) }
        assertEquals(before.date, history.single().oldDate)
        assertEquals(before.message, history.single().message)

        assertTrue(undo(written.version))
        assertEquals(before, agenda().events.single())
        assertTrue(runBlocking { store.history(before.id) }.isEmpty())
    }

    @Test
    fun `an entry that was changed elsewhere is not overwritten`() {
        val before = save(Changes(added = listOf(quiz))).events.single()
        save(Changes(changed = listOf(Changed(before, before.copy(state = State.DONE)))))
        val late = Changes(changed = listOf(Changed(before, before.copy(place = "Lab 2"))))
        assertNull(runBlocking { store.apply(late) })
        assertEquals("Ruang 401", agenda().events.single().place)
    }

    private fun byMessage(message: String): FromMessage = runBlocking { store.byMessage(message) }

    @Test
    fun `a message finds the classes that it brought or changed, each as it is at the end`() {
        save(agenda().adding(basdat, monday, "Basdat tiap Senin"))
        save(agenda().adding(basdat.copy(title = "PBO"), monday))
        save(agenda().adding(EventForm(title = "Rapat", date = monday), monday, "Basdat tiap Senin"))
        val before = agenda().timetable
        val news = before.classes.first().copy(place = "Lab 2", message = "di Lab 2", firstDay = monday.plusWeeks(1))
        save(before.changesTo(before.changedTo(news), agenda().events))

        val brought = byMessage("Basdat tiap Senin")
        assertEquals(listOf("Lab 2"), brought.classes.map { it.place })
        assertEquals(listOf("Rapat"), brought.entries.map { it.title })
        assertEquals(brought.classes, byMessage("di Lab 2").classes)
        assertTrue(byMessage("").isEmpty)
        assertTrue(byMessage("Basdat").isEmpty)
    }

    @Test
    fun `without free space nothing is written, and the next try works once there is room`() {
        val first = save(Changes(added = listOf(quiz)))
        val before = agenda()
        // More than what is still free in the file.
        val long = Changes(added = listOf(quiz.copy(title = "UTS", message = "Jangan lupa. ".repeat(1_000))))
        store.setFull(true)
        repeat(2) { assertThrows(SQLException::class.java) { runBlocking { store.apply(long) } } }
        assertEquals(before, agenda())
        assertEquals(first.version, store.version.value)

        store.setFull(false)
        val second = save(long)
        assertEquals(2, agenda().events.size)
        assertTrue(undo(second.version))
        assertEquals(before, agenda())
    }

    @Test
    fun `undo only takes back the last write`() {
        val first = save(Changes(added = listOf(quiz)))
        save(Changes(added = listOf(quiz.copy(title = "UTS"))))
        assertFalse(undo(first.version))
        assertEquals(2, agenda().events.size)
    }

    @Test
    fun `a weekly class is saved once and has all its sessions`() {
        val written = save(agenda().adding(basdat, monday))
        val agenda = agenda()
        assertEquals(16, agenda.events.size)
        assertEquals(written.classes, agenda.timetable.classes)
        assertNotNull(agenda.timetable.classes.single().savedAt)
        val form = agenda.timetable.classes.single().toForm()
        assertEquals(basdat.bring to basdat.note, form.bring to form.note)
        assertTrue(agenda.events.all { agenda.timetable.isRegular(it) })

        assertTrue(undo(written.version))
        assertTrue(agenda().events.isEmpty())
    }

    @Test
    fun `a class that a message changed for good keeps its words and the message`() {
        save(agenda().adding(basdat, monday))
        val before = agenda().timetable
        val news = before.classes.single().copy(
            start = null, timeWords = "ba'da Isya", message = "Basdat jadi ba'da Isya", firstDay = monday.plusWeeks(1),
        )
        val written = save(before.changesTo(before.changedTo(news), agenda().events))

        // Only what is new, and not the part before it that ends earlier now.
        assertEquals(news, written.classes.single().copy(savedAt = news.savedAt))
        assertEquals(listOf(monday.plusDays(6), news.lastDay), agenda().timetable.classes.map { it.lastDay })
        assertEquals(written.classes.single(), agenda().timetable.classes.last())
    }

    @Test
    fun `one session that changes becomes a row, and undo takes the row away`() {
        save(agenda().adding(basdat, monday))
        val session = agenda().events[1]
        val moved = session.copy(date = monday.plusDays(10), message = "basdat jadi Kamis")
        val written = save(Changes(changed = listOf(Changed(session, moved))))

        val agenda = agenda()
        assertEquals(16, agenda.events.size)
        val saved = agenda.events.single { !agenda.timetable.isRegular(it) }
        assertEquals(monday.plusDays(10), saved.date)
        assertEquals(1L, saved.classId)

        assertTrue(undo(written.version))
        assertEquals(session, agenda().events[1])
        assertTrue(runBlocking { store.backup() }.events.isEmpty())
    }

    @Test
    fun `back to how it is every week`() {
        save(agenda().adding(basdat, monday))
        val session = agenda().events[1]
        save(agenda().cancelling(session))
        val cancelled = agenda().events[1]
        assertEquals(State.CANCELLED, cancelled.state)

        val written = save(agenda().deleting(cancelled))
        assertEquals(session, agenda().events[1])
        assertTrue(undo(written.version))
        assertEquals(cancelled, agenda().events[1])
    }

    @Test
    fun `a class that changes for good, and a break`() {
        save(agenda().adding(basdat, monday))
        val session = agenda().events[4]
        val form = agenda().formFor(session).copy(place = "Lab 2", isWeekly = true)
        save(agenda().changing(session, form))
        assertEquals(listOf(4, 12), agenda().events.groupBy { it.place }.map { it.value.size })

        val written = save(agenda().withBreaks(listOf(Break(monday, monday.plusDays(13)))))
        assertEquals(14, agenda().events.size)
        assertTrue(undo(written.version))
        assertEquals(16, agenda().events.size)
        assertTrue(agenda().timetable.breaks.isEmpty())
    }

    /** The second session was in Lab 2 once, and now the class is there every week. */
    private fun onceAndThenForGood(): Written {
        save(agenda().adding(basdat, monday))
        val (first, second) = agenda().events
        save(agenda().changing(second, agenda().formFor(second).copy(place = "Lab 2")))
        return save(agenda().changing(first, agenda().formFor(first).copy(place = "Lab 2", isWeekly = true)))
    }

    @Test
    fun `a session that is as every week again leaves nothing behind when its class goes`() {
        onceAndThenForGood()
        assertTrue(agenda().events.all { agenda().timetable.isRegular(it) })
        save(agenda().deletingClass(1))
        assertTrue(agenda().events.isEmpty())
    }

    @Test
    fun `undo gives back what a session was before its class followed it`() {
        val written = onceAndThenForGood()
        assertTrue(undo(written.version))
        assertEquals(listOf("401", "Lab 2", "401"), agenda().events.map { it.place }.take(3))
    }

    @Test
    fun `a session that was cancelled is so again when a break over it is deleted`() {
        save(agenda().adding(basdat, monday))
        save(agenda().cancelling(agenda().events[1]))
        save(agenda().withBreaks(listOf(Break(monday.plusDays(5), monday.plusDays(12)))))
        assertTrue(agenda().events.none { it.date == monday.plusWeeks(1) })

        val withBreak = agenda()
        save(withBreak.withBreaks(emptyList()))
        assertEquals(State.CANCELLED, agenda().events[1].state)
        // While it is out of sight it is no reason to refuse that the class is deleted.
        save(agenda().withBreaks(withBreak.timetable.breaks))
        val written = save(agenda().deletingClass(1))
        assertTrue(runBlocking { store.backup() }.events.isEmpty())
        assertTrue(undo(written.version))
        assertEquals(1, runBlocking { store.backup() }.events.size)
    }

    /** The second session is in Lab 2 and hidden by a break when its class moves to another hour for good. */
    private fun changedBehindABreak(): Written {
        save(agenda().adding(basdat, monday))
        val (first, second) = agenda().events
        save(agenda().changing(second, agenda().formFor(second).copy(place = "Lab 2")))
        save(agenda().withBreaks(listOf(Break(monday.plusDays(7), monday.plusDays(12)))))
        val later = agenda().formFor(first).copy(start = LocalTime.of(15, 20), end = LocalTime.of(17, 0))
        return save(agenda().changing(first, later.copy(isWeekly = true)))
    }

    @Test
    fun `a session in a break goes along when its class changes for good`() {
        changedBehindABreak()
        save(agenda().withBreaks(emptyList()))

        val second = agenda().events[1]
        assertEquals("Lab 2" to LocalTime.of(15, 20), second.place to second.start)
    }

    @Test
    fun `undo gives back what a session in a break was`() {
        assertTrue(undo(changedBehindABreak().version))
        save(agenda().withBreaks(emptyList()))

        val second = agenda().events[1]
        assertEquals("Lab 2" to LocalTime.of(13, 20), second.place to second.start)
    }

    @Test
    fun `undo works after a class became an event and a session behind a break is as every week with that`() {
        val futsal = EventForm(
            kind = Kind.CLASS, title = "Futsal", start = LocalTime.of(16, 0), end = LocalTime.of(18, 0),
            place = "GOR A", isWeekly = true, weekdays = setOf(DayOfWeek.MONDAY),
        )
        save(agenda().adding(futsal, monday))
        val second = agenda().events[1]
        save(agenda().changing(second, agenda().formFor(second).copy(place = "GOR B")))
        save(agenda().withBreaks(listOf(Break(monday.plusDays(7), monday.plusDays(12)))))
        val before = agenda()

        val weekly = before.timetable.classes.single()
        val event = weekly.toForm().copy(kind = Kind.OTHER, place = "GOR B")
        val written = save(before.changingClass(weekly, event, monday))
        assertTrue(undo(written.version))
        assertEquals(before, agenda())
        assertEquals("GOR B", runBlocking { store.backup() }.events.single().place)
    }

    @Test
    fun `a session that a second message moves back is as every week again`() {
        save(agenda().adding(basdat, monday))
        val session = agenda().events[1]
        val thursday = session.copy(date = monday.plusDays(10), movedFrom = session.date, message = "jadi Kamis")
        save(Changes(changed = listOf(Changed(session, thursday))))

        val moved = agenda().events.single { it.id == session.id }
        val back = moved.copy(date = session.date, movedFrom = moved.date, message = "tetap Senin")
        save(Changes(changed = listOf(Changed(moved, back))))

        assertTrue(runBlocking { store.backup() }.events.isEmpty())
    }

    @Test
    fun `undo takes back a message that cancels a session and changes its class for good`() {
        save(agenda().adding(basdat, monday))
        val session = agenda().events[1]
        save(Changes(changed = listOf(Changed(session, session.copy(place = "Lab 2", message = "di Lab 2 ya")))))
        val before = agenda()

        val message = "Kelas basdat tgl 11 batal, mulai minggu depan jadi Rabu"
        val cancelled = FoundItem(
            action = Action.CANCEL, kind = Kind.CLASS, title = "Kelas basdat", course = "basdat",
            oldDate = SaidDate(day = 11),
        )
        val wednesday = SaidDate(weekday = SaidWeekday.WEDNESDAY, relative = Relative.NEXT_WEEK)
        val forGood = cancelled.copy(action = Action.CHANGE, date = wednesday, oldDate = SaidDate(), weekly = true)
        val sheet = MessageSheet(
            ChatText.clean(message, monday), listOf(cancelled, forGood), before.events, monday.atTime(10, 0),
            before.timetable,
        )
        val written = save(sheet.changes())
        assertEquals(State.CANCELLED, agenda().events.single { it.id == session.id }.state)

        assertTrue(undo(written.version))
        assertEquals(before, agenda())
        assertEquals(1, runBlocking { store.history(session.id) }.size)
    }

    @Test
    fun `a message can change one session that its class only has from then on, and undo takes that back`() {
        save(agenda().adding(basdat, monday))
        val before = agenda()
        val forGood = FoundItem(
            action = Action.CHANGE, kind = Kind.CLASS, title = "Kelas basdat", course = "basdat",
            date = SaidDate(weekday = SaidWeekday.WEDNESDAY), weekly = true,
        )
        val once = forGood.copy(
            date = SaidDate(), weekly = false, place = "Lab 2",
            oldDate = SaidDate(weekday = SaidWeekday.WEDNESDAY, relative = Relative.THIS_WEEK),
        )
        val sheet = MessageSheet(
            ChatText.clean("Mulai sekarang basdat Rabu. Rabu ini di Lab 2", monday), listOf(forGood, once),
            before.events, monday.atTime(10, 0), before.timetable,
        )
        val written = save(sheet.changes())
        val saved = agenda().events.first()
        assertEquals(monday.plusDays(2) to "Lab 2", saved.date to saved.place)
        assertEquals(DayOfWeek.WEDNESDAY to "401", agenda().events[1].let { it.date.dayOfWeek to it.place })

        assertTrue(undo(written.version))
        assertEquals(before, agenda())
        assertTrue(runBlocking { store.backup() }.events.isEmpty())
    }

    @Test
    fun `a session that was moved elsewhere stops a change of its class for good`() {
        save(agenda().adding(basdat, monday))
        val seen = agenda()
        val wednesday = seen.timetable.classes.single()
            .copy(weekday = DayOfWeek.WEDNESDAY, firstDay = monday.plusDays(7))
        val late = seen.timetable.changesTo(seen.timetable.changedTo(wednesday), seen.events)

        val session = seen.events[2]
        val moved = save(Changes(changed = listOf(Changed(session, session.copy(date = monday.plusDays(17))))))
        assertNull(runBlocking { store.apply(late) })

        val now = agenda()
        save(now.timetable.changesTo(now.timetable.changedTo(wednesday), now.events))
        assertTrue(agenda().events.none { it.id == moved.events.single().id })
    }

    @Test
    fun `the term can begin on the day a class changed for good`() {
        save(agenda().adding(basdat, monday))
        val session = agenda().events[1]
        save(agenda().changing(session, agenda().formFor(session).copy(place = "Lab 2", isWeekly = true)))

        val term = checkNotNull(agenda().timetable.term)
        save(agenda().during(Term(monday.plusDays(7), term.lastDay), today = monday))
        assertEquals(List(15) { "Lab 2" }, agenda().events.map { it.place })
    }

    @Test
    fun `a note comes back with everything that was in it, and undo brings back a deleted one`() {
        val erd = checkNotNull(save(Note(text = "ERD\nkardinalitas", course = "Basis Data", date = monday)))
        val shop = checkNotNull(save(Note(text = "Beli map", date = monday.plusDays(1))))
        assertEquals(listOf(shop, erd), notes())
        val longer = checkNotNull(save(erd.copy(text = "ERD\nkardinalitas\nentitas lemah")))
        assertEquals(longer, notes().first { it.id == erd.id })

        // What was typed is nothing to undo: it is still on the screen.
        assertFalse(undo(store.version.value))
        assertEquals(2, notes().size)

        val version = checkNotNull(runBlocking { store.delete(longer, asItWas = erd) })
        assertEquals(listOf(shop), notes())
        assertNull(runBlocking { store.delete(longer) })
        assertNull(save(longer))
        assertTrue(undo(version))
        assertEquals(erd, notes().first { it.id == erd.id })
    }

    @Test
    fun `the notes of a course go along when it gets another name`() {
        save(agenda().adding(basdat, monday))
        val erd = checkNotNull(save(Note(text = "ERD", course = "Basis Data", date = monday)))
        val other = checkNotNull(save(Note(text = "Kelas", course = "PBO", date = monday)))
        val weekly = agenda().timetable.classes.single()

        val written = save(agenda().changingClass(weekly, weekly.toForm().copy(title = "Database"), monday))
        assertEquals(setOf(erd.copy(course = "Database"), other), notes().toSet())
        assertTrue(undo(written.version))
        assertEquals(setOf(erd, other), notes().toSet())
        assertEquals("Basis Data", agenda().timetable.classes.single().name)
    }

    @Test
    fun `everything comes back from a backup, and undo returns to what there was`() {
        val erd = save(Note(text = "ERD", course = "Basis Data", date = monday))
        save(agenda().adding(basdat, monday, "Basdat tiap Senin"))
        val session = agenda().events[1]
        save(Changes(changed = listOf(Changed(session, session.copy(place = "Lab 2", message = "di Lab 2 ya")))))
        val before = agenda()
        val file = runBlocking { store.backup() }.toJson()

        runBlocking { store.clear() }
        assertTrue(agenda().events.isEmpty())
        assertEquals(emptyList<Note>(), notes())
        save(Changes(added = listOf(quiz)))
        val shop = save(Note(text = "Beli map", date = monday))
        val version = runBlocking { store.restore(checkNotNull(Backup.parse(file))) }

        assertEquals(before, agenda())
        assertEquals(listOf(erd), notes())
        assertEquals(1, runBlocking { store.history(session.id) }.size)
        assertTrue(undo(checkNotNull(version)))
        assertEquals(listOf("Kuis PBO"), agenda().events.map { it.title })
        assertEquals(listOf(shop), notes())
    }
}
