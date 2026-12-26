package io.github.mrramdn.sevendy.core

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Whole messages, with the items as Claude reports them. */
class MessageSheetTest {
    private val now = january(4).atTime(10, 0)
    private val yesterday = january(3)

    /** 4 January 2027 is a Monday. */
    private fun january(day: Int): LocalDate = LocalDate.of(2027, 1, day)
    private fun hour(text: String): LocalTime = LocalTime.parse(text)

    private fun entry(
        id: Long, title: String, course: String, day: Int, start: String = "", end: String = "",
        kind: Kind = Kind.CLASS, message: String = "Pesan lama $id",
    ) = Event(
        id = id, title = title, kind = kind, course = course, date = january(day),
        start = if (start.isEmpty()) null else hour(start), end = if (end.isEmpty()) null else hour(end),
        message = message, savedAt = LocalDateTime.of(2027, 1, 1, 12, 0),
    )

    private val jarkom = entry(1, "Kelas Jaringan Komputer", "Jaringan Komputer", 6, "10:00", "11:40")
        .copy(place = "Ruang 401")
    private val basdat = entry(2, "Kuis Basis Data", "Basis Data", 7, "08:00", "09:00", Kind.EXAM)
    private val rapat = entry(3, "Rapat himpunan", "", 8, "19:00", kind = Kind.MEETING)
    private val laporan = entry(4, "Laporan 2 PBO", "PBO", 5, "23:59", kind = Kind.DEADLINE)
    private val agenda = listOf(jarkom, basdat, rapat, laporan)

    private fun sheet(
        message: String, vararg items: FoundItem, agenda: List<Event> = emptyList(), now: LocalDateTime = this.now,
    ) = MessageSheet(ChatText.clean(message, now.toLocalDate()), items.toList(), agenda, now)

    /** The agenda after the save button. The store writes the time and gives new entries an id. */
    private fun saved(sheet: MessageSheet, agenda: List<Event>): List<Event> {
        val changes = sheet.changes()
        val after = changes.changed.associate { it.before to it.after.copy(savedAt = now) }
        return agenda.map { after[it] ?: it } +
            changes.added.mapIndexed { i, event -> event.copy(id = 101L + i, savedAt = now) }
    }

    private fun titleAndButton(sheet: MessageSheet) = SheetWording.title(sheet) to SheetWording.saveButton(sheet)

    private inline fun <reified T : Row> MessageSheet.row(item: Int = 0): T = rows[item] as T

    // New entries and their day

    private val examMessage =
        "Ujian praktikum Jarkom Jumat 9 Januari jam 10.00 di Lab 3B, bawa KTM. Laporannya dikumpul Rabu jam 23.59"
    private val exam = FoundItem(
        kind = Kind.EXAM, title = "Ujian praktikum Jarkom", course = "Jarkom",
        date = SaidDate(weekday = SaidWeekday.FRIDAY, day = 9, month = 1), startTime = "10:00",
        place = "Lab 3B", bring = listOf("KTM"),
        quotes = Quotes(
            title = "Ujian praktikum Jarkom", date = "Jumat 9 Januari", time = "jam 10.00", place = "Lab 3B",
            bring = "bawa KTM",
        ),
    )
    private val report = FoundItem(
        kind = Kind.DEADLINE, title = "Laporan praktikum Jarkom", course = "Jarkom",
        date = SaidDate(weekday = SaidWeekday.WEDNESDAY), startTime = "23:59",
        quotes = Quotes(title = "Laporannya", date = "Rabu", time = "jam 23.59"),
    )

    @Test
    fun `an exam on Friday the 9th, which is a Saturday, with its report`() {
        val opened = sheet(examMessage, exam, report)
        val question = opened.row<Row.WhichDay>(0)
        assertNull(question.event)
        assertEquals(DateAnswer.Ask(Why.WEEKDAY_MISMATCH, listOf(january(8), january(9))), question.ask)
        assertEquals(january(6), opened.row<Row.New>(1).event.date)
        assertFalse(opened.isReady)
        assertEquals("Ada 2 jadwal" to "Pilih harinya dulu", titleAndButton(opened))

        val answered = opened.pickDay(0, january(9))
        val row = answered.row<Row.New>(0)
        assertEquals(january(9), row.event.date)
        assertEquals(emptySet<Field>(), row.draft.check)
        assertTrue(answered.isReady)
        assertEquals("Ada 2 jadwal" to "Simpan 2 jadwal", titleAndButton(answered))

        val changes = answered.changes()
        assertEquals(Changes(added = listOf(row.event, answered.row<Row.New>(1).event)), changes)
        assertEquals(
            Event(
                title = "Ujian praktikum Jarkom", kind = Kind.EXAM, course = "Jarkom", date = january(9),
                start = hour("10:00"), place = "Lab 3B", bring = listOf("KTM"), message = examMessage,
                quotes = exam.quotes,
            ),
            changes.added.first(),
        )
        // The sheet before the answer is still what it was.
        assertFalse(opened.isReady)
    }

    @Test
    fun `leaving the question out is an answer too`() {
        val sheet = sheet(examMessage, exam, report).include(0, false)
        assertTrue(sheet.isReady)
        assertEquals("Ada satu jadwal" to "Simpan jadwal", titleAndButton(sheet))
        assertEquals(listOf("Laporan praktikum Jarkom"), sheet.changes().added.map { it.title })
        assertFalse(sheet.include(0, true).isReady)

        val nothing = sheet.include(1, false)
        assertTrue(nothing.changes().isEmpty)
        assertEquals("Tidak ada yang disimpan" to "Tutup", titleAndButton(nothing))
    }

    @Test
    fun `saving fails while something is open`() {
        val opened = sheet(examMessage, exam, report)
        assertThrows(IllegalStateException::class.java) { opened.changes() }
    }

    private fun quizOnMonday(course: String) = FoundItem(
        kind = Kind.EXAM, title = "Kuis $course", course = course, date = SaidDate(weekday = SaidWeekday.MONDAY),
        quotes = Quotes(title = "kuis", date = "Senin"),
    )

    @Test
    fun `the same question is answered once, and another day is for one item only`() {
        val message = "Senin ada kuis Jarkom, Basdat, sama PBO"
        val opened = sheet(message, quizOnMonday("Jarkom"), quizOnMonday("Basdat"), quizOnMonday("PBO"))
        assertEquals(3, opened.rows.count { it is Row.WhichDay })

        val answered = opened.pickDay(1, january(11))
        assertEquals(List(3) { january(11) }, answered.changes().added.map { it.date })

        val other = answered.pickDay(2, january(13))
        assertEquals(listOf(11, 11, 13), other.changes().added.map { it.date.dayOfMonth })

        val first = opened.pickDay(0, january(13))
        assertEquals(january(13), first.row<Row.New>(0).event.date)
        assertEquals(2, first.rows.count { it is Row.WhichDay })
    }

    @Test
    fun `a day that was not said is asked for each item on its own`() {
        val item = FoundItem(title = "Makrab TI", date = SaidDate(relative = Relative.NEXT_WEEK))
        val sheet = sheet("Makrab TI dan futsal minggu depan", item, item.copy(title = "Futsal"))
        assertEquals(Why.NOT_SAID, sheet.row<Row.WhichDay>(0).ask.why)
        val answered = sheet.pickDay(0, january(16))
        assertEquals(january(16), answered.row<Row.New>(0).event.date)
        assertTrue(answered.rows[1] is Row.WhichDay)
    }

    @Test
    fun `both readings of an hour stay in the row after one was picked`() {
        val item = report.copy(
            startTime = "07:00", unsure = listOf(Field.TIME), quotes = Quotes("Laporan", "Rabu", "jam 7"),
        )
        val opened = sheet("Laporan Jarkom Rabu jam 7", item)
        assertTrue(opened.isReady)
        assertEquals(hour("07:00"), opened.row<Row.New>().event.start)
        assertEquals(hour("19:00"), opened.row<Row.New>().draft.otherStart)
        assertFalse(opened.marks().last().isSure)

        val evening = opened.pickHour(0, hour("19:00"))
        assertEquals(hour("19:00"), evening.row<Row.New>().event.start)
        assertEquals(hour("07:00"), evening.row<Row.New>().draft.otherStart)
        assertTrue(evening.marks().all { it.isSure })
        assertEquals(opened.changes(), evening.pickHour(0, hour("07:00")).changes())
    }

    @Test
    fun `something that is over is left out unless the user wants it`() {
        val item = quizOnMonday("Jarkom").copy(
            date = SaidDate(relative = Relative.TODAY), startTime = "07:00", quotes = Quotes("kuis", "hari ini"),
        )
        val opened = sheet("Hari ini kuis Jarkom jam 7", item)
        val row = opened.row<Row.New>()
        assertTrue(row.isOver)
        assertFalse(row.isIncluded)
        assertTrue(opened.changes().isEmpty)
        assertEquals("Tidak ada yang disimpan" to "Tutup", titleAndButton(opened))

        val wanted = opened.include(0, true)
        assertEquals(listOf(row.event), wanted.changes().added)
        assertEquals(opened.rows, wanted.include(0, false).rows)
        // Another day makes it an entry like any other.
        assertTrue(opened.pickDay(0, january(5)).rows[0].isIncluded)
    }

    // Changes

    private val quizMessage = "Kuis basdat yang Kamis diundur ke Jumat 8 Januari jam 09.00 ya"
    private val quizMoves = FoundItem(
        action = Action.CHANGE, kind = Kind.EXAM, title = "Kuis basdat", course = "basdat",
        date = SaidDate(weekday = SaidWeekday.FRIDAY, day = 8, month = 1), startTime = "09:00",
        oldDate = SaidDate(weekday = SaidWeekday.THURSDAY),
        quotes = Quotes(title = "Kuis basdat", date = "Jumat 8 Januari", time = "jam 09.00", old = "Kamis"),
    )

    @Test
    fun `a quiz that moves`() {
        val sheet = sheet(quizMessage, quizMoves, agenda = agenda)
        val row = sheet.row<Row.Moved>()
        assertEquals(basdat, row.before)
        val after = basdat.copy(
            date = january(8), start = hour("09:00"), end = hour("10:00"), movedFrom = january(7),
            message = quizMessage, quotes = quizMoves.quotes,
        )
        assertEquals(after, row.after)
        // Not even with itself.
        assertNull(row.clash)
        assertEquals("Satu jadwal pindah" to "Pindahkan jadwal", titleAndButton(sheet))
        assertEquals(Changes(changed = listOf(Changed(basdat, after))), sheet.changes())
    }

    @Test
    fun `the user can pick another day for an entry that moves`() {
        val opened = sheet(quizMessage, quizMoves, agenda = agenda)
        val picked = opened.pickDay(0, january(9)).row<Row.Moved>().after
        assertEquals(january(9), picked.date)
        assertEquals(january(7), picked.movedFrom)
        assertEquals(hour("09:00"), picked.start)

        val sameDay = opened.pickDay(0, january(7)).row<Row.Moved>().after
        assertEquals(january(7), sameDay.date)
        assertNull(sameDay.movedFrom)
    }

    private val weekLater = FoundItem(
        action = Action.CHANGE, title = "Jarkom", course = "Jarkom", shiftDays = 7,
        quotes = Quotes(title = "yang jarkom", date = "diundur seminggu"),
    )

    @Test
    fun `the user picks which entry moves, or none of them`() {
        val quiz = entry(5, "Kuis Jarkom", "Jarkom", 8, "13:00", kind = Kind.EXAM)
        val opened = sheet("yang jarkom diundur seminggu ya", weekLater, agenda = agenda + quiz)
        assertEquals(listOf(jarkom, quiz), opened.row<Row.WhichEntry>().entries)
        assertEquals("Yang mana yang pindah?" to "Pilih jadwalnya dulu", titleAndButton(opened))

        val quizMoved = opened.pickEntries(0, setOf(5)).row<Row.Moved>()
        assertEquals(quiz, quizMoved.before)
        assertEquals(january(15), quizMoved.after.date)

        val none = opened.pickEntries(0, emptySet())
        assertEquals(DateAnswer.Ask(Why.NOT_SAID, emptyList()), none.row<Row.WhichDay>().ask)
        assertNull(none.row<Row.WhichDay>().event)
        val own = none.pickDay(0, january(14)).row<Row.New>()
        assertTrue(own.wasNotFound)
        assertEquals(january(14), own.event.date)

        // The day was about the entry of its own, so it does not count for the class.
        val other = none.pickDay(0, january(14)).pickEntries(0, setOf(1))
        assertEquals(jarkom, other.row<Row.Moved>().before)
        assertEquals(january(13), other.row<Row.Moved>().after.date)
        assertEquals(opened.pickEntries(0, setOf(1)).rows, other.rows)

        // The same one again is taken in, with the day that was chosen for it.
        val dated = opened.pickEntries(0, setOf(5)).pickDay(0, january(20))
        assertEquals(dated.rows, dated.include(0, false).pickEntries(0, setOf(5)).rows)
        assertEquals(quizMoved, dated.pickEntries(0, setOf(1)).pickEntries(0, setOf(5)).rows[0])
    }

    @Test
    fun `a picked entry that was deleted is not replaced by another one`() {
        val quiz = entry(5, "Kuis Jarkom", "Jarkom", 8, "13:00", kind = Kind.EXAM)
        val picked = sheet("yang jarkom diundur seminggu ya", weekLater, agenda = agenda + quiz)
            .pickEntries(0, setOf(5))
        assertNull(picked.withAgenda(agenda, now).row<Row.WhichDay>().event)
    }

    @Test
    fun `none of them is final, also when one stands on the new day`() {
        val opened = sheet(quizMessage, quizMoves, agenda = listOf(basdat.copy(date = january(8))))
        assertTrue(opened.rows[0] is Row.WhichEntry)
        assertTrue(opened.pickEntries(0, emptySet()).rows[0] is Row.New)
    }

    @Test
    fun `the entries to choose from`() {
        val lastWeek = entry(5, "Kelas Jarkom", "Jarkom", 1, "10:00")
        val longAgo = entry(6, "Kelas Jarkom", "Jarkom", 1, "10:00").copy(date = LocalDate.of(2026, 12, 25))
        val knows = entry(7, "Kuis Statistika", "", 8, "08:00", message = quizMessage)
        val sheet = sheet(quizMessage, quizMoves, agenda = agenda + listOf(knows, longAgo, lastWeek))
        assertEquals(listOf(lastWeek, laporan, jarkom, basdat, rapat), sheet.choices(0))
    }

    @Test
    fun `a class that is not in the agenda is an entry of its own`() {
        val message = "Kelas Statistika Kamis jam 10.00 diundur sejam"
        val item = FoundItem(
            action = Action.CHANGE, kind = Kind.CLASS, title = "Kelas Statistika", course = "Statistika",
            oldDate = SaidDate(weekday = SaidWeekday.THURSDAY), oldStartTime = "10:00", shiftMinutes = 60,
            quotes = Quotes(title = "Kelas Statistika", time = "diundur sejam", old = "Kamis jam 10.00"),
        )
        val row = sheet(message, item, agenda = agenda).row<Row.New>()
        assertTrue(row.wasNotFound)
        assertEquals(january(7).atTime(11, 0), row.event.date.atTime(row.event.start))
    }

    @Test
    fun `a deadline of yesterday that is extended`() {
        val message = "Laporan 2 PBO diperpanjang sampai jam 20.00"
        val item = FoundItem(
            action = Action.CHANGE, kind = Kind.DEADLINE, title = "Laporan 2 PBO", course = "PBO", startTime = "20:00",
            quotes = Quotes(title = "Laporan 2 PBO", time = "jam 20.00"),
        )
        val late = laporan.copy(date = january(3))
        val sheet = sheet(message, item, agenda = listOf(late))
        assertEquals(january(4).atTime(20, 0), sheet.row<Row.Moved>().after.endsAt())
        assertEquals(1, sheet.changes().changed.size)
    }

    @Test
    fun `a new room is a change without another day or hour`() {
        val message = "Kelas Jarkom Rabu pindah ke Lab 3B"
        val item = FoundItem(
            action = Action.CHANGE, kind = Kind.CLASS, title = "Kelas Jarkom", course = "Jarkom", place = "Lab 3B",
            oldDate = SaidDate(weekday = SaidWeekday.WEDNESDAY),
            quotes = Quotes(title = "Kelas Jarkom", place = "Lab 3B", old = "Rabu"),
        )
        val sheet = sheet(message, item, agenda = agenda)
        assertEquals("Lab 3B", sheet.row<Row.Moved>().after.place)
        assertEquals("Satu jadwal berubah" to "Simpan perubahan", titleAndButton(sheet))

        // The same news from another group has nothing to add.
        val again = sheet("Info: $message", item, agenda = saved(sheet, agenda))
        assertEquals(listOf("Lab 3B"), again.row<Row.Known>().events.map { it.place })
    }

    private val hourLater = FoundItem(
        action = Action.CHANGE, kind = Kind.CLASS, title = "Kelas Basdat", course = "Basdat", shiftMinutes = 60,
        oldDate = SaidDate(weekday = SaidWeekday.TUESDAY),
        quotes = Quotes(title = "Kelas Basdat", time = "diundur sejam", old = "Selasa"),
    )

    @Test
    fun `an entry moves once when the other class of the week is not in the agenda`() {
        val tuesday = entry(5, "Kelas Basdat", "Basdat", 5, "10:00", "11:40")
        val onThursday = hourLater.copy(
            oldDate = SaidDate(weekday = SaidWeekday.THURSDAY), quotes = hourLater.quotes.copy(old = "Kamis"),
        )
        val message = "Kelas Basdat Selasa dan Kamis diundur sejam"
        val sheet = sheet(message, hourLater, onThursday, agenda = listOf(tuesday))
        val after = sheet.row<Row.Moved>(0).after
        assertEquals(hour("11:00"), after.start)
        assertEquals(listOf(after), sheet.row<Row.Known>(1).events)
        assertEquals(listOf(Changed(tuesday, after)), sheet.changes().changed)

        val own = sheet.include(1, true).row<Row.New>(1)
        assertEquals(january(7), own.event.date)
        assertEquals(setOf(Field.TIME), own.draft.check)
    }

    @Test
    fun `an entry without an hour that moves by an hour`() {
        val rapatBasdat = entry(5, "Rapat angkatan", "", 5, kind = Kind.MEETING).copy(timeWords = "ba'da Isya")
        val message = "Rapat angkatan besok diundur 1 jam"
        val item = FoundItem(
            action = Action.CHANGE, kind = Kind.MEETING, title = "Rapat angkatan", shiftMinutes = 60,
            oldDate = SaidDate(relative = Relative.TOMORROW),
            quotes = Quotes(title = "Rapat angkatan", time = "diundur 1 jam", old = "besok"),
        )
        val opened = sheet(message, item, agenda = listOf(rapatBasdat))
        assertEquals(rapatBasdat, opened.row<Row.WhichHour>().event)
        assertEquals("Satu jadwal pindah" to "Pilih jamnya dulu", titleAndButton(opened))

        val picked = opened.pickHour(0, hour("20:30")).row<Row.Moved>().after
        assertEquals(january(5).atTime(20, 30), picked.date.atTime(picked.start))
        assertEquals("", picked.timeWords)

        val unknown = opened.pickHour(0, null).row<Row.Moved>().after
        assertNull(unknown.start)
        assertEquals("ba'da Isya diundur 1 jam", unknown.timeWords)
        assertEquals("Satu jadwal pindah" to "Pindahkan jadwal", titleAndButton(opened.pickHour(0, null)))

        // The form can still give one.
        val typed = opened.pickHour(0, null).edited { copy(start = hour("21:00")) }.row<Row.Moved>().after
        assertEquals(january(5).atTime(21, 0), typed.date.atTime(typed.start))
        assertEquals("", typed.timeWords)
    }

    @Test
    fun `two rows for the same entry are one change`() {
        val toFriday = quizMoves.copy(startTime = "")
        val toLab = quizMoves.copy(date = SaidDate(), startTime = "", oldDate = SaidDate(), place = "Lab 3B")
        // Without its text nothing tells that the entry got its news from this picture already.
        val picture = MessageSheet(CleanText(emptyList()), listOf(toFriday, toLab), agenda, now)
        val first = picture.row<Row.Moved>(0)
        val second = picture.row<Row.Moved>(1)
        assertEquals(first.after, second.before)
        assertEquals(january(8) to "Lab 3B", second.after.date to second.after.place)
        assertEquals(listOf(Changed(basdat, second.after)), picture.changes().changed)

        // Left out, the first one leaves no trace in the second.
        val only = picture.include(0, false).changes().changed.single()
        assertEquals(basdat, only.before)
        assertEquals(january(7) to "Lab 3B", only.after.date to only.after.place)
    }

    // Cancellations

    private val allOff = FoundItem(
        action = Action.CANCEL, kind = Kind.CLASS, title = "Semua kelas",
        oldDate = SaidDate(weekday = SaidWeekday.THURSDAY), quotes = Quotes(title = "semua kelas", old = "Kamis"),
    )

    @Test
    fun `two of three classes do not take place`() {
        val classes = listOf(
            entry(5, "Kelas Statistika", "Statistika", 7, "08:00"),
            entry(6, "Kelas PBO", "PBO", 7, "10:00"),
            entry(7, "Kelas Sisop", "Sisop", 7, "13:00"),
        )
        val opened = sheet("semua kelas Kamis libur", allOff, agenda = classes)
        assertEquals(classes, opened.row<Row.WhichEntry>().entries)
        assertEquals("Yang mana yang batal?" to "Pilih jadwalnya dulu", titleAndButton(opened))

        val picked = opened.pickEntries(0, setOf(5, 7))
        val changed = picked.row<Row.Cancelled>().changed
        assertEquals(listOf(classes[0], classes[2]), changed.map { it.before })
        assertTrue(changed.all { it.after.state == State.CANCELLED && it.after.date == january(7) })
        assertEquals("2 jadwal batal" to "Tandai batal", titleAndButton(picked))
        assertEquals(Changes(changed = changed), picked.changes())
        assertTrue(opened.pickEntries(0, emptySet()).rows[0] is Row.NotThere)
    }

    private val classOff = FoundItem(
        action = Action.CANCEL, kind = Kind.CLASS, title = "Kelas Jarkom", course = "Jarkom",
        oldDate = SaidDate(weekday = SaidWeekday.WEDNESDAY), quotes = Quotes(title = "Kelas Jarkom", old = "Rabu"),
    )

    @Test
    fun `a cancellation of something that is not in the agenda`() {
        val sheet = sheet("Kelas Jarkom Rabu kosong", classOff, agenda = listOf(rapat))
        assertTrue(sheet.rows[0] is Row.NotThere)
        assertTrue(sheet.isReady)
        assertTrue(sheet.changes().isEmpty)
        assertEquals("Tidak ada yang disimpan" to "Tutup", titleAndButton(sheet))
        assertFalse(sheet.include(0, true).rows[0].isIncluded)
    }

    @Test
    fun `a cancellation of what is cancelled already`() {
        val cancelled = jarkom.copy(state = State.CANCELLED)
        val sheet = sheet("Kelas Jarkom Rabu kosong", classOff, agenda = listOf(cancelled))
        assertEquals(listOf(cancelled), sheet.row<Row.Known>().events)
        assertEquals("Sudah ada di jadwalmu" to "Tutup", titleAndButton(sheet))
        // A cancellation cannot become an entry of its own.
        assertEquals(sheet.rows, sheet.include(0, true).rows)
    }

    // The same thing again

    @Test
    fun `the same message a second time changes nothing`() {
        val news = sheet(examMessage, exam, report).pickDay(0, january(9))
        val messages = listOf(
            Triple(examMessage, listOf(exam, report), saved(news, emptyList())),
            Triple(quizMessage, listOf(quizMoves), saved(sheet(quizMessage, quizMoves, agenda = agenda), agenda)),
            Triple(
                "Kelas Jarkom Rabu kosong", listOf(classOff),
                saved(sheet("Kelas Jarkom Rabu kosong", classOff, agenda = agenda), agenda),
            ),
        )
        for ((message, items, after) in messages) {
            val again = sheet(message, *items.toTypedArray(), agenda = after)
            // The day of the exam has to be picked again before it is recognised.
            val answered = if (again.isReady) again else again.pickDay(0, january(9))
            assertTrue(message, answered.rows.all { it is Row.Known })
            assertTrue(message, answered.changes().isEmpty)
            assertEquals(message, "Sudah ada di jadwalmu" to "Tutup", titleAndButton(answered))
        }
    }

    @Test
    fun `the same week later in other words is not another week`() {
        val later = FoundItem(
            action = Action.CHANGE, kind = Kind.EXAM, title = "Kuis basdat", course = "basdat",
            oldDate = SaidDate(weekday = SaidWeekday.THURSDAY), shiftDays = 7,
            quotes = Quotes(title = "Kuis basdat", date = "seminggu", old = "Kamis"),
        )
        val after = saved(sheet("Kuis basdat Kamis diundur seminggu", later, agenda = agenda), agenda)
        assertEquals(january(14), after.single { it.id == basdat.id }.date)

        val message = "Info: kuis basdat hari Kamis mundur seminggu ya"
        assertTrue(sheet(message, later, agenda = after).rows.single() is Row.Known)
        // Both Thursdays can be meant, or the message names none.
        val weeks = listOf(january(14), january(21))
        val onThursday = sheet(message, later, agenda = after, now = january(7).atTime(7, 0))
        assertEquals(weeks, onThursday.row<Row.WhichDay>().ask.options)
        val noDay = sheet("Info: kuis basdat mundur seminggu", later.copy(oldDate = SaidDate()), agenda = after)
        assertEquals(weeks, noDay.row<Row.WhichDay>().ask.options)
        assertTrue(noDay.pickDay(0, january(14)).rows.single() is Row.Known)
        // And this one can only be a second delay.
        val second = later.copy(oldDate = SaidDate(day = 14))
        assertEquals(january(21), sheet("Kuis basdat tgl 14 mundur seminggu", second, agenda = after)
            .row<Row.Moved>().after.date)
    }

    @Test
    fun `reading again does not offer the class of next week`() {
        val nextWeek = entry(5, "Kelas Jaringan Komputer", "Jaringan Komputer", 13, "10:00", "11:40")
        val classes = listOf(jarkom, nextWeek)
        val text = "Kelas Jarkom Rabu pindah ke Jumat jam 13"
        val move = FoundItem(
            action = Action.CHANGE, kind = Kind.CLASS, title = "Kelas Jarkom", course = "Jarkom",
            date = SaidDate(weekday = SaidWeekday.FRIDAY), startTime = "13:00",
            oldDate = SaidDate(weekday = SaidWeekday.WEDNESDAY),
        )
        val first = sheet(text, move, agenda = classes).pickEntries(0, setOf(jarkom.id)).pickDay(0, january(8))
        val once = saved(first, classes)
        assertEquals(january(8), once.first().date)

        val again = sheet(text, move, agenda = once)
        assertEquals(listOf(once.first()), again.row<Row.Known>().events)
        assertTrue(again.changes().isEmpty)

        // Whoever does mean the other one can still say so.
        assertEquals(nextWeek, again.pickEntries(0, setOf(nextWeek.id)).pickDay(0, january(15)).row<Row.Moved>().before)
    }

    @Test
    fun `what is there already can be saved as well`() {
        val once = saved(sheet(examMessage, report), emptyList())
        val twice = sheet(examMessage, report, agenda = once).include(0, true)
        assertEquals(january(6), twice.row<Row.New>().event.date)
        assertEquals(listOf(0L), twice.changes().added.map { it.id })
        assertTrue(twice.include(0, false).rows[0] is Row.Known)

        val moved = saved(sheet(quizMessage, quizMoves, agenda = agenda), agenda)
        val own = sheet(quizMessage, quizMoves, agenda = moved).include(0, true).row<Row.New>()
        assertFalse(own.wasNotFound)
        assertEquals(january(8).atTime(9, 0), own.event.date.atTime(own.event.start))
    }

    private val reminder = FoundItem(
        kind = Kind.EXAM, title = "Kuis Basdat", course = "Basdat", date = SaidDate(weekday = SaidWeekday.THURSDAY),
        startTime = "08:00", quotes = Quotes(title = "kuis Basdat", date = "Kamis", time = "jam 08.00"),
    )
    private val reminderMessage = "Jangan lupa kuis Basdat Kamis jam 08.00 di Ruang 305, bawa kalkulator"

    @Test
    fun `a repeated announcement without anything new`() {
        val sheet = sheet(reminderMessage, reminder, agenda = agenda)
        assertEquals(listOf(basdat), sheet.row<Row.Known>().events)
        assertTrue(sheet.changes().isEmpty)
    }

    @Test
    fun `a repeated announcement that adds something`() {
        val more = reminder.copy(place = "Ruang 305", bring = listOf("kalkulator"))
        val sheet = sheet(reminderMessage, more, agenda = agenda)
        val row = sheet.row<Row.Completed>()
        val after = basdat.copy(
            place = "Ruang 305", bring = listOf("kalkulator"), message = reminderMessage, quotes = more.quotes,
        )
        assertEquals(Changed(basdat, after), Changed(row.before, row.after))
        assertEquals("Ruang 305, bawa kalkulator", SheetWording.additions(row))
        assertEquals("Satu jadwal dilengkapi" to "Lengkapi jadwal", titleAndButton(sheet))
        assertEquals(Changes(changed = listOf(Changed(basdat, after))), sheet.changes())
        assertTrue(sheet.include(0, false).changes().isEmpty)
        // Not that one after all.
        assertTrue(sheet.pickEntries(0, emptySet()).rows[0] is Row.New)
    }

    @Test
    fun `an old announcement does not bring back the old day`() {
        val moved = basdat.copy(date = january(8), movedFrom = january(7))
        val more = reminder.copy(place = "Ruang 305")
        assertEquals(listOf(moved), sheet(reminderMessage, more, agenda = listOf(moved)).row<Row.Known>().events)
    }

    @Test
    fun `an announcement of something that was cancelled brings it back`() {
        val cancelled = basdat.copy(state = State.CANCELLED)
        val row = sheet(reminderMessage, reminder, agenda = listOf(cancelled)).row<Row.Completed>()
        assertEquals(State.ACTIVE, row.after.state)
        assertEquals("tidak jadi batal", SheetWording.additions(row))
    }

    @Test
    fun `a deadline that is done stays done`() {
        val done = laporan.copy(state = State.DONE)
        val item = FoundItem(
            kind = Kind.DEADLINE, title = "Laporan 2 PBO", course = "PBO",
            date = SaidDate(relative = Relative.TOMORROW), startTime = "23:59",
            quotes = Quotes(title = "laporan 2 PBO", date = "besok"),
        )
        val sheet = sheet("Reminder laporan 2 PBO besok", item, agenda = listOf(done))
        assertEquals(listOf(done), sheet.row<Row.Known>().events)
        val linked = item.copy(link = "s.id/pbo2")
        val completed = sheet("Reminder laporan 2 PBO besok di s.id/pbo2", linked, agenda = listOf(done))
        assertEquals(State.DONE, completed.row<Row.Completed>().after.state)
    }

    // The day the message was sent

    private val tomorrow = FoundItem(
        kind = Kind.EXAM, title = "Kuis Jarkom", course = "Jarkom", date = SaidDate(relative = Relative.TOMORROW),
        startTime = "10:00", quotes = Quotes(title = "kuis Jarkom", date = "besok", time = "jam 10.00"),
    )
    private val tomorrowMessage = "Info: besok kuis Jarkom jam 10.00"

    @Test
    fun `besok counts from today until the user says otherwise`() {
        val opened = sheet(tomorrowMessage, tomorrow)
        assertTrue(opened.showsSendingDay)
        assertFalse(opened.needsSendingDay)
        assertEquals(january(4), opened.sendingDay)
        assertEquals(january(5), opened.row<Row.New>().event.date)

        val late = opened.countFrom(yesterday)
        assertEquals(yesterday, late.sendingDay)
        assertEquals(january(4), late.row<Row.New>().event.date)
        assertFalse(sheet(examMessage, exam).showsSendingDay)
    }

    @Test
    fun `counting from yesterday keeps what the user decided`() {
        val opened = sheet("$tomorrowMessage. Senin kuis PBO", tomorrow, quizOnMonday("PBO"))
            .pickDay(1, january(11))

        val withTitle = opened.edited { copy(title = "Kuis Jarkom bab 3") }.countFrom(yesterday)
        assertEquals("Kuis Jarkom bab 3", withTitle.row<Row.New>(0).event.title)
        assertEquals(january(4), withTitle.row<Row.New>(0).event.date)
        assertEquals(january(11), withTitle.row<Row.New>(1).event.date)

        val withDay = opened.edited { copy(date = january(7)) }.countFrom(yesterday)
        assertEquals(january(7), withDay.row<Row.New>(0).event.date)
        // In either order.
        assertEquals(withDay.rows, opened.countFrom(yesterday).edited { copy(date = january(7)) }.rows)
    }

    @Test
    fun `leaving out and back in is no wish for a second entry`() {
        val quizToday = entry(5, "Kuis Jarkom", "Jarkom", 4, "10:00", kind = Kind.EXAM)
        val opened = sheet(tomorrowMessage, tomorrow, agenda = listOf(quizToday))
        assertTrue(opened.rows[0] is Row.New)
        assertTrue(opened.include(0, false).include(0, true).countFrom(yesterday).rows[0] is Row.Known)
    }

    @Test
    fun `after midnight the day has to be chosen`() {
        val opened = sheet(tomorrowMessage, tomorrow, now = january(5).atTime(0, 30))
        assertTrue(opened.needsSendingDay)
        assertFalse(opened.isReady)
        assertEquals("Pilih hari kirimnya dulu", SheetWording.saveButton(opened))
        assertThrows(IllegalStateException::class.java) { opened.changes() }

        val chosen = opened.countFrom(january(4))
        assertFalse(chosen.needsSendingDay)
        assertTrue(chosen.isReady)
        assertEquals(january(5), chosen.row<Row.New>().event.date)
        assertTrue(opened.countFrom(january(5)).isReady)
        assertFalse(sheet(tomorrowMessage, tomorrow, now = january(5).atTime(4, 0)).needsSendingDay)
        assertFalse(sheet(examMessage, exam, now = january(5).atTime(0, 30)).needsSendingDay)
    }

    @Test
    fun `a sheet that stays open over midnight keeps its day`() {
        val opened = sheet(tomorrowMessage, tomorrow, now = january(4).atTime(23, 58))
        val later = opened.withAgenda(emptyList(), january(5).atTime(0, 2))
        assertTrue(later.isReady)
        assertEquals(opened.rows, later.rows)
        val unanswered = sheet(tomorrowMessage, tomorrow, now = january(5).atTime(0, 30))
        assertTrue(unanswered.withAgenda(emptyList(), january(5).atTime(0, 40)).needsSendingDay)
    }

    @Test
    fun `a WhatsApp header tells the day`() {
        val message = "[3/1 21.10] Rina: $tomorrowMessage"
        val sheet = sheet(message, tomorrow, now = january(4).atTime(0, 30))
        assertEquals(tomorrowMessage, sheet.message)
        assertFalse(sheet.showsSendingDay)
        assertTrue(sheet.isReady)
        assertEquals(january(4), sheet.row<Row.New>().event.date)
        assertEquals(sheet.rows, sheet.countFrom(january(1)).rows)
    }

    @Test
    fun `a header from just after midnight leaves the day open`() {
        val today = january(5).atTime(7, 0)
        val opened = sheet("[5/1 00.15] Ketua: $tomorrowMessage", tomorrow, now = today)
        assertTrue(opened.showsSendingDay)
        assertTrue(opened.needsSendingDay)
        assertEquals(january(5), opened.sendingDay)
        assertEquals(january(5), opened.countFrom(january(4)).row<Row.New>().event.date)
        assertEquals(january(6), opened.countFrom(january(5)).row<Row.New>().event.date)

        // Pasted days later it is still about the day in the header.
        val late = sheet("[1/5, 12:15 AM] Ketua: $tomorrowMessage", tomorrow, now = january(8).atTime(7, 0))
        assertEquals(january(5), late.sendingDay)
        assertTrue(late.needsSendingDay)
        for (hour in listOf("04.00", "12:15 PM")) {
            assertFalse(sheet("[5/1 $hour] Ketua: $tomorrowMessage", tomorrow, now = today).needsSendingDay)
        }
        assertFalse(sheet("[5/1 00.15] Ketua: $examMessage", exam, now = today).needsSendingDay)
    }

    @Test
    fun `after midnight nobody is asked when both days give the same`() {
        val night = january(5).atTime(0, 30)
        val thursday = tomorrow.copy(
            date = SaidDate(weekday = SaidWeekday.THURSDAY, relative = Relative.THIS),
            quotes = Quotes(title = "kuis Jarkom", date = "Kamis ini", time = "jam 10.00"),
        )
        val message = "Info: Kamis ini kuis Jarkom jam 10.00"
        val header = sheet("[5/1 00.15] Ketua: $message", thursday, now = january(5).atTime(7, 0))
        for (opened in listOf(sheet(message, thursday, now = night), header)) {
            assertFalse(opened.needsSendingDay)
            assertTrue(opened.isReady)
            assertFalse(opened.isDayOpen(0))
            assertEquals(january(7), opened.row<Row.New>().event.date)
            // It can still be another day.
            assertTrue(opened.showsSendingDay)
            assertEquals(january(5), opened.sendingDay)
            assertEquals(january(14), opened.countFrom(january(9)).row<Row.New>().event.date)
        }
        // One row for which it matters is enough.
        assertTrue(sheet("$message. $tomorrowMessage", thursday, tomorrow, now = night).needsSendingDay)
    }

    @Test
    fun `after midnight a day that was typed is an answer too`() {
        val opened = sheet(tomorrowMessage, tomorrow, now = january(5).atTime(0, 30))
        assertTrue(opened.needsSendingDay)
        assertFalse(opened.edited { copy(date = january(7)) }.needsSendingDay)
    }

    @Test
    fun `two messages from after midnight each count from their own night`() {
        val pbo = tomorrow.copy(title = "Kuis PBO", course = "PBO", quotes = Quotes("kuis PBO", "besok", "jam 10.00"))
        val pasted = "[4/1 00.15] Ketua: $tomorrowMessage\n[6/1 00.30] Ketua: Info: besok kuis PBO jam 10.00"
        val opened = sheet(pasted, tomorrow, pbo, now = january(6).atTime(7, 0))
        val before = opened.countFrom(yesterday)
        assertEquals(listOf(4, 6), before.rows.map { (it as Row.New).event.date.dayOfMonth })
    }

    // The form

    @Test
    fun `what came from the form counts and needs no check`() {
        val item = exam.copy(unsure = listOf(Field.PLACE, Field.TIME))
        val opened = sheet(examMessage, item).pickDay(0, january(9))
        assertEquals(setOf(Field.PLACE, Field.TIME), opened.row<Row.New>().draft.check)
        val edited = opened.edited { copy(place = "Lab 5", start = hour("11:00"), kind = Kind.DEADLINE) }
        val typed = opened.row<Row.New>().event.copy(place = "Lab 5", start = hour("11:00"), kind = Kind.DEADLINE)
        assertEquals(typed.copy(end = null), edited.changes().added.single())
        assertEquals(emptySet<Field>(), edited.row<Row.New>().draft.check)
        // Another day in the row counts for more than the day in the form before it.
        assertEquals(january(8), edited.pickDay(0, january(8)).row<Row.New>().event.date)
    }

    @Test
    fun `the form on an entry that moves`() {
        val opened = sheet(quizMessage, quizMoves, agenda = agenda)
        val after = opened.row<Row.Moved>().after
        val typed = opened.edited { copy(title = "Kuis 1 Basdat", date = january(12)) }.row<Row.Moved>()
        assertEquals(basdat, typed.before)
        assertEquals(after.copy(title = "Kuis 1 Basdat", date = january(12)), typed.after)
        val back = opened.edited { copy(date = january(7)) }.row<Row.Moved>().after
        assertNull(back.movedFrom)
    }

    @Test
    fun `the form belongs to the entry that was in it`() {
        val quiz = entry(5, "Kuis Jarkom", "Jarkom", 8, "13:00", kind = Kind.EXAM)
        val opened = sheet("yang jarkom diundur seminggu ya", weekLater, agenda = agenda + quiz)
            .pickEntries(0, setOf(5))
        val typed = opened.edited { copy(title = "Kuis susulan", date = january(20)) }
        val other = typed.pickEntries(0, setOf(1)).row<Row.Moved>()
        assertEquals("Kelas Jaringan Komputer" to january(13), other.after.title to other.after.date)
    }

    @Test
    fun `the form on something that is in the agenda already`() {
        val unsure = reminder.copy(place = "Ruang 305", unsure = listOf(Field.TIME))
        val completed = sheet(reminderMessage, unsure, agenda = agenda)
        assertEquals(setOf(Field.TIME, Field.PLACE), completed.row<Row.Completed>().draft.check)
        val edited = completed.edited { copy(note = "Buku tertutup", date = january(8)) }
        assertEquals(emptySet<Field>(), edited.row<Row.Completed>().draft.check)
        val after = completed.row<Row.Completed>().after
        val changed = Changed(basdat, after.copy(note = "Buku tertutup", date = january(8)))
        assertEquals(changed, edited.changes().changed.single())

        // Another sheet saved the same message in the meantime. What was typed here still counts.
        val stored = after.copy(savedAt = now)
        val late = edited.withAgenda(agenda - basdat + stored, now)
        assertFalse(late.isStill(edited))
        val left = Changed(stored, stored.copy(note = "Buku tertutup", date = january(8)))
        assertEquals(left, late.changes().changed.single())
        assertTrue(completed.withAgenda(agenda - basdat + stored, now).rows.single() is Row.Known)
    }

    @Test
    fun `only what was changed in the form counts`() {
        val opened = sheet(quizMessage, quizMoves, agenda = agenda)
        val noted = opened.edited { copy(note = "bawa kartu") }
        // The room and the title are changed elsewhere, while the sheet is open or even the form.
        val now = basdat.copy(place = "Ruang 101", title = "Kuis 2 Basis Data")
        val elsewhere = agenda - basdat + now
        val form = checkNotNull(opened.rows.single().toForm())
        val back = opened.withAgenda(elsewhere, this.now).edit(0, form.copy(note = "bawa kartu"), form)
        for (sheet in listOf(noted.withAgenda(elsewhere, this.now), back)) {
            val after = sheet.row<Row.Moved>().after
            assertEquals("Ruang 101" to "Kuis 2 Basis Data", after.place to after.title)
            assertEquals("bawa kartu", after.note)
        }
    }

    @Test
    fun `an entry that goes back to its old day in the form was not moved`() {
        val moved = basdat.copy(date = january(8), movedFrom = january(6))
        val onFriday = reminder.copy(date = SaidDate(weekday = SaidWeekday.FRIDAY), place = "Ruang 305")
        val opened = sheet(reminderMessage, onFriday, agenda = listOf(moved))
        val after = opened.row<Row.Completed>().after
        assertEquals(january(6), after.movedFrom)
        assertNull(opened.edited { copy(date = january(6)) }.row<Row.Completed>().after.movedFrom)
    }

    // Several things at once

    @Test
    fun `a message with all three kinds`() {
        val message = "Kelas Jarkom Rabu kosong. $quizMessage. $examMessage"
        val opened = sheet(message, exam, report, classOff, quizMoves, agenda = agenda)
        assertEquals("Ada 4 perubahan" to "Pilih harinya dulu", titleAndButton(opened))
        val sheet = opened.pickDay(0, january(9))
        assertEquals("Ada 4 perubahan" to "Simpan 4 perubahan", titleAndButton(sheet))
        val changes = sheet.changes()
        assertEquals(listOf("Ujian praktikum Jarkom", "Laporan praktikum Jarkom"), changes.added.map { it.title })
        assertEquals(listOf(jarkom, basdat), changes.changed.map { it.before })
        assertEquals(emptyList<Event>(), changes.removed)
    }

    @Test
    fun `a new item that repeats a change is recognised, also when it comes first`() {
        val onFriday = reminder.copy(
            date = SaidDate(weekday = SaidWeekday.FRIDAY, day = 8, month = 1), startTime = "09:00",
        )
        val sheet = sheet(quizMessage, onFriday, quizMoves, agenda = agenda)
        val moved = sheet.row<Row.Moved>(1)
        assertEquals(listOf(moved.after), sheet.row<Row.Known>(0).events)
        // Without the change it is something new.
        assertTrue(sheet.include(1, false).rows[0] is Row.New)
    }

    @Test
    fun `clashes with the agenda and inside the message`() {
        val evening = tomorrow.copy(
            title = "Futsal", course = "", kind = Kind.OTHER, date = SaidDate(day = 8, month = 1), startTime = "20:00",
        )
        val sheet = sheet("Futsal tanggal 8 Januari jam 20.00", evening, agenda = agenda)
        assertEquals(Clash(rapat, isSure = false), sheet.row<Row.New>().clash)

        val together = sheet("$tomorrowMessage, PBO juga", tomorrow, tomorrow.copy(title = "Kuis PBO", course = "PBO"))
        val (first, second) = together.rows.map { it as Row.New }
        assertEquals(Clash(second.event, isSure = true), first.clash)
        assertEquals(Clash(first.event, isSure = true), second.clash)
        assertNull(together.include(0, false).row<Row.New>(1).clash)
    }

    @Test
    fun `no clash with what the message cancels or moves away`() {
        val replacement = tomorrow.copy(
            title = "Kuis PBO", course = "PBO", date = SaidDate(weekday = SaidWeekday.WEDNESDAY),
            quotes = Quotes(title = "kuis PBO", date = "Rabu"),
        )
        val message = "Kelas Jarkom Rabu kosong, diganti kuis PBO jam 10.00"
        val sheet = sheet(message, replacement, classOff, agenda = agenda)
        assertNull(sheet.row<Row.New>(0).clash)
        val kept = sheet.include(1, false)
        assertEquals(Clash(jarkom, isSure = true), kept.row<Row.New>(0).clash)

        // The quiz moves to the hour of the meeting and leaves its own hour behind.
        val toMeeting = quizMoves.copy(startTime = "19:30")
        assertEquals(rapat, sheet(quizMessage, toMeeting, agenda = agenda).row<Row.Moved>().clash?.event)
    }

    @Test
    fun `the agenda changed while the sheet was open`() {
        val message = "Laporan 2 PBO diundur ke Kamis"
        val item = FoundItem(
            action = Action.CHANGE, kind = Kind.DEADLINE, title = "Laporan 2 PBO", course = "PBO",
            date = SaidDate(weekday = SaidWeekday.THURSDAY), quotes = Quotes(title = "Laporan 2 PBO", date = "Kamis"),
        )
        val opened = sheet(message, item, agenda = agenda)
        val edited = opened.edited { copy(note = "Lewat LMS") }

        val done = laporan.copy(state = State.DONE)
        val now = edited.withAgenda(agenda - laporan + done, now.plusMinutes(5))
        val changed = now.changes().changed.single()
        assertEquals(done, changed.before)
        assertEquals(State.DONE, changed.after.state)
        assertEquals(january(7) to "Lewat LMS", changed.after.date to changed.after.note)

        val deleted = edited.pickEntries(0, setOf(4)).withAgenda(agenda - laporan, this.now)
        assertTrue(deleted.row<Row.New>().wasNotFound)
    }

    @Test
    fun `the words that are marked`() {
        fun words(sheet: MessageSheet) =
            sheet.marks().map { Triple(sheet.message.substring(it.range), it.entry, it.isSure) }
        val opened = sheet(examMessage, exam, report)
        assertEquals(
            listOf(
                Triple("Ujian praktikum Jarkom", 0, true), Triple("Jumat 9 Januari", 0, false),
                Triple("jam 10.00", 0, true), Triple("Lab 3B", 0, true), Triple("bawa KTM", 0, true),
                Triple("Laporannya", 1, true), Triple("Rabu jam 23.59", 1, true),
            ),
            words(opened),
        )
        val answered = opened.pickDay(0, january(9)).include(1, false)
        assertTrue(answered.marks().all { it.isSure && it.entry == 0 })
    }

    // Whatever comes

    private fun checkWhatAlwaysHolds(sheet: MessageSheet, agenda: List<Event>) {
        assertEquals(sheet.items.indices.toList(), sheet.rows.map { it.item })
        assertTrue(SheetWording.title(sheet).isNotEmpty() && SheetWording.saveButton(sheet).isNotEmpty())
        for (row in sheet.rows) {
            if (row is Row.Question) assertTrue(SheetWording.question(row).endsWith("?"))
            if (row is Row.WhichDay) assertTrue(SheetWording.reason(row, sheet.items[row.item].date).endsWith("."))
        }
        sheet.marks()
        if (!sheet.isReady) {
            assertThrows(IllegalStateException::class.java) { sheet.changes() }
            return
        }
        val changes = sheet.changes()
        val included = sheet.rows.filter { it.isIncluded }
        assertEquals(included.filterIsInstance<Row.New>().map { it.event }, changes.added)
        val changed = included.flatMap { row ->
            when (row) {
                is Row.Moved -> listOf(row.before.id)
                is Row.Completed -> listOf(row.before.id)
                is Row.Cancelled -> row.changed.map { it.before.id }
                else -> emptyList()
            }
        }
        assertEquals(changed.distinct().sorted(), changes.changed.map { it.before.id }.sorted())
        assertTrue(changes.changed.all { it.before in agenda && it.before.id == it.after.id })
        assertTrue(changes.added.all { it.id == 0L } && changes.removed.isEmpty())
    }

    @Test
    fun `what always holds`() {
        val play = Play(Random(20270104))
        repeat(2000) { round ->
            val agenda = List(play.random.nextInt(6)) { play.entry(it + 1L) }
            val now = january(4).atTime(play.any(1, 10, 23), 0)
            val pasted = play.any(play.message, "[3/1 21.10] Rina: ${play.message}", "")
            val items = List(play.random.nextInt(5)) { play.item() }
            val opened = sheet(pasted, *items.toTypedArray(), agenda = agenda, now = now)
            checkWhatAlwaysHolds(opened, agenda)

            val decisions = mutableListOf<(MessageSheet) -> MessageSheet>()
            var sheet = opened
            repeat(play.random.nextInt(6)) {
                decisions += play.decide(sheet)
                sheet = decisions.last()(sheet)
                checkWhatAlwaysHolds(sheet, agenda)
            }
            val again = decisions.fold(opened) { before, decision -> decision(before) }
            assertEquals("round $round", sheet.rows, again.rows)

            val other = agenda.drop(1).map { it.copy(state = play.any(it.state, State.DONE)) }
            checkWhatAlwaysHolds(sheet.withAgenda(other, now.plusHours(1)), other)
        }
    }

    @Test
    fun `a sheet without items`() {
        val sheet = sheet("Semangat semuanya!")
        assertEquals(emptyList<Row>(), sheet.rows)
        assertTrue(sheet.changes().isEmpty)
        assertEquals("Tidak ada yang disimpan" to "Tutup", titleAndButton(sheet))
    }
}

/** Makes up items, entries and decisions that could be real ones. */
private class Play(val random: Random) {
    val message = "Kuis Jarkom, kelas Basdat, laporan 2 PBO, semua kelas. Senin, Rabu, Jumat 9 Januari, besok, " +
        "jam 7, jam 10 pagi, diundur sejam, diundur seminggu, di Lab 3B, bawa laptop dan KTM"

    fun <T> any(vararg values: T): T = values.random(random)
    private fun day(): LocalDate = LocalDate.of(2027, 1, 4).plusDays(random.nextLong(-5, 12))
    private fun hour(): LocalTime = LocalTime.of(any(0, 7, 10, 19, 23), any(0, 30, 59))

    private fun said(): SaidDate = any(
        SaidDate(),
        SaidDate(weekday = SaidWeekday.entries.random(random)),
        SaidDate(relative = Relative.entries.random(random), inDays = 3),
        SaidDate(weekday = SaidWeekday.FRIDAY, relative = Relative.NEXT),
        SaidDate(weekday = SaidWeekday.FRIDAY, day = 9, month = 1),
        SaidDate(day = any(2, 7, 31), month = any(0, 2), year = any(0, 2026)),
    )

    fun item(): FoundItem {
        val item = FoundItem(
            kind = Kind.entries.random(random),
            title = any("Kuis Jarkom", "Kelas Basdat", "Laporan 2 PBO", "Semua kelas", ""),
            course = any("Jarkom", "Basdat", "PBO", ""),
            place = any("", "Lab 3B"),
            bring = any(emptyList(), listOf("laptop", "KTM")),
            note = any("", "Buku tertutup."),
            quotes = Quotes(
                title = any("kuis Jarkom", "semua kelas"), date = any("Rabu", "besok", ""),
                time = any("jam 7", "diundur sejam"), place = "Lab 3B", bring = "bawa laptop dan KTM",
                old = any("Senin", ""),
            ),
            unsure = Field.entries.filter { random.nextBoolean() },
        )
        val timed = item.copy(
            date = said(), startTime = any("", "07:00", "10:00", "24:00"), endTime = any("", "11:40"),
            timeWords = any("", "ba'da Isya"), shiftDays = any(0, 0, 7, -1),
        )
        val old = any(SaidDate(), said())
        return when (Action.entries.random(random)) {
            Action.NEW -> timed
            Action.CHANGE -> timed.copy(
                action = Action.CHANGE, oldDate = old, oldStartTime = any("", "10:00"),
                shiftMinutes = any(0, 60, -30, 1440),
            )
            Action.CANCEL -> item.copy(action = Action.CANCEL, oldDate = old)
        }
    }

    fun entry(id: Long) = Event(
        id = id,
        title = any("Kuis Jaringan Komputer", "Kelas Basis Data", "Laporan 2 PBO", "Laporan 1 PBO", "Rapat"),
        kind = Kind.entries.random(random),
        course = any("Jarkom", "Basis Data", "PBO", ""),
        date = day(),
        start = any(null, hour()),
        end = any(null, hour()),
        timeWords = any("", "ba'da Isya"),
        message = any("", "Pesan lama", message),
        state = any(State.ACTIVE, State.DONE, State.CANCELLED),
    )

    /** Something the user can do on [sheet]. */
    fun decide(sheet: MessageSheet): (MessageSheet) -> MessageSheet {
        val day = day()
        val hour = any(null, hour())
        val row = sheet.rows.randomOrNull(random) ?: return { it.countFrom(day) }
        val item = row.item
        val isIncluded = random.nextBoolean()
        val most = if (sheet.items[item].action == Action.CANCEL) 3 else 1
        val ids = sheet.choices(item).shuffled(random).take(random.nextInt(most + 1)).map { it.id }.toSet()
        val form = row.toForm()?.let { it.copy(title = "Judul baru", start = hour, date = any(day, it.date)) }
        return when (random.nextInt(8)) {
            0 -> { it -> it.countFrom(day) }
            1 -> { it -> it.include(item, isIncluded) }
            2 -> { it -> it.pickEntries(item, ids) }
            3 -> { it -> it.pickDay(item, day) }
            4 -> { it -> if (form == null) it else it.edit(item, form) }
            else -> when (row) {
                is Row.WhichEntry -> { it -> it.pickEntries(item, setOf(row.entries.first().id)) }
                is Row.WhichDay -> { it -> it.pickDay(item, row.ask.options.firstOrNull() ?: day) }
                is Row.WhichHour -> { it -> it.pickHour(item, hour) }
                else -> { it -> it.pickHour(item, row.draft.otherStart) }
            }
        }
    }
}
