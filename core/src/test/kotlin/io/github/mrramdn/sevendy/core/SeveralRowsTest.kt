package io.github.mrramdn.sevendy.core

import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * More than one row of a message about the same class. What a row shows is what is saved, and a week has the class
 * once. The 4th of January 2027 is a Monday.
 */
class SeveralRowsTest {

    private val now = jan(4).atTime(10, 0)
    private val basdat = weekly(1, "Basis Data", DayOfWeek.TUESDAY, "08:00", "09:40", "Ruang 401").copy(color = 0)
    private val jarkom = weekly(2, "Jaringan Komputer", DayOfWeek.THURSDAY, "13:00", "14:40", "Ruang 305")
        .copy(color = 1)
    private val table = Timetable(listOf(basdat, jarkom))
    private val nextWeek = SaidDate(relative = Relative.NEXT_WEEK)
    private val thisWednesday = on(SaidWeekday.WEDNESDAY, Relative.THIS_WEEK)
    private val atTen = change("basdat", start = "10:00", weekly = true)
    private val onWednesday = change("basdat", on(SaidWeekday.WEDNESDAY), weekly = true)

    private inline fun <reified T : Row> MessageSheet.row(item: Int = 0): T = rows[item] as T
    private fun titleAndButton(sheet: MessageSheet) = SheetWording.title(sheet) to SheetWording.saveButton(sheet)
    private fun MessageSheet.once(item: Int = 0): Event = row<Row.Moved>(item).after
    private fun MessageSheet.always(item: Int = 0): WeeklyClass = row<Row.ClassChanged>(item).after

    /** The sessions of Basis Data until the 20th as they are saved: "5 08:00 Ruang 401". */
    private fun MessageSheet.saves(saved: List<Event> = emptyList()): List<String> =
        World(table, saved).also { it.save(this) }.of(basdat.id).filter { it.date <= jan(20) }.map {
            val state = if (it.state == State.CANCELLED) " batal" else ""
            "${it.date.dayOfMonth} ${it.start} ${it.place}$state"
        }

    /** The two items in both orders. [good] is about the class, and [once] about one session. */
    private fun inBothOrders(
        message: String, good: FoundItem, once: FoundItem, now: LocalDateTime = this.now,
        check: (sheet: MessageSheet, good: Int, once: Int) -> Unit,
    ) {
        check(World(table).sheet(message, good, once, now = now), 0, 1)
        check(World(table).sheet(message, once, good, now = now), 1, 0)
    }

    // An hour that shifts

    private val laterTomorrow = change("basdat", old = tomorrow, minutes = 30)
    private val laterNextWeek = change("basdat", old = nextWeek, minutes = 30)
    private val alwaysLater = change("basdat", minutes = 30, weekly = true)

    @Test
    fun `half an hour later tomorrow and from then on is half an hour in all`() {
        inBothOrders("besok basdat mundur 30 menit, seterusnya juga", alwaysLater, laterTomorrow) { sheet, good, once ->
            assertEquals(LocalTime.of(8, 30), sheet.always(good).start)
            assertEquals(LocalTime.of(8, 0), sheet.row<Row.Moved>(once).before.start)
            assertEquals(listOf("5 08:30 Ruang 401", "12 08:30 Ruang 401", "19 08:30 Ruang 401"), sheet.saves())
        }
        inBothOrders("basdat mundur 30 menit", alwaysLater, laterNextWeek) { sheet, _, _ ->
            assertEquals(listOf("5 08:30 Ruang 401", "12 08:30 Ruang 401", "19 08:30 Ruang 401"), sheet.saves())
        }
    }

    @Test
    fun `half an hour later is counted once, also when only the user says that it is for good`() {
        val opened = World(table).sheet("basdat besok dan minggu depan mundur 30 menit", laterTomorrow, laterNextWeek)
        assertEquals(listOf("5 08:30 Ruang 401", "12 08:30 Ruang 401", "19 08:00 Ruang 401"), opened.saves())
        val always = listOf("5 08:30 Ruang 401", "12 08:30 Ruang 401", "19 08:30 Ruang 401")
        assertEquals(always, opened.forGood(0, true).saves())
        assertEquals(always, opened.forGood(0, true).forGood(1, true).saves())
        assertTrue(opened.forGood(0, true).forGood(1, true).rows[1] is Row.Known)
    }

    @Test
    fun `half an hour later counts from an hour that the message gives`() {
        inBothOrders("mulai sekarang basdat jam 10, besok mundur 30 menit", atTen, laterTomorrow) { sheet, _, _ ->
            assertEquals(listOf("5 10:30 Ruang 401", "12 10:00 Ruang 401", "19 10:00 Ruang 401"), sheet.saves())
        }
    }

    @Test
    fun `a day later counts from the day that the message gives, unless it names the one from before`() {
        val dayLater = change("basdat", days = 1, weekly = true)
        val besok = change("basdat", old = tomorrow, days = 1)
        inBothOrders("basdat besok diundur sehari, seterusnya juga", dayLater, besok) { sheet, _, _ ->
            assertEquals(listOf("6 08:00 Ruang 401", "13 08:00 Ruang 401", "20 08:00 Ruang 401"), sheet.saves())
        }
        val nextWeekLater = change("basdat", old = nextWeek, days = 1)
        inBothOrders("mulai sekarang Rabu, minggu depan sehari lagi", onWednesday, nextWeekLater) { sheet, _, _ ->
            assertEquals(listOf("6 08:00 Ruang 401", "14 08:00 Ruang 401", "20 08:00 Ruang 401"), sheet.saves())
        }
    }

    // One session next to its class

    @Test
    fun `the hour from before in the message leads to the session`() {
        val from8 = atTen.copy(oldStartTime = "08:00")
        val friday = weekly(3, "Basis Data", DayOfWeek.FRIDAY, "10:00", "11:40", "Ruang 7").copy(color = 0)
        for (classes in listOf(table, Timetable(table.classes + friday))) {
            fun sheet(news: FoundItem) = World(classes)
                .sheet("basdat yang jam 8 jadi jam 10, minggu depan lain", from8, news.copy(oldStartTime = "08:00"))
            val room = sheet(change("basdat", old = nextWeek, place = "Lab 2"))
            assertEquals(jan(12) to "Lab 2", room.once(1).let { it.date to it.place })
            assertEquals(LocalTime.of(10, 0), room.once(1).start)
            val still = sheet(change("basdat", old = nextWeek, start = "08:00"))
            assertEquals(LocalTime.of(8, 0), still.once(1).start)
            assertEquals(jan(12), sheet(cancel("basdat", nextWeek)).row<Row.Cancelled>(1).changed.single().after.date)
        }
        val again = FoundItem(
            kind = Kind.CLASS, title = "Basis Data", course = "Basis Data", startTime = "08:00", place = "Lab 7",
            date = on(SaidWeekday.TUESDAY, Relative.NEXT_WEEK),
        )
        val saved = World(table).sheet("jam 10 seterusnya. Selasa depan jam 8 di Lab 7", from8, again).saves()
        assertEquals(listOf("5 10:00 Ruang 401", "12 08:00 Lab 7", "19 10:00 Ruang 401"), saved)
    }

    @Test
    fun `a list with the hour from before is no second class`() {
        val lines = arrayOf(
            line("Basis Data", SaidWeekday.TUESDAY, "08:00", "09:40", "Ruang 401"),
            line("Jaringan Komputer", SaidWeekday.THURSDAY, "13:00", "14:40", "Ruang 305"), atTen,
        )
        val opened = World(table).sheet("Jadwal kuliah. Basis Data mulai sekarang jam 10", *lines)
        assertTrue(opened.rows[0] is Row.Known && opened.rows[1] is Row.Known)
        assertEquals(listOf("5 10:00 Ruang 401", "12 10:00 Ruang 401", "19 10:00 Ruang 401"), opened.saves())
    }

    // The class goes to another day of the week

    @Test
    fun `a week has the class once when it goes to another day`() {
        val usual = listOf("6 08:00 Ruang 401", "13 08:00 Ruang 401", "20 08:00 Ruang 401")
        val besok = change("basdat", on(SaidWeekday.WEDNESDAY), old = tomorrow)
        inBothOrders("besok basdat pindah ke Rabu, seterusnya juga Rabu", onWednesday, besok) { sheet, _, once ->
            assertEquals(jan(5) to jan(6), sheet.row<Row.Moved>(once).let { it.before.date to it.after.date })
            assertEquals(usual, sheet.saves())
        }
        val ten = change("basdat", old = nextWeek, start = "10:00")
        inBothOrders("mulai sekarang Rabu, khusus minggu depan jam 10", onWednesday, ten) { sheet, _, _ ->
            assertEquals(listOf(usual[0], "13 10:00 Ruang 401", usual[2]), sheet.saves())
        }
        val room = change("basdat", old = tomorrow, place = "Lab 2")
        inBothOrders("mulai sekarang Rabu, besok di Lab 2", onWednesday, room) { sheet, _, _ ->
            assertEquals(listOf("5 08:00 Lab 2", usual[1], usual[2]), sheet.saves())
        }
    }

    @Test
    fun `one session that stays on its day is kept`() {
        val still = change("basdat", on(SaidWeekday.TUESDAY, Relative.NEXT_WEEK), old = nextWeek)
        inBothOrders("mulai sekarang Rabu, tapi minggu depan tetap Selasa", onWednesday, still) { sheet, good, once ->
            assertEquals(DayOfWeek.WEDNESDAY, sheet.always(good).weekday)
            assertEquals(jan(12) to LocalTime.of(8, 0), sheet.once(once).let { it.date to it.start })
            assertEquals(listOf("6 08:00 Ruang 401", "12 08:00 Ruang 401", "20 08:00 Ruang 401"), sheet.saves())
            // It says where the class of that week went.
            val session = sheet.changes().changed.single().after
            assertEquals(jan(13), session.movedFrom)
            val without = sheet.include(once, false)
            assertFalse(without.row<Row.Moved>(once).isIncluded)
            assertEquals("13 08:00 Ruang 401", without.saves()[1])
            assertTrue(sheet.include(good, false).rows[once] is Row.Known)
        }
    }

    @Test
    fun `the new day in the message leads to the session as it will be`() {
        val room = change("basdat", old = thisWednesday, place = "Lab 2")
        inBothOrders("mulai sekarang Rabu. Rabu ini di Lab 2", onWednesday, room) { sheet, _, once ->
            assertEquals(jan(6) to jan(6), sheet.row<Row.Moved>(once).let { it.before.date to it.after.date })
            assertEquals(listOf("6 08:00 Lab 2", "13 08:00 Ruang 401", "20 08:00 Ruang 401"), sheet.saves())
        }
        val off = cancel("basdat", thisWednesday)
        inBothOrders("mulai sekarang Rabu. Rabu ini kosong", onWednesday, off) { sheet, _, _ ->
            assertEquals("6 08:00 Ruang 401 batal", sheet.saves().first())
        }
        val list = FoundItem(
            kind = Kind.CLASS, title = "Basis Data", course = "Basis Data", date = thisWednesday, place = "Lab 2",
        )
        inBothOrders("mulai sekarang Rabu. Rabu ini: Basis Data, Lab 2", onWednesday, list) { sheet, _, _ ->
            assertEquals(listOf("6 08:00 Lab 2", "13 08:00 Ruang 401", "20 08:00 Ruang 401"), sheet.saves())
        }
        // Another change for good can name the new day as well.
        val hour = change("basdat", old = on(SaidWeekday.WEDNESDAY), start = "10:00", weekly = true)
        val both = World(table).sheet("mulai sekarang Rabu. Kelas Rabu jam 10", onWednesday, hour)
        assertEquals(listOf("6 10:00 Ruang 401", "13 10:00 Ruang 401", "20 10:00 Ruang 401"), both.saves())
    }

    @Test
    fun `a class that is off on its old day is still held on the new one`() {
        inBothOrders("besok basdat kosong, seterusnya Rabu", onWednesday, cancel("basdat", tomorrow)) { sheet, _, _ ->
            val saved = listOf("5 08:00 Ruang 401 batal", "6 08:00 Ruang 401", "13 08:00 Ruang 401")
            assertEquals(saved, sheet.saves().take(3))
        }
    }

    @Test
    fun `a week that is off is off on the new day as well`() {
        val from = change("basdat", on(SaidWeekday.WEDNESDAY, Relative.NEXT_WEEK), weekly = true)
        val off = cancel("basdat", nextWeek)
        inBothOrders("mulai minggu depan Rabu, tapi minggu depan libur", from, off) { sheet, _, once ->
            assertEquals(jan(13), sheet.row<Row.Cancelled>(once).changed.single().after.date)
            val saved = listOf("5 08:00 Ruang 401", "13 08:00 Ruang 401 batal", "20 08:00 Ruang 401")
            assertEquals(saved, sheet.saves())
        }
    }

    @Test
    fun `the first session on the new day can come after the old one of that week`() {
        val onFriday = change("basdat", on(SaidWeekday.FRIDAY), old = on(SaidWeekday.TUESDAY))
        val room = change("basdat", old = on(SaidWeekday.FRIDAY, Relative.THIS_WEEK), place = "Lab 2")
        val message = "kelas basdat Selasa diganti Jumat. Jumat ini di Lab 2"
        // Sent on Wednesday, about the class that did not take place the day before.
        inBothOrders(message, onFriday, room, now = jan(6).atTime(10, 0)) { opened, good, once ->
            val sheet = opened.pickEntries(good, setOf(sessionId(basdat.id, jan(5)))).forGood(good, true)
            assertEquals(jan(8) to "Lab 2", sheet.once(once).let { it.date to it.place })
            assertEquals(listOf("5 08:00 Ruang 401", "8 08:00 Lab 2", "15 08:00 Ruang 401"), sheet.saves())
        }
    }

    @Test
    fun `a session that was changed before goes along`() {
        val lab = basdat.sessionOn(jan(12)).copy(place = "Lab 5", message = "Pesan lain")
        val still = change("basdat", on(SaidWeekday.TUESDAY, Relative.NEXT_WEEK), old = nextWeek)
        val sheet = World(table, listOf(lab)).sheet("mulai sekarang Rabu, besoknya tetap Selasa", onWednesday, still)
        assertEquals(listOf("6 08:00 Ruang 401", "12 08:00 Lab 5", "20 08:00 Ruang 401"), sheet.saves(listOf(lab)))
        assertEquals(listOf(lab), sheet.changes().removed)
    }

    // Several rows of the same kind

    @Test
    fun `two changes for good are saved as the rows show them, whatever the order of the message`() {
        val room = line("Basis Data", SaidWeekday.TUESDAY, "", "", "Lab 2")
        val opened = World(table).sheet("Basis Data Selasa di Lab 2. Mulai sekarang jam 10", room, atTen)
        assertEquals(LocalTime.of(10, 0) to "Lab 2", opened.always(0).let { it.start to it.place })
        assertEquals("12 10:00 Lab 2", opened.saves()[1])
    }

    @Test
    fun `the change that begins later holds from then on, whatever the order of the message`() {
        val later = change("basdat", SaidDate(day = 11, month = 1), start = "11:00", weekly = true)
        val opened = World(table).sheet("mulai 11 Januari basdat jam 11, mulai sekarang jam 10", later, atTen)
        assertEquals(listOf("5 10:00 Ruang 401", "12 11:00 Ruang 401", "19 11:00 Ruang 401"), opened.saves())
        assertEquals(LocalTime.of(11, 0) to LocalTime.of(10, 0), opened.always(0).start to opened.always(1).start)

        // What is said about one session does not change that order.
        val moved = change("basdat", on(SaidWeekday.FRIDAY, Relative.NEXT_WEEK), old = nextWeek, start = "08:00")
        val bring = change("basdat", nextWeek, weekly = true).copy(bring = listOf("laptop"))
        val room = change("basdat", place = "Lab 2", minutes = 30, weekly = true)
        val three = World(table).sheet("basdat", moved, bring, room)
        assertEquals("08:30 Lab 2 [laptop]", three.always(1).let { "${it.start} ${it.place} ${it.bring}" })
        assertEquals(listOf("5 08:30 Lab 2", "15 08:00 Lab 2", "19 08:30 Lab 2"), three.saves())
    }

    @Test
    fun `two rows about one session are both saved`() {
        val hour = change("basdat", old = tomorrow, start = "10:00")
        val room = change("basdat", old = tomorrow, place = "Lab 2")
        for (items in listOf(listOf(hour, room), listOf(room, hour))) {
            val opened = World(table).sheet("besok basdat jam 10. Besok basdat di Lab 2", *items.toTypedArray())
            assertEquals("5 10:00 Lab 2", opened.saves().first())
            assertEquals(1, opened.changes().changed.size)
            assertEquals("Satu jadwal pindah" to "Pindahkan jadwal", titleAndButton(opened))
        }
        // The hour of the first row is not the one that is saved.
        val quiz = Event(9, "Kuis PBO", Kind.EXAM, "PBO", jan(5), LocalTime.of(10, 0))
        val last = World(table, listOf(quiz))
            .sheet("besok jam 10. Eh, besok jam 1", hour, hour.copy(startTime = "13:00"))
        assertEquals(listOf(null, null), last.rows.map { (it as Row.Moved).clash })
        val list = FoundItem(
            kind = Kind.CLASS, title = "Basis Data", course = "Basis Data", date = tomorrow, startTime = "10:00",
            place = "Lab 2",
        )
        val again = World(table).sheet("besok basdat jam 10. Jadwal besok: Basis Data 10.00 Lab 2", hour, list)
        assertTrue(again.rows[1] is Row.Completed)
        assertEquals("5 10:00 Lab 2", again.saves().first())

        // The same news once more is no news.
        for (news in listOf(hour, laterTomorrow, change("basdat", old = tomorrow, days = 7))) {
            val twice = World(table).sheet("basdat besok berubah, basdat besok berubah", news, news)
            assertTrue(twice.rows[0] is Row.Moved)
            assertTrue("$news", twice.rows[1] is Row.Known)
        }
    }

    @Test
    fun `a cancellation and what takes its place, as two rows`() {
        val off = cancel("basdat", tomorrow)
        val onThursday = change("basdat", on(SaidWeekday.THURSDAY), old = tomorrow, start = "10:00")
        for (items in listOf(listOf(off, onThursday), listOf(onThursday, off))) {
            val sheet = World(table).sheet("besok basdat batal, diganti Kamis jam 10", *items.toTypedArray())
            assertEquals("7 10:00 Ruang 401", sheet.saves().first())
            assertEquals("Satu jadwal pindah", SheetWording.title(sheet))
        }
        val list = FoundItem(kind = Kind.CLASS, title = "Basis Data", course = "Basis Data", date = tomorrow)
        for (items in listOf(listOf(off, list), listOf(list, off))) {
            val sheet = World(table).sheet("Besok: 1. Basis Data (batal)", *items.toTypedArray())
            assertEquals("5 08:00 Ruang 401 batal", sheet.saves().first())
        }
        // What the user picks is cancelled all the same.
        val moved = World(table).sheet("besok basdat batal, diganti Kamis jam 10", onThursday, off)
        assertTrue(moved.rows[1] is Row.Known)
        val picked = moved.pickEntries(1, setOf(sessionId(basdat.id, jan(5))))
        assertEquals("7 10:00 Ruang 401 batal", picked.saves().first())
        // The last word counts when both are about the day that it has now.
        val later = change("basdat", old = tomorrow, start = "10:00")
        val last = World(table).sheet("besok basdat jam 10. Eh, besok basdat batal", later, off)
        assertEquals("5 10:00 Ruang 401 batal", last.saves().first())
        assertEquals("Satu jadwal batal" to "Tandai batal", titleAndButton(last))
    }

    @Test
    fun `two new days in one message are for two sessions`() {
        val thisWeek = change("basdat", on(SaidWeekday.THURSDAY, Relative.THIS_WEEK), start = "10:00")
        val friday = change("basdat", on(SaidWeekday.FRIDAY, Relative.NEXT_WEEK), start = "13:00")
        val sheet = World(table).sheet("basdat minggu ini Kamis jam 10, minggu depan Jumat jam 1", thisWeek, friday)
        assertEquals(listOf("7 10:00 Ruang 401", "15 13:00 Ruang 401", "19 08:00 Ruang 401"), sheet.saves())

        // The same day twice is one of them.
        val room = thisWeek.copy(startTime = "", place = "Lab 2")
        val twice = World(table).sheet("basdat Kamis ini jam 10. Kamis ini di Lab 2", thisWeek, thisWeek, room)
        assertTrue(twice.rows[1] is Row.Known)
        assertEquals(listOf("7 10:00 Lab 2", "12 08:00 Ruang 401", "19 08:00 Ruang 401"), twice.saves())
    }

    @Test
    fun `a message that is read once more changes nothing`() {
        val world = World(table)
        // The session of tomorrow goes behind the one of next week.
        val news = change("basdat", on(SaidWeekday.WEDNESDAY, Relative.NEXT_WEEK))
        val message = "kelas basdat pindah ke Rabu depan"
        world.save(world.sheet(message, news).pickEntries(0, setOf(sessionId(basdat.id, jan(5)))))
        assertEquals(listOf(jan(12), jan(13)), world.of(basdat.id).take(2).map { it.date })
        assertTrue(world.sheet(message, news).rows.single() is Row.Known)
        // A week later the same words are about the next one.
        val later = world.sheet(message, news, now = jan(14).atTime(10, 0)).once()
        assertEquals(jan(20), later.date)
    }

    @Test
    fun `one session keeps the hour of the message when its class goes to another hour`() {
        val still = change("basdat", old = nextWeek, start = "08:00")
        inBothOrders("mulai sekarang basdat jam 10, minggu depan tetap jam 8", atTen, still) { sheet, _, once ->
            assertEquals(jan(12) to LocalTime.of(8, 0), sheet.once(once).let { it.date to it.start })
            assertEquals(listOf("5 10:00 Ruang 401", "12 08:00 Ruang 401", "19 10:00 Ruang 401"), sheet.saves())
        }
    }

    @Test
    fun `one session begins with what its class will be, and an hour typed for it stays`() {
        val room = change("basdat", old = nextWeek, place = "Lab 2")
        val opened = World(table).sheet("mulai sekarang basdat jam 10, minggu depan di Lab 2", atTen, room)
        assertEquals(LocalTime.of(10, 0) to "Lab 2", opened.once(1).let { it.start to it.place })
        val typed = opened.edited(1) { copy(start = LocalTime.of(9, 0), end = LocalTime.of(10, 40)) }
            .edited(1) { copy(start = LocalTime.of(8, 0), end = LocalTime.of(9, 40)) }
        assertEquals("12 08:00 Lab 2", typed.saves()[1])
        // Without the first row there is only the room, and what was typed.
        assertEquals(LocalTime.of(8, 0), typed.include(0, false).once(1).start)

        // The same when only the user says that the first one is for good.
        val hour = change("basdat", old = nextWeek, start = "10:00")
        val both = World(table).sheet("minggu depan basdat jam 10, di Lab 2", hour, room).forGood(0, true)
        assertEquals("12 10:00 Lab 2", both.saves()[1])
    }

    @Test
    fun `a change from the start of a week goes on with the class as it is in that week`() {
        val later = basdat.copy(start = LocalTime.of(10, 0), end = LocalTime.of(11, 40), firstDay = jan(12))
        val world = World(Timetable(listOf(basdat.copy(lastDay = jan(11)), later, jarkom)))
        val opened = world.sheet(
            "mulai minggu depan basdat di Lab 2", change("basdat", nextWeek, place = "Lab 2", weekly = true),
        )
        assertEquals(LocalTime.of(10, 0) to "Lab 2", opened.always().let { it.start to it.place })
        world.save(opened)
        val session = world.of(basdat.id).first { it.date == jan(12) }
        assertEquals(LocalTime.of(10, 0) to "Lab 2", session.start to session.place)
    }
}
