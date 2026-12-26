package io.github.mrramdn.sevendy.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * An answer holds after every other one, until it is taken back or another entry is chosen, and what a row shows is
 * what is saved. The 4th of January 2027 is a Monday.
 */
class SheetAnswersTest {

    private val now = jan(4).atTime(10, 0)
    private val basdat = weekly(1, "Basis Data", DayOfWeek.TUESDAY, "08:00", "09:40", "Ruang 401").copy(color = 0)
    private val jarkom = weekly(2, "Jaringan Komputer", DayOfWeek.THURSDAY, "13:00", "14:40", "Ruang 305")
        .copy(color = 1)
    private val table = Timetable(listOf(basdat, jarkom))
    private val eight = LocalTime.of(8, 0)
    private val nine = LocalTime.of(9, 0)
    private val ten = LocalTime.of(10, 0)
    private val nextWeek = SaidDate(relative = Relative.NEXT_WEEK)

    private fun sheet(
        message: String, vararg items: FoundItem, saved: List<Event> = emptyList(), now: LocalDateTime = this.now,
    ) = MessageSheet(ChatText.clean(message, now.toLocalDate()), items.toList(), table.agenda(saved), now, table)

    private inline fun <reified T : Row> MessageSheet.row(item: Int = 0): T = rows[item] as T
    private fun MessageSheet.once(item: Int = 0): Event = row<Row.Moved>(item).after
    private fun MessageSheet.always(item: Int = 0): WeeklyClass = row<Row.ClassChanged>(item).after
    private fun MessageSheet.on(weekday: DayOfWeek) = edited { copy(weekdays = setOf(weekday)) }

    /** The entries as they are after saving. */
    private fun MessageSheet.savedOver(saved: List<Event> = emptyList()): List<Event> {
        val changes = changes()
        val gone = (changes.changed.map { it.before } + changes.removed).map { it.id }.toSet()
        val left = saved.filterNot { it.id in gone } + changes.changed.map { it.after } + changes.added
        return (changes.timetable?.after ?: table).agenda(left)
    }

    // Found first, and new after another answer

    private val quiz = Event(
        id = 5, title = "Kuis Basis Data", kind = Kind.EXAM, course = "Basis Data", date = jan(5), start = nine,
    )
    private val quizAgain = FoundItem(
        kind = Kind.EXAM, title = "Kuis Basis Data", course = "Basis Data", date = tomorrow, startTime = "09:00",
        place = "Lab 2",
    )

    @Test
    fun `what was typed for an entry that was found stays when the item turns out to be new`() {
        val typed = sheet("besok kuis basdat jam 9 di Lab 2", quizAgain, saved = listOf(quiz))
            .edited { copy(place = "Lab 5", note = "bawa KTM", start = ten) }
        assertEquals(quiz, typed.row<Row.Completed>().before)

        val new = typed.countFrom(jan(3)).row<Row.New>().event
        assertEquals(listOf(jan(4), ten, "Lab 5", "bawa KTM"), listOf(new.date, new.start, new.place, new.note))
        assertEquals(typed.rows, typed.countFrom(jan(3)).countFrom(jan(4)).rows)
        // A day that was typed as well.
        val dated = typed.edited { copy(date = jan(8)) }
        assertEquals(quiz to jan(8), dated.row<Row.Completed>().let { it.before to it.after.date })
        assertEquals(jan(8), dated.countFrom(jan(3)).row<Row.New>().event.date)
    }

    @Test
    fun `what was typed for a class that was found stays in a new term`() {
        val lines = arrayOf(
            line("Basis Data", SaidWeekday.TUESDAY, "08:00", "09:40", "Lab 2"),
            line("Statistika", SaidWeekday.MONDAY, "08:00", "09:40", "Ruang 101"),
            line("Kalkulus", SaidWeekday.WEDNESDAY, "08:00", "09:40", "Ruang 102"),
            line("Fisika", SaidWeekday.FRIDAY, "08:00", "09:40", "Ruang 103"),
        )
        val opened = sheet("jadwal kuliah", *lines, now = feb(8).atTime(10, 0))
        assertTrue(opened.needsTerm)
        val typed = opened.edited { copy(place = "Lab 9", start = nine, end = LocalTime.of(10, 40), note = "bawa KTM") }
        assertEquals("Lab 9", typed.always().place)

        val new = typed.inNewTerm(feb(15)).row<Row.NewClass>().new
        assertEquals(listOf(DayOfWeek.TUESDAY, feb(15), nine), listOf(new.weekday, new.firstDay, new.start))
        assertEquals("Lab 9" to "bawa KTM", new.place to new.note)
        assertEquals(typed.on(DayOfWeek.THURSDAY).inThisTerm().rows, typed.inThisTerm().on(DayOfWeek.THURSDAY).rows)
        val thursday = typed.on(DayOfWeek.THURSDAY).inNewTerm(feb(15)).row<Row.NewClass>().new
        assertEquals(DayOfWeek.THURSDAY to "Lab 9", thursday.weekday to thursday.place)
    }

    // The day of the week

    @Test
    fun `a weekday that is corrected twice is the first one from the day in the message on`() {
        val opened = sheet("kelas basdat besok pindah ke Rabu", change("basdat", on(SaidWeekday.WEDNESDAY), tomorrow))
            .forGood(0, true)
        fun days(vararg weekdays: DayOfWeek): LocalDate =
            weekdays.fold(opened) { sheet, weekday -> sheet.on(weekday) }.forGood(0, false).once().date
        assertEquals(jan(7), days(DayOfWeek.THURSDAY))
        assertEquals(jan(7), days(DayOfWeek.FRIDAY, DayOfWeek.THURSDAY))
        assertEquals(jan(6), days(DayOfWeek.FRIDAY, DayOfWeek.WEDNESDAY))
        assertEquals(jan(6), days(DayOfWeek.FRIDAY, DayOfWeek.THURSDAY, DayOfWeek.WEDNESDAY))
    }

    @Test
    fun `a first day that was picked stays when the weekday is corrected`() {
        val news = change("basdat", SaidDate(day = 2), place = "Lab 2", weekly = true)
        val picked = sheet("mulai tanggal 2 basdat di Lab 2", news).pickDay(0, feb(2))
        fun MessageSheet.first(): LocalDate = savedOver().first { it.classId == basdat.id && it.place == "Lab 2" }.date
        assertEquals(feb(2), picked.first())
        // The 2nd of February is a Tuesday.
        assertEquals(feb(4), picked.on(DayOfWeek.THURSDAY).first())
        assertEquals(feb(4), picked.on(DayOfWeek.FRIDAY).on(DayOfWeek.THURSDAY).first())
        val monday = picked.on(DayOfWeek.FRIDAY).on(DayOfWeek.THURSDAY).on(DayOfWeek.MONDAY)
        assertEquals(feb(8), monday.first())
        assertEquals(picked.on(DayOfWeek.MONDAY).always(), monday.always())
    }

    // The same entry again

    @Test
    fun `the same entry once more keeps what was typed, and another one does not`() {
        val opened = sheet("kelas basdat besok pindah ke Lab 3", change("basdat", old = tomorrow, place = "Lab 3"))
        val typed = opened.edited { copy(start = nine, end = LocalTime.of(10, 40), note = "bawa laptop") }
        val asked = typed.countFrom(jan(3))
        val session = asked.row<Row.WhichEntry>().entries.single()
        assertEquals(typed.once(), asked.pickEntries(0, setOf(session.id)).once())

        // For another session of the class it still counts, but not for another class.
        val nextOne = typed.pickEntries(0, setOf(sessionId(basdat.id, jan(12)))).once()
        assertEquals(listOf(jan(12), nine, "bawa laptop"), listOf(nextOne.date, nextOne.start, nextOne.note))
        val other = typed.pickEntries(0, setOf(sessionId(jarkom.id, jan(7)))).once()
        assertEquals(listOf(jarkom.start, "Lab 3", ""), listOf(other.start, other.place, other.note))

        // The day was for that one session.
        val dated = typed.edited { copy(date = jan(8)) }
        assertEquals(jan(8), dated.countFrom(jan(3)).pickEntries(0, setOf(session.id)).once().date)
        assertEquals(dated.forGood(0, true).rows, dated.forGood(0, true).pickEntries(0, setOf(session.id)).rows)
    }

    @Test
    fun `an entry that is there again after another answer keeps what was typed`() {
        val wednesday = weekly(3, "Basis Data", DayOfWeek.WEDNESDAY, "10:00", "11:40", "Ruang 7").copy(color = 0)
        val both = Timetable(listOf(basdat, jarkom, wednesday))
        val opened = World(both)
            .sheet("kelas basdat besok pindah ke Lab 3", change("basdat", old = tomorrow, place = "Lab 3"))
        val typed = opened.edited { copy(note = "bawa laptop") }
        assertEquals(basdat.id, typed.once().classId)
        // Sent a day later, "besok" is the other class.
        val later = typed.countFrom(jan(5))
        assertEquals(wednesday.id to "bawa laptop", later.once().let { it.classId to it.note })
        assertEquals(later.rows, later.pickEntries(0, setOf(later.once().id)).rows)
        assertEquals(typed.rows, later.pickEntries(0, setOf(typed.once().id)).countFrom(jan(4)).rows)
    }

    @Test
    fun `a date that was typed is not about another session of the class`() {
        val opened = sheet("kelas basdat besok pindah ke Lab 3", change("basdat", old = tomorrow, place = "Lab 3"))
        val dated = opened.edited { copy(date = jan(8)) }
        assertEquals(jan(8), dated.once().date)
        val nextOne = dated.pickEntries(0, setOf(sessionId(basdat.id, jan(12)))).once()
        assertEquals(jan(12) to "Lab 3", nextOne.date to nextOne.place)
        assertEquals(DayOfWeek.TUESDAY, dated.pickEntries(0, setOf(nextOne.id)).forGood(0, true).always().weekday)
    }

    @Test
    fun `a wrong weekday that is corrected makes a new class no change of another one`() {
        val item = line("Basis Data", SaidWeekday.WEDNESDAY, "08:00", "09:40", "Lab 5")
        val opened = sheet("Basis Data Rabu 08.00-09.40 Lab 5", item)
        val new = opened.row<Row.NewClass>().new
        // There is a class with this name on Tuesday, so for a moment it looks like that one.
        assertTrue(opened.on(DayOfWeek.TUESDAY).rows.single() !is Row.NewClass)
        assertEquals(new, opened.on(DayOfWeek.TUESDAY).on(DayOfWeek.WEDNESDAY).row<Row.NewClass>().new)
        val thursday = opened.on(DayOfWeek.TUESDAY).on(DayOfWeek.THURSDAY)
        assertEquals(DayOfWeek.THURSDAY, thursday.row<Row.NewClass>().new.weekday)
        assertTrue(basdat in checkNotNull(thursday.changes().timetable).after.classes)
    }

    // The kind and the end

    @Test
    fun `a class that was a deadline for a moment keeps its end`() {
        val opened = sheet("kelas basdat besok pindah ke Lab 3", change("basdat", old = tomorrow, place = "Lab 3"))
        val deadline = opened.edited { copy(kind = Kind.DEADLINE) }
        assertEquals(null, deadline.once().end)
        val always = deadline.forGood(0, true).always()
        assertEquals(listOf(Kind.CLASS, eight, LocalTime.of(9, 40)), listOf(always.kind, always.start, always.end))
        assertEquals(opened.once(), deadline.edited { copy(kind = Kind.CLASS) }.once())
        // Its form has no end that could go along with another hour.
        val later = deadline.edited { copy(start = nine) }.forGood(0, true).always()
        assertEquals(nine to LocalTime.of(10, 40), later.start to later.end)
    }

    // "Simpan juga"

    @Test
    fun `an entry next to the one that is there does not say that the old one is missing`() {
        val news = change("jarkom", old = on(SaidWeekday.THURSDAY), place = "Ruang 305")
        val opened = sheet("kelas jarkom Kamis di ruang 305", news)
        assertTrue(opened.rows.single() is Row.Known)
        val typed = opened.include(0, true).edited { copy(note = "bawa KTM") }
        assertFalse(typed.row<Row.New>().wasNotFound)
        assertEquals(typed.rows, typed.include(0, false).include(0, true).rows)
        assertTrue(opened.pickEntries(0, emptySet()).row<Row.New>().wasNotFound)
    }

    // Whatever is answered, in whatever order

    /** The last answers about one item. A weekday that is typed after a date counts from that date on. */
    private data class Wanted(
        val isForGood: Boolean,
        val date: LocalDate? = null,
        val weekday: DayOfWeek? = null,
        val kind: Kind? = null,
        val start: LocalTime? = null,
        val place: String? = null,
        val note: String? = null,
        val isLeftOut: Boolean = false,
    )

    private fun Row.canBeEdited() = this is Row.Moved || this is Row.ClassChanged

    /**
     * The same answers one after the other in a fixed order. Null when a row has no form on the way. Something else is
     * typed first each time, because only what is changed in the form is an answer.
     */
    private fun MessageSheet.answered(day: LocalDate, wanted: List<Wanted>): MessageSheet? {
        var sheet = countFrom(day)
        var hasForms = true
        fun type(item: Int, isForGood: Boolean, change: EventForm.() -> EventForm) {
            sheet = sheet.forGood(item, isForGood)
            if (sheet.rows[item].canBeEdited()) sheet = sheet.edited(item, change) else hasForms = false
        }
        for ((item, last) in wanted.withIndex()) {
            if (last.date != null) {
                type(item, false) { copy(date = last.date.plusDays(1)) }
                type(item, false) { copy(date = last.date) }
            }
            if (last.weekday != null) {
                type(item, true) { copy(weekdays = setOf(last.weekday.plus(1))) }
                type(item, true) { copy(weekdays = setOf(last.weekday)) }
            }
            if (last.kind != null) {
                type(item, false) { copy(kind = Kind.MEETING) }
                type(item, false) { copy(kind = last.kind) }
            }
            type(item, false) {
                copy(
                    start = last.start ?: start, end = if (last.start == null) end else last.start.plusMinutes(100),
                    place = last.place ?: place, note = last.note ?: note,
                )
            }
            sheet = sheet.forGood(item, last.isForGood)
        }
        val leftOut = wanted.indices.filter { wanted[it].isLeftOut }
        // Twice, because a row with nothing to leave out can have news again without the other one.
        return (leftOut + leftOut).fold(sheet) { now, item -> now.include(item, false) }.takeIf { hasForms }
    }

    /** What can be seen of a row. */
    private fun Row.shown(): List<Any?> =
        listOf(this::class, isIncluded, toForm(), (this as? Row.ClassChanged)?.after?.firstDay)

    private fun randomNews(random: Random): FoundItem {
        val days = listOf(SaidDate(), tomorrow, on(SaidWeekday.entries.drop(1).random(random), Relative.NEXT_WEEK))
        return change(
            "basdat", days.random(random), start = listOf("", "08:00", "10:00").random(random),
            place = listOf("", "Lab 2").random(random), weekly = random.nextInt(3) == 0,
        )
    }

    /** One thing that is typed in the form of a row, and the last answers after that. */
    private fun EventForm.typing(last: Wanted, step: Int, random: Random): Pair<EventForm, Wanted> =
        when (random.nextInt(6)) {
            0 -> copy(place = "Ruang $step") to last.copy(place = "Ruang $step")
            1 -> copy(note = "Catatan $step") to last.copy(note = "Catatan $step")
            2 -> LocalTime.of(9 + step, 15).let { hour ->
                val until = if (isDeadline) null else hour.plusMinutes(100)
                copy(start = hour, end = until) to last.copy(start = hour)
            }
            3 -> if (isWeekly) this to last else {
                val other = listOf(Kind.CLASS, Kind.EXAM, Kind.DEADLINE).random(random)
                copy(kind = other) to last.copy(kind = other)
            }
            else -> if (isWeekly) {
                val other = DayOfWeek.entries.minus(weekdays).random(random)
                copy(weekdays = setOf(other)) to last.copy(weekday = other)
            } else {
                val other = (7..20).map { jan(it) }.minus(date).random(random)
                copy(date = other) to last.copy(date = other, weekday = null)
            }
        }

    @Test
    fun `the same last answers give the same rows, and the rows are what is saved`() {
        val random = Random(20270104)
        val elsewhere = listOf(basdat.sessionOn(jan(12)).copy(place = "Aula", message = "Pesan lain"))
        var compared = 0
        repeat(2500) { round ->
            val saved = if (random.nextBoolean()) elsewhere else emptyList()
            val news = List(random.nextInt(1, 3)) { randomNews(random) }
            val about = List(news.size) { sessionId(basdat.id, listOf(jan(5), jan(12)).random(random)) }
            val opened = about.foldIndexed(sheet("pesan $round", *news.toTypedArray(), saved = saved)) { i, sheet, id ->
                sheet.pickEntries(i, setOf(id))
            }
            var sheet = opened
            var day = jan(4)
            val wanted = news.map { Wanted(it.weekly) }.toMutableList()
            repeat(random.nextInt(2, 9)) { step ->
                val item = random.nextInt(news.size)
                val row = sheet.rows[item]
                val last = wanted[item]
                when (random.nextInt(7)) {
                    0 -> {
                        day = jan(random.nextInt(3, 6))
                        sheet = sheet.countFrom(day)
                    }
                    1, 2 -> {
                        val other = sheet.forGood(item, !last.isForGood)
                        if (row.canBeEdited() && other.rows[item].canBeEdited()) {
                            sheet = other
                            wanted[item] = last.copy(isForGood = !last.isForGood)
                        }
                    }
                    3 -> if (row.canBeEdited()) {
                        sheet = sheet.include(item, !row.isIncluded)
                        wanted[item] = last.copy(isLeftOut = row.isIncluded)
                    }
                    4 -> {
                        sheet = sheet.pickEntries(item, setOf(about[item]))
                        wanted[item] = last.copy(isLeftOut = false)
                    }
                    else -> if (row.canBeEdited() && row.isIncluded) {
                        val (form, answers) = checkNotNull(row.toForm()).typing(last, step, random)
                        sheet = sheet.edit(item, form)
                        wanted[item] = answers
                    }
                }
            }
            if (!sheet.isReady) return@repeat
            checkIsSaved("round $round", sheet, saved)
            val fixed = opened.answered(day, wanted) ?: return@repeat
            assertEquals("round $round: $wanted", fixed.rows.map { it.shown() }, sheet.rows.map { it.shown() })
            assertEquals("round $round", fixed.savedOver(saved), sheet.savedOver(saved))
            compared++
        }
        assertTrue("Only $compared", compared > 1500)
    }

    private fun checkIsSaved(round: String, sheet: MessageSheet, saved: List<Event>) {
        // A session of a class that goes to another day has another number when it is saved.
        fun Event.seen() = listOf(classId, date, start, end, place, note, kind, state)
        val after = sheet.savedOver(saved).map { it.seen() }
        val sessions = sheet.rows.filter { it.isIncluded }.mapNotNull {
            (it as? Row.Moved)?.after ?: (it as? Row.Completed)?.after
        }
        // A second row about the same session goes on with what the first one made of it.
        for (session in sessions.associateBy { it.id }.values) {
            assertTrue("$round: $session", session.seen() in after)
        }
        val good = sheet.rows.filterIsInstance<Row.ClassChanged>().filter { it.isIncluded }.map { it.after }
            .sortedBy { it.firstDay.monday() }
        for ((i, weekly) in good.withIndex()) {
            val first = weekly.firstDay.with(TemporalAdjusters.nextOrSame(weekly.weekday))
            // Another change that begins by then goes on with this one.
            if (good.drop(i + 1).any { it.firstDay <= first }) continue
            val part = sheet.changes().timetable?.after?.classOn(basdat.id, first)
            assertEquals(round, weekly.sessionOn(first), part?.sessionOn(first))
        }
        if (sheet.rows.none { it.isIncluded }) assertTrue(round, sheet.changes().isEmpty)
    }
}
