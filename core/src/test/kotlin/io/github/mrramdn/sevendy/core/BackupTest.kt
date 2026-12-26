package io.github.mrramdn.sevendy.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class BackupTest {

    @Test
    fun `everything comes back from the file`() {
        val monday = LocalDate.of(2027, 1, 4)
        val weekly = WeeklyClass(
            id = 1, name = "Basis Data", weekday = DayOfWeek.MONDAY, start = LocalTime.of(13, 20), place = "401",
            color = 0, firstDay = monday, lastDay = monday.plusWeeks(15), savedAt = monday.atTime(8, 0),
            origin = "Basdat tiap Senin jam 13.20",
        )
        val moved = weekly.sessionOn(monday).copy(
            date = monday.plusDays(4), quotes = Quotes(date = "Jumat"), message = "Basdat pindah ke Jumat",
        )
        val table = Timetable(listOf(weekly), listOf(Break(monday.plusWeeks(7), monday.plusWeeks(9))))
        val change = EventChange(monday, weekly.start, "401", "", Quotes(), monday.atTime(9, 0))
        val task = Event(1, "Tugas ERD", Kind.DEADLINE, "Basis Data", monday, priority = Priority.HIGH)
        val notes = listOf(
            Note(1, "ERD\nkardinalitas", "Basis Data", monday),
            Note(2, "Beli map", date = monday),
        )
        val backup = Backup(Backup.VERSION, listOf(moved, task), table, mapOf(moved.id to listOf(change)), notes)

        assertEquals(backup, Backup.parse(backup.toJson()))
        // A file from before a class knew where it came from.
        val old = backup.toJson().replace(""""origin":"${weekly.origin}",""", "")
        assertEquals("", Backup.parse(old)?.timetable?.classes?.single()?.origin)
    }

    @Test
    fun `a file with one number for two entries is no backup`() {
        val monday = LocalDate.of(2027, 1, 4)
        val quiz = Event(id = 1, title = "Kuis", date = monday)
        val weekly = WeeklyClass(
            id = 1, name = "PBO", weekday = DayOfWeek.MONDAY, firstDay = monday, lastDay = monday.plusWeeks(2),
        )
        fun parsed(events: List<Event>, vararg classes: WeeklyClass) =
            Backup.parse(Backup(Backup.VERSION, events, Timetable(classes.toList()), emptyMap()).toJson())

        assertNull(parsed(listOf(quiz, quiz.copy(title = "Rapat"))))
        assertNull(parsed(listOf(quiz), weekly, weekly.copy(name = "Basis Data")))
        // A class that changed for good is two with the same number.
        assertNotNull(parsed(listOf(quiz), weekly, weekly.copy(firstDay = monday.plusWeeks(1))))

        fun parsed(vararg notes: Note) =
            Backup.parse(Backup(Backup.VERSION, emptyList(), Timetable(), emptyMap(), notes.toList()).toJson())
        fun note(id: Long, text: String) = Note(id, text, date = monday)
        assertNotNull(parsed(note(1, "ERD"), note(2, "a".repeat(Note.MOST_LETTERS))))
        assertNull(parsed(note(1, "ERD"), note(1, "Beli map")))
        assertNull(parsed(note(1, "a".repeat(Note.MOST_LETTERS + 1))))
    }

    @Test
    fun `another file is no backup`() {
        val empty = """{"version": 1, "events": [], "timetable": {}, "history": {}}"""
        assertEquals(Backup(1, emptyList(), Timetable(), emptyMap()), Backup.parse(empty))

        assertNull(Backup.parse(""))
        assertNull(Backup.parse("""{"nama": "Rina"}"""))
        assertNull(Backup.parse(empty.replace("1", "2")))
        assertNull(Backup.parse(empty.replace("[]", """[{"title": "Kuis", "date": "besok"}]""")))
    }
}
