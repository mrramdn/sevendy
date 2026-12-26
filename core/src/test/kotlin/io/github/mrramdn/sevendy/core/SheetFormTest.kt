package io.github.mrramdn.sevendy.core

import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.LocalTime
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What comes back from the form of a row stays, whatever is chosen after that. The 4th of January 2027 is a Monday. */
class SheetFormTest {

    private val now = jan(4).atTime(10, 0)
    private val basdat = weekly(1, "Basis Data", DayOfWeek.TUESDAY, "08:00", "09:40", "Ruang 401")
    private val pbo = weekly(4, "PBO", DayOfWeek.FRIDAY, "13:00", "14:40", "Ruang 201")
    private val table = Timetable(listOf(basdat, pbo))
    private val nine = LocalTime.of(9, 0)
    private val ten = LocalTime.of(10, 0)

    private fun sheet(
        message: String,
        vararg items: FoundItem,
        table: Timetable = this.table,
        saved: List<Event> = emptyList(),
        now: LocalDateTime = this.now,
    ) = MessageSheet(ChatText.clean(message, now.toLocalDate()), items.toList(), table.agenda(saved), now, table)

    private fun MessageSheet.once(): Event = (rows.single() as Row.Moved).after
    private fun MessageSheet.always(): WeeklyClass = (rows.single() as Row.ClassChanged).after
    private fun MessageSheet.newClass(): WeeklyClass = (rows.single() as Row.NewClass).new

    /** What the switch "Berulang tiap minggu" in the form does. */
    private fun EventForm.everyWeek(): EventForm =
        copy(isWeekly = true, weekdays = weekdays.ifEmpty { setOfNotNull(date?.dayOfWeek) })

    @Test
    fun `the form of a row can switch between once and every week`() {
        val item = line("Rapat himpunan", SaidWeekday.FRIDAY, "16:00", "", "Sekre")
            .copy(kind = Kind.MEETING, course = "")
        val sheet = sheet("rapat himpunan Jumat jam 4 di sekre", item.copy(weekly = false))
        val form = checkNotNull(sheet.rows.single().toForm())

        val weekly = sheet.edit(0, form.copy(isWeekly = true, weekdays = setOf(DayOfWeek.THURSDAY)))
        assertEquals(DayOfWeek.THURSDAY, (weekly.rows.single() as Row.NewClass).new.weekday)

        val again = checkNotNull(weekly.rows.single().toForm())
        val once = weekly.edit(0, again.copy(isWeekly = false, date = jan(15)))
        assertEquals(jan(15), (once.rows.single() as Row.New).event.date)
        // Nothing happens as long as there is a mistake in it.
        assertEquals(once.rows, once.edit(0, form.copy(title = "")).rows)
    }

    @Test
    fun `a class that is no weekly one after all keeps its course`() {
        val item = line("Kelas pengganti Basis Data", SaidWeekday.FRIDAY, "13:00", "14:40", "401")
            .copy(course = "Basis Data")
        val sheet = sheet("Kelas pengganti Basis Data Jumat jam 13.00 di 401", item)
        assertTrue(sheet.rows.single() is Row.NewClass)
        val once = sheet.edited { copy(isWeekly = false, date = jan(8)) }.rows.single() as Row.New
        assertEquals(jan(8) to "Basis Data", once.event.date to once.event.course)
    }

    @Test
    fun `the form of a class that changes for good`() {
        val news = change("basdat", SaidDate(relative = Relative.NEXT_WEEK), place = "Lab 2", weekly = true)
        val sheet = sheet("mulai minggu depan basdat di Lab 2", news)
        val form = checkNotNull(sheet.rows.single().toForm())
        val after = (sheet.edit(0, form.copy(place = "Lab 3")).rows.single() as Row.ClassChanged).after
        assertEquals("Lab 3", after.place)
        assertEquals(jan(11), after.firstDay)
    }

    @Test
    fun `what was typed for one time also counts for good`() {
        val news = change("basdat", on(SaidWeekday.WEDNESDAY), tomorrow, "13:00", "Lab 3B")
        val opened = sheet("kelas basdat besok pindah ke Rabu jam 13.00 di Lab 3B", news)
        val once = opened.edited {
            copy(start = LocalTime.of(14, 0), end = LocalTime.of(15, 40), place = "Ruang 999", note = "bawa KTM")
        }
        val always = once.forGood(0, true)
        val after = (always.rows.single() as Row.ClassChanged).after
        assertEquals(DayOfWeek.WEDNESDAY, after.weekday)
        assertEquals(LocalTime.of(14, 0) to LocalTime.of(15, 40), after.start to after.end)
        assertEquals("Ruang 999" to "bawa KTM", after.place to after.note)
        assertEquals(once.rows, always.forGood(0, false).rows)
        assertTrue(always.rows.single().draft.check.isEmpty())

        // The day as well, and an exam still comes only once.
        val other = once.edited { copy(date = jan(7), kind = Kind.EXAM) }.forGood(0, true)
        val thursday = (other.rows.single() as Row.ClassChanged).after
        assertEquals(DayOfWeek.THURSDAY to Kind.CLASS, thursday.weekday to thursday.kind)
        assertEquals("Ruang 999", thursday.place)
        assertEquals(jan(7) to Kind.EXAM, other.forGood(0, false).once().let { it.date to it.kind })
    }

    @Test
    fun `what was typed for good also counts for one time`() {
        val news = change("basdat", on(SaidWeekday.WEDNESDAY), tomorrow, "13:00", "Lab 3B")
        val opened = sheet("kelas basdat besok pindah ke Rabu jam 13.00 di Lab 3B", news)
        val always = opened.forGood(0, true)
            .edited { copy(start = LocalTime.of(16, 0), end = LocalTime.of(17, 40), place = "Aula") }
        val once = always.forGood(0, false)
        assertEquals(jan(6) to LocalTime.of(16, 0), once.once().date to once.once().start)
        assertEquals("Aula" to LocalTime.of(17, 40), once.once().place to once.once().end)
        assertEquals("Basis Data", once.once().course)
        assertEquals(always.rows, once.forGood(0, true).rows)

        // What was typed last holds, also when that is what the message said.
        val back = once.edited { copy(place = "Lab 3B") }.forGood(0, true)
        assertEquals("Lab 3B", (back.rows.single() as Row.ClassChanged).after.place)
        val friday = back.edited { copy(weekdays = setOf(DayOfWeek.FRIDAY)) }.forGood(0, false).once()
        assertEquals(jan(8) to "Lab 3B", friday.date to friday.place)
        assertEquals(LocalTime.of(16, 0), friday.start)
    }

    @Test
    fun `a weekday that was not changed in the form still counts from the day of sending`() {
        val sunday = jan(3)
        val news = change("pbo", tomorrow, on(SaidWeekday.FRIDAY), "15:00", "Lab 3B")
        val opened = sheet("kelas PBO Jumat pindah ke besok jam 15.00 di Lab 3B", news)
        fun MessageSheet.weekday() = (forGood(0, true).rows.single() as Row.ClassChanged).after.weekday
        assertEquals(DayOfWeek.TUESDAY, opened.weekday())

        val room = opened.edited { copy(place = "Ruang 999") }.countFrom(sunday)
        assertEquals(jan(4) to DayOfWeek.MONDAY, room.once().date to room.weekday())
        assertEquals("Ruang 999", (room.forGood(0, true).rows.single() as Row.ClassChanged).after.place)
        val always = opened.forGood(0, true).edited { copy(place = "Ruang 999") }.countFrom(sunday)
        assertEquals(jan(4) to DayOfWeek.MONDAY, always.forGood(0, false).once().date to always.weekday())

        // A day that was typed stays, also after something else is typed.
        val day = opened.edited { copy(date = jan(7)) }.edited { copy(place = "Aula") }.countFrom(sunday)
        assertEquals(jan(7) to DayOfWeek.THURSDAY, day.once().date to day.weekday())
        val weekday = opened.forGood(0, true).edited { copy(weekdays = setOf(DayOfWeek.THURSDAY)) }
            .edited { copy(place = "Aula") }.countFrom(sunday)
        assertEquals(DayOfWeek.THURSDAY, weekday.weekday())
    }

    @Test
    fun `an entry that is made weekly in the form still counts from the day of sending`() {
        val item = FoundItem(kind = Kind.MEETING, title = "Rapat himpunan", date = tomorrow, startTime = "16:00")
        val opened = sheet("besok rapat himpunan jam 4 sore", item)
        fun MessageSheet.new() = (rows.single() as Row.NewClass).new
        val weekly = opened.edited { copy(isWeekly = true, weekdays = setOf(DayOfWeek.TUESDAY)) }
        assertEquals(DayOfWeek.TUESDAY to jan(5), weekly.new().let { it.weekday to it.firstDay })
        assertEquals(DayOfWeek.MONDAY to jan(4), weekly.countFrom(jan(3)).new().let { it.weekday to it.firstDay })

        val friday = opened.edited { copy(isWeekly = true, weekdays = setOf(DayOfWeek.FRIDAY)) }
        assertEquals(DayOfWeek.FRIDAY, friday.countFrom(jan(3)).new().weekday)
    }

    @Test
    fun `a day that the user chose is also the first one of a weekly event`() {
        // The 9th is a Saturday.
        val open = SaidDate(SaidWeekday.FRIDAY, day = 9, month = 1)
        val item = line("Rapat himpunan", SaidWeekday.FRIDAY, "15:00", "", "Sekre")
            .copy(kind = Kind.MEETING, course = "", date = open, weekly = false)
        val sheet = sheet("Rapat himpunan Jumat 9 Januari jam 15.00", item)
        val picked = sheet.pickDay(0, jan(8)).edited { copy(isWeekly = true, weekdays = setOf(DayOfWeek.FRIDAY)) }
        assertEquals(jan(8), (picked.rows.single() as Row.NewClass).new.firstDay)

        // The same for a day that was changed in the form together with the switch.
        val typed = sheet.pickDay(0, jan(8))
            .edited { copy(date = jan(15), isWeekly = true, weekdays = setOf(DayOfWeek.FRIDAY)) }
        assertEquals(jan(15), (typed.rows.single() as Row.NewClass).new.firstDay)
    }

    @Test
    fun `a day that was typed before the switch to every week is the day of the week`() {
        val item = FoundItem(
            kind = Kind.MEETING, title = "Rapat himpunan", date = on(SaidWeekday.FRIDAY), startTime = "15:00",
        )
        val opened = sheet("Rapat himpunan Jumat jam 15.00", item)
        // The 13th is a Wednesday. The day and the switch each in a form of their own.
        val weekly = opened.edited { copy(date = jan(13)) }.edited { everyWeek() }
        assertEquals(DayOfWeek.WEDNESDAY to jan(13), weekly.newClass().let { it.weekday to it.firstDay })
        // On another weekday, off with another day, and on again.
        val again = weekly.edited { copy(weekdays = setOf(DayOfWeek.MONDAY)) }
            .edited { copy(isWeekly = false, date = jan(14)) }.edited { everyWeek() }
        assertEquals(DayOfWeek.THURSDAY, again.newClass().weekday)

        // The answer to a question about the day is one too. The 9th is a Saturday.
        val asked = sheet("Rapat himpunan Jumat 9 Januari", item.copy(date = SaidDate(SaidWeekday.FRIDAY, 9, 1)))
        assertEquals(DayOfWeek.SATURDAY, asked.pickDay(0, jan(9)).edited { everyWeek() }.newClass().weekday)
    }

    @Test
    fun `a class that is back on its own weekday keeps what else was typed`() {
        val news = change("basdat", on(SaidWeekday.WEDNESDAY), tomorrow)
        val opened = sheet("kelas basdat besok pindah ke Rabu", news).forGood(0, true)
        assertEquals(DayOfWeek.WEDNESDAY, opened.always().weekday)

        val tuesday = setOf(DayOfWeek.TUESDAY)
        val hour = opened.edited { copy(weekdays = tuesday, start = ten, end = LocalTime.of(11, 40)) }
        assertEquals(DayOfWeek.TUESDAY to ten, hour.always().let { it.weekday to it.start })
        assertEquals(ten, hour.changes().timetable?.after?.classes?.last { it.id == basdat.id }?.start)
        // With nothing else there is nothing to save.
        assertTrue(opened.edited { copy(weekdays = tuesday) }.rows.single() is Row.Known)
    }

    @Test
    fun `a session that is changed elsewhere in the meantime goes along with its class`() {
        val opened = sheet("mulai sekarang basdat jam 10", change("basdat", start = "10:00", weekly = true))
        val elsewhere = table.agenda(listOf(basdat.sessionOn(jan(19)).copy(place = "Lab 2")))
        val fresh = opened.withAgenda(elsewhere, now)
        // The row is the same, but what it saved before would leave the old hour on that day.
        assertEquals(opened.rows, fresh.rows)
        assertFalse(fresh.isStill(opened))
        assertEquals(listOf(jan(19) to ten), fresh.changes().changed.map { it.after.date to it.after.start })
        assertTrue(fresh.withAgenda(elsewhere, now).isStill(fresh))

        val lunch = Event(id = 9, title = "Makan siang", date = jan(9))
        assertTrue(opened.withAgenda(table.agenda(listOf(lunch)), now).isStill(opened))
    }

    @Test
    fun `two changes of one class each keep only what was typed in their own form`() {
        val hour = change("basdat", start = "11:00", weekly = true)
        val room = change("basdat", place = "Lab 2", weekly = true)
        val opened = sheet("mulai sekarang basdat jam 11, seterusnya di Lab 2", hour, room)
        fun MessageSheet.saved(): List<String> =
            checkNotNull(changes().timetable).after.classes.last { it.id == basdat.id }
                .let { listOf(it.start.toString(), it.place, it.note) }

        val noted = opened.edited(1) { copy(note = "bawa KTM") }
        assertEquals(listOf("11:00", "Lab 2", "bawa KTM"), noted.saved())
        // The hour in that form came from the other row, so it goes along with what happens there.
        assertEquals(listOf("08:00", "Lab 2", "bawa KTM"), noted.include(0, false).saved())
        val corrected = noted.edited(0) { copy(start = ten, end = null) }
        assertEquals(listOf("10:00", "Lab 2", "bawa KTM"), corrected.saved())
    }

    @Test
    fun `what was typed also counts for the other choice when that one had nothing to say`() {
        // PBO is on Friday anyway, so there is nothing to change for good.
        val news = change("pbo", on(SaidWeekday.FRIDAY, Relative.NEXT_WEEK))
        val opened = sheet("kelas PBO pindah ke Jumat minggu depan", news)
            .pickEntries(0, setOf(sessionId(pbo.id, jan(8))))
        assertTrue(opened.forGood(0, true).rows.single() is Row.Known)

        val typed = opened.edited { copy(start = ten, end = null) }.edited { copy(date = jan(14)) }
        assertEquals(jan(14) to ten, typed.once().let { it.date to it.start })
        val always = typed.forGood(0, true)
        assertEquals(DayOfWeek.THURSDAY to ten, always.always().let { it.weekday to it.start })
        assertEquals(typed.rows, always.forGood(0, false).rows)
    }

    @Test
    fun `after Simpan juga it stays an entry of its own, whatever is typed`() {
        val news = change("pbo", SaidDate(day = 11, month = 1), place = "Lab 2", weekly = true)
        val after = checkNotNull(sheet("mulai 11 Januari PBO di Lab 2", news).changes().timetable).after
        val again = sheet("Info: mulai 11 Januari PBO di Lab 2", news, table = after)
        assertTrue(again.rows.single() is Row.Known)

        val own = again.include(0, true).edited { copy(place = "Aula", start = nine) }.changes()
        assertEquals(listOf("Aula" to nine), own.added.map { it.place to it.start })
        assertNull(own.timetable)
        val weekly = again.include(0, true).edited { everyWeek().copy(place = "Aula", start = nine) }
        assertEquals(DayOfWeek.MONDAY to "Aula", weekly.newClass().let { it.weekday to it.place })
    }

    @Test
    fun `a class that is not in the timetable is one entry on the day that was typed`() {
        val news = change("Kalkulus", SaidDate(day = 11, month = 1), place = "Lab 2", weekly = true)
        val typed = sheet("mulai 11 Januari kalkulus di Lab 2", news).edited { copy(date = jan(12), start = nine) }
        assertEquals(jan(12) to nine, (typed.rows.single() as Row.New).event.let { it.date to it.start })
    }

    @Test
    fun `another weekday in the form moves the class that was found`() {
        val room = line("Basis Data", SaidWeekday.TUESDAY, "08:00", "09:40", "Lab 2")
        val moved = sheet("Selasa 08.00 Basis Data Lab 2", room).edited { copy(weekdays = setOf(DayOfWeek.THURSDAY)) }
        val after = moved.always()
        assertEquals(basdat.id to DayOfWeek.THURSDAY, after.id to after.weekday)
        assertEquals("Lab 2", after.place)
    }

    @Test
    fun `what was typed for something new holds when it turns out to be in the agenda`() {
        val quiz = Event(id = 5, title = "Kuis Basis Data", kind = Kind.EXAM, date = jan(7), start = nine)
        val item = FoundItem(
            kind = Kind.EXAM, title = "Kuis Basis Data", date = on(SaidWeekday.FRIDAY), startTime = "09:00",
        )
        val opened = sheet("Kuis Basis Data Jumat jam 09.00", item, saved = listOf(quiz))
        assertTrue(opened.rows.single() is Row.New)

        val found = opened.edited { copy(date = jan(7), place = "Lab 5") }.rows.single() as Row.Completed
        assertEquals(quiz to "Lab 5", found.before to found.after.place)
        // At another hour it is another one.
        assertTrue(opened.edited { copy(date = jan(7), start = ten) }.rows.single() is Row.New)
    }

    @Test
    fun `whatever is chosen, the row shows what was typed last`() {
        val random = Random(7)
        var seen = 0
        repeat(1000) {
            var sheet = sheet("pesan $it", randomNews(random), now = jan(6).atTime(10, 0))
                .pickEntries(0, setOf(listOf(basdat.sessionOn(jan(12)), pbo.sessionOn(jan(8))).random(random).id))
            var typed: Map<String, Any?> = emptyMap()
            repeat(random.nextInt(2, 8)) { step ->
                val form = sheet.rows.single().toForm() ?: return@repeat
                val (isForGood, name) = form.comesBack to listOf("place", "start", "note", "weekday").random(random)
                when (random.nextInt(4)) {
                    0 -> sheet = sheet.countFrom(jan(random.nextInt(4, 7)))
                    1 -> {
                        assertEquals(sheet.rows, sheet.forGood(0, !isForGood).forGood(0, isForGood).rows)
                        sheet = sheet.forGood(0, !isForGood)
                    }
                    else -> {
                        val changed = form.changed(name, step, random)
                        if (changed.shown().getValue(name) != form.shown().getValue(name)) {
                            typed = typed + (name to changed.shown().getValue(name))
                        }
                        sheet = sheet.edit(0, changed)
                    }
                }
                val shown = sheet.rows.single().toForm()?.shown() ?: return@repeat
                assertEquals(typed, shown.filterKeys { it in typed })
                seen += typed.size
            }
        }
        assertTrue("Only $seen", seen > 2000)
    }

    private fun randomNews(random: Random): FoundItem {
        val date = listOf(SaidDate(), tomorrow, on(SaidWeekday.entries.drop(1).random(random), Relative.NEXT_WEEK))
        val start = listOf("", "10:00").random(random)
        val place = listOf("", "Lab 2").random(random)
        return change("basdat", date.random(random), start = start, place = place, weekly = random.nextBoolean())
    }

    private fun EventForm.changed(name: String, step: Int, random: Random): EventForm = when (name) {
        "place" -> copy(place = "Ruang $step")
        "start" -> copy(start = LocalTime.of(10 + step, 30), end = null)
        "note" -> copy(note = "Catatan $step")
        else -> if (comesBack) copy(weekdays = setOf(DayOfWeek.entries.random(random)))
        else copy(date = jan(random.nextInt(7, 21)))
    }

    /** What can be typed, by its name. "Kali ini saja" and "Seterusnya" have the day of the week in common. */
    private fun EventForm.shown(): Map<String, Any?> {
        val weekday = if (comesBack) weekdays.single() else date?.dayOfWeek
        return mapOf("place" to place, "start" to start, "note" to note, "weekday" to weekday)
    }
}
