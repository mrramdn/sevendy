package io.github.mrramdn.sevendy.core

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** "Cari jadwal di catatan ini": a note goes through the same sheet as a message, also more than once. */
class NoteSheetTest {

    /** A Monday. The user searches the note two days later, in the night. */
    private val written = feb(1)
    private val now = feb(3).atTime(2, 0)

    private val quiz = FoundItem(
        kind = Kind.EXAM, title = "Kuis bab 3", course = "Statistika", date = SaidDate(relative = Relative.NEXT_WEEK),
        quotes = Quotes(title = "Kuis", date = "minggu depan"),
    )
    private val homework = FoundItem(
        kind = Kind.DEADLINE, title = "Tugas 4", course = "Statistika",
        date = SaidDate(relative = Relative.IN_DAYS, inDays = 3),
        quotes = Quotes(title = "Tugas 4", date = "tiga hari lagi"),
    )
    private val extra = FoundItem(
        kind = Kind.CLASS, title = "Kelas tambahan", course = "Statistika",
        date = SaidDate(weekday = SaidWeekday.FRIDAY),
        startTime = "10:00", quotes = Quotes(title = "kelas tambahan", date = "Jumat", time = "jam 10"),
    )

    /** The class of Friday, an hour later. */
    private val later = FoundItem(
        action = Action.CHANGE, kind = Kind.CLASS, title = "Kelas Statistika", course = "Statistika", shiftMinutes = 60,
        oldDate = SaidDate(weekday = SaidWeekday.FRIDAY),
        quotes = Quotes(title = "kelas", time = "mundur sejam", old = "Jumat"),
    )
    private val friday = Event(
        id = 1, title = "Statistika", kind = Kind.CLASS, date = feb(5), start = LocalTime.of(9, 0),
    )

    private fun sheet(
        text: String, vararg items: FoundItem, agenda: List<Event> = emptyList(), day: LocalDate = written,
        now: LocalDateTime = this.now,
    ): MessageSheet {
        val message = Note(text = text, course = "Statistika", date = day).asMessage
        return MessageSheet(ChatText.clean(message, now.toLocalDate(), writtenOn = day), items.toList(), agenda, now)
    }

    private fun MessageSheet.saveIn(agenda: List<Event>, change: Event.() -> Event = { this }): List<Event> {
        val changed = changes().changed.associate { it.before.id to it.after }
        val added = changes().added.mapIndexed { index, event -> event.copy(id = 10L + index) }
        return (agenda.map { changed[it.id] ?: it } + added).map { it.copy(savedAt = now).change() }
    }

    @Test
    fun `a day counts from the day of the note, without a question`() {
        val sheet = sheet("Tugas 4 tiga hari lagi", homework)
        assertEquals(feb(4), (sheet.rows.single() as Row.New).event.date)
        assertFalse(sheet.showsSendingDay)
        assertTrue(sheet.isReady)
    }

    @Test
    fun `a message that was pasted into the note keeps its own day`() {
        val sheet = sheet("Dari grup:\n[2/2 08.00] Budi: Tugas 4 tiga hari lagi", homework)
        assertEquals(feb(5), (sheet.rows.single() as Row.New).event.date)
        assertTrue(sheet.isReady)
    }

    @Test
    fun `what is over by now is left out`() {
        val row = sheet("Tugas 4 tiga hari lagi", homework, now = feb(9).atTime(9, 0)).rows.single() as Row.New
        assertTrue(row.isOver)
        assertFalse(row.isIncluded)
    }

    @Test
    fun `a note with more text in it only brings what is new`() {
        val first = "Tugas 4 tiga hari lagi"
        val saved = sheet(first, homework).saveIn(emptyList())
        val again = sheet("$first\nJumat kelas tambahan jam 10", homework, extra, agenda = saved)
        assertTrue(again.rows.first() is Row.Known)
        assertEquals(listOf("Kelas tambahan"), again.changes().added.map { it.title })
        assertEquals(emptyList<Changed>(), again.changes().changed)
    }

    @Test
    fun `a class does not move an hour twice`() {
        val first = "Jumat kelas mundur sejam"
        val moved = sheet(first, later, agenda = listOf(friday)).saveIn(listOf(friday))
        assertEquals(LocalTime.of(10, 0), moved.single().start)

        val again = sheet("Bab 4\n$first\nBawa kalkulator", later, agenda = moved)
        assertTrue(again.rows.single() is Row.Known)
        assertTrue(again.changes().isEmpty)
    }

    @Test
    fun `more news about the same class still counts`() {
        val first = "Jumat kelas mundur sejam"
        val moved = sheet(first, later, agenda = listOf(friday)).saveIn(listOf(friday))
        val room = later.copy(
            shiftMinutes = 0, place = "Lab 2", quotes = Quotes(title = "kelas", place = "Lab 2", old = "Jumat"),
        )
        val again = sheet("$first\nJumat kelas di Lab 2", later, room, agenda = moved)
        val after = again.changes().changed.single().after
        assertEquals(LocalTime.of(10, 0) to "Lab 2", after.start to after.place)
    }

    @Test
    fun `what the user corrected does not come once more`() {
        val saved = sheet("Tugas 4 tiga hari lagi", homework).saveIn(emptyList()) {
            copy(title = "Laporan regresi", date = feb(8))
        }
        val again = sheet("Tugas 4 tiga hari lagi\nBawa kalkulator", homework, agenda = saved)
        assertEquals(saved, (again.rows.single() as Row.Known).events)

        val both = again.include(0, isIncluded = true)
        assertEquals(listOf(feb(4)), both.changes().added.map { it.date })
    }

    @Test
    fun `an unclear day is not asked about once more`() {
        val asked = sheet("Kuis minggu depan", quiz)
        assertTrue(asked.rows.single() is Row.WhichDay)
        val saved = asked.pickDay(0, feb(10)).saveIn(emptyList())
        assertTrue(sheet("Kuis minggu depan\nbab 3 dan 4", quiz, agenda = saved).rows.single() is Row.Known)
    }

    @Test
    fun `the same words in the note of another week are news`() {
        val moved = sheet("Jumat kelas mundur sejam", later, agenda = listOf(friday)).saveIn(listOf(friday))
        val next = friday.copy(id = 2, date = feb(12), message = moved.single().message, savedAt = now)
        val sheet = sheet(
            "Jumat kelas mundur sejam\nBab 5", later, agenda = listOf(next), day = feb(8), now = feb(8).atTime(12, 0),
        )
        assertEquals(LocalTime.of(10, 0), sheet.changes().changed.single().after.start)
    }

    /** Somebody goes through the notes of two weeks on one evening. */
    @Test
    fun `the same words in another note of that course are news, also when both are searched on one day`() {
        val saved = sheet("Bab 3: peluang\nRumus Bayes\nTugas 4 tiga hari lagi", homework, now = feb(3).atTime(9, 0))
            .saveIn(emptyList())
        val other = sheet(
            "Bab 4: uji hipotesis\nH0 ditolak kalau p < 0,05\nTugas 4 tiga hari lagi", homework,
            agenda = saved, day = feb(2),
        )
        assertEquals(listOf(feb(5)), other.changes().added.map { it.date })
    }

    @Test
    fun `a note with another title is still the same note, also without a course above it`() {
        fun general(text: String, agenda: List<Event>) =
            MessageSheet(ChatText.clean(text, feb(3), writtenOn = written), listOf(later), agenda, now)

        val moved = general("Info\nBawa kalkulator\nJumat kelas mundur sejam", listOf(friday)).saveIn(listOf(friday))
        assertEquals(LocalTime.of(10, 0), moved.single().start)
        val again = general("Info kelas\nBawa kalkulator\nJumat kelas mundur sejam", moved)
        assertTrue(again.rows.single() is Row.Known)
    }

    @Test
    fun `in a message the same words are news`() {
        val saved = sheet("Tugas 4 tiga hari lagi", homework).saveIn(emptyList())
        val clean = ChatText.clean("Statistika\nTugas 4 tiga hari lagi, jangan lupa", feb(3))
        val row = MessageSheet(clean, listOf(homework), saved, feb(3).atTime(9, 0)).rows.single()
        assertEquals(feb(6), (row as Row.New).event.date)
    }
}
