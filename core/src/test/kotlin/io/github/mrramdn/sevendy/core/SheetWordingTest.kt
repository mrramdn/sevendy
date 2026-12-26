package io.github.mrramdn.sevendy.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Test

/** The words for sheets of every kind. MessageSheetTest has them next to whole messages. */
class SheetWordingTest {
    private val monday = LocalDate.of(2027, 1, 4)
    private val wednesday = LocalDate.of(2027, 1, 6)

    private fun january(day: Int): LocalDate = LocalDate.of(2027, 1, day)

    private fun entry(id: Long, course: String) = Event(
        id = id, title = "Kelas $course", kind = Kind.CLASS, course = course, date = wednesday,
        start = LocalTime.of(8 + 2 * id.toInt(), 0),
    )
    private val agenda = listOf(entry(1, "Jarkom"), entry(2, "Basdat"), entry(3, "PBO"))

    private fun new(title: String, date: SaidDate = SaidDate(weekday = SaidWeekday.THURSDAY)) =
        FoundItem(title = title, date = date)

    private fun about(course: String, action: Action = Action.CHANGE) =
        FoundItem(action = action, kind = Kind.CLASS, title = "Kelas $course", course = course)

    private fun toFriday(course: String) = about(course).copy(date = SaidDate(day = 8, month = 1))
    private fun toLab(course: String) = about(course).copy(place = "Lab 3B")
    private fun off(course: String) = about(course, Action.CANCEL)
    private fun again(course: String, place: String = "") = FoundItem(
        kind = Kind.CLASS, title = "Kelas $course", course = course, date = SaidDate(day = 6, month = 1), place = place,
    )

    private fun sheet(vararg items: FoundItem, now: LocalDateTime = monday.atTime(10, 0)) =
        MessageSheet(ChatText.clean("Pesan", monday), items.toList(), agenda, now)

    private fun check(title: String, button: String, vararg items: FoundItem) {
        val sheet = sheet(*items)
        assertEquals(title to button, SheetWording.title(sheet) to SheetWording.saveButton(sheet))
    }

    @Test
    fun `new entries`() {
        check("Ada satu jadwal", "Simpan jadwal", new("Futsal"))
        check("Ada 2 jadwal", "Simpan 2 jadwal", new("Futsal"), new("Makrab"))
    }

    @Test
    fun `entries that move or change`() {
        check("Satu jadwal pindah", "Pindahkan jadwal", toFriday("Jarkom"))
        check("2 jadwal pindah", "Pindahkan 2 jadwal", toFriday("Jarkom"), toFriday("PBO"))
        check("Satu jadwal pindah", "Pindahkan jadwal", about("Jarkom").copy(startTime = "15:00"))
        check("Satu jadwal pindah", "Pindahkan jadwal", about("Jarkom").copy(timeWords = "ba'da Isya"))
        check("Satu jadwal berubah", "Simpan perubahan", toLab("Jarkom"))
        check("2 jadwal berubah", "Simpan 2 perubahan", toLab("Jarkom"), toLab("PBO"))
    }

    @Test
    fun `entries that are cancelled or completed`() {
        check("Satu jadwal batal", "Tandai batal", off("Jarkom"))
        check("2 jadwal batal", "Tandai batal", off("Jarkom"), off("PBO"))
        check("Satu jadwal dilengkapi", "Lengkapi jadwal", again("Jarkom", "Lab 3B"))
        check("2 jadwal dilengkapi", "Lengkapi 2 jadwal", again("Jarkom", "Lab 3B"), again("PBO", "Lab 5"))
    }

    @Test
    fun `several kinds in one message`() {
        check("Ada 3 perubahan", "Simpan 3 perubahan", new("Futsal"), toFriday("Jarkom"), off("PBO"))
        check("Ada 2 perubahan", "Simpan 2 perubahan", toFriday("Jarkom"), toLab("PBO"))
        // What is known already does not count.
        check("Ada satu jadwal", "Simpan jadwal", new("Futsal"), again("PBO"))
    }

    @Test
    fun `one class that stays as it is next to a change for good`() {
        val basdat = weekly(1, "Basis Data", DayOfWeek.TUESDAY, "08:00", "09:40", "Ruang 401")
        val atTen = change("basdat", start = "10:00", weekly = true)
        val stays = change("basdat", old = SaidDate(relative = Relative.NEXT_WEEK), start = "08:00")
        val sheet = World(Timetable(listOf(basdat)))
            .sheet("basdat mulai sekarang jam 10, minggu depan masih jam 8", atTen, stays)
        assertEquals(listOf(false, true), sheet.rows.map { it is Row.Moved && it.stays })
        assertEquals("Satu kelas mingguan berubah", SheetWording.title(sheet))
        assertEquals("Ubah kelas", SheetWording.saveButton(sheet))
        assertEquals(LocalTime.of(10, 0), sheet.timetableAfter.classes.last().start)
    }

    @Test
    fun `one weekly class`() {
        val futsal = new("Futsal").copy(weekly = true)
        check("Ada satu jadwal mingguan", "Simpan jadwal", futsal)
        check("Ada satu kelas mingguan", "Simpan kelas", futsal.copy(kind = Kind.CLASS))
    }

    @Test
    fun `nothing to save`() {
        check("Sudah ada di jadwalmu", "Tutup", again("Jarkom"), again("PBO"))
        check("Tidak ada yang disimpan", "Tutup", again("Jarkom"), off("Statistika"))
        val sheet = sheet(new("Futsal"), again("PBO")).include(0, false)
        assertEquals("Tidak ada yang disimpan", SheetWording.title(sheet))
    }

    private val anyClass = FoundItem(action = Action.CHANGE, kind = Kind.CLASS, title = "Kelas", shiftDays = 7)

    @Test
    fun `which entry`() {
        check("Yang mana yang pindah?", "Pilih jadwalnya dulu", anyClass)
        check("Yang mana yang pindah?", "Pilih jadwalnya dulu", anyClass, anyClass)
        check(
            "Yang mana yang batal?", "Pilih jadwalnya dulu",
            anyClass.copy(action = Action.CANCEL, shiftDays = 0, oldDate = SaidDate(weekday = SaidWeekday.WEDNESDAY)),
        )
        check("Ada 2 perubahan", "Pilih jadwalnya dulu", anyClass, new("Futsal"))
        check("2 jadwal pindah", "Pilih jadwalnya dulu", anyClass, toFriday("Jarkom"))
    }

    @Test
    fun `the button names the first thing that is open`() {
        val open = new("Futsal", SaidDate(weekday = SaidWeekday.MONDAY))
        check("Ada 2 perubahan", "Pilih harinya dulu", open, anyClass)
        check("Ada 2 perubahan", "Pilih jadwalnya dulu", anyClass, open)
        check("Satu jadwal dilengkapi", "Lengkapi jadwal", again("PBO", "Lab 5"))
        val afterMidnight = sheet(anyClass, open, now = monday.atTime(1, 0))
        assertEquals("Pilih hari kirimnya dulu", SheetWording.saveButton(afterMidnight))
        assertEquals("Pilih jadwalnya dulu", SheetWording.saveButton(afterMidnight.countFrom(monday)))
    }

    /** The question and the reason for one new item. */
    private fun ask(title: String, said: SaidDate, quote: String = "", shiftDays: Int = 0): Pair<String, String> {
        val item = FoundItem(title = title, date = said, shiftDays = shiftDays, quotes = Quotes(date = quote))
        val row = sheet(item).rows.single() as Row.WhichDay
        return SheetWording.question(row) to SheetWording.reason(row, said)
    }

    @Test
    fun `a weekday that does not fit`() {
        val friday = SaidDate(weekday = SaidWeekday.FRIDAY, day = 9, month = 1)
        assertEquals(
            "Ujiannya Jumat atau Sabtu?" to "Tanggal 9 Januari itu Sabtu, bukan Jumat.",
            ask("Ujian praktikum Jarkom", friday),
        )
        assertEquals(
            "Harinya Selasa atau Jumat?" to "Hari itu Selasa, bukan Jumat.",
            ask("Futsal", SaidDate(weekday = SaidWeekday.FRIDAY, relative = Relative.TOMORROW)),
        )
        // "H-1" asks about the day before, but the message is about the 9th.
        assertEquals(
            "Harinya Kamis atau Jumat?" to "Tanggal 9 Januari itu Sabtu, bukan Jumat.",
            ask("Ambil kartu ujian", friday, shiftDays = -1),
        )
    }

    @Test
    fun `words that fit two days`() {
        assertEquals(
            "UTS-nya Jumat 8 Januari atau Jumat 15 Januari?" to "Di pesan hanya tertulis \"Jumat depan\".",
            ask("UTS Jarkom", SaidDate(weekday = SaidWeekday.FRIDAY, relative = Relative.NEXT), "Jumat depan"),
        )
        assertEquals(
            "Kuisnya 2 Januari atau 2 Februari?" to "Di pesan hanya tertulis \"tgl 2\".",
            ask("Kuis Jarkom", SaidDate(day = 2), "tgl 2"),
        )
        assertEquals(
            "Harinya 9 Januari 2026 atau 9 Januari 2027?" to "Harinya kurang jelas di pesan.",
            ask("Makrab TI", SaidDate(day = 9, month = 1, year = 2026)),
        )
    }

    @Test
    fun `no day at all`() {
        assertEquals(
            "Kuisnya hari apa?" to "Harinya tidak disebut di pesan.",
            ask("Kuis Jarkom", SaidDate(relative = Relative.NEXT_WEEK)),
        )
        assertEquals(
            "Hari apa?" to "Tanggal 31 Februari tidak ada.", ask("Makrab", SaidDate(day = 31, month = 2)),
        )
        assertEquals(
            "Hari apa?" to "Tanggal 31 tidak ada di bulan itu.",
            ask("Makrab", SaidDate(day = 31, relative = Relative.NEXT_MONTH)),
        )
        assertEquals("Hari apa?" to "Bulan 13 tidak ada.", ask("Makrab", SaidDate(day = 5, month = 13)))
    }

    @Test
    fun `a line of a timetable without a day counts as a class`() {
        val lines = listOf(SaidDate(weekday = SaidWeekday.MONDAY), SaidDate()).map {
            FoundItem(kind = Kind.CLASS, title = "Kalkulus $it", weekly = true, date = it, startTime = "09:20")
        }
        val sheet = MessageSheet(ChatText.clean("Jadwal", monday), lines, emptyList(), monday.atTime(10, 0))
        assertEquals("Ada 2 kelas mingguan", SheetWording.title(sheet))
        assertEquals("Pilih harinya dulu", SheetWording.saveButton(sheet))
    }

    @Test
    fun `an entry that moves is called by its own name`() {
        val midnight = LocalTime.of(23, 59)
        val deadline = Event(id = 9, title = "Tugas 3 Sisop", kind = Kind.DEADLINE, date = wednesday, start = midnight)
        val item = FoundItem(action = Action.CHANGE, kind = Kind.DEADLINE, title = "Sisop", startTime = "07:00")
        val sheet = MessageSheet(ChatText.clean("Pesan", monday), listOf(item), listOf(deadline), monday.atTime(10, 0))
        val row = sheet.rows.single() as Row.WhichDay
        assertEquals("Tugasnya Rabu atau Kamis?", SheetWording.question(row))
        assertEquals("Jam barunya bisa di hari yang sama atau besoknya.", SheetWording.reason(row, item.date))
        assertEquals("Satu jadwal pindah", SheetWording.title(sheet))
    }

    @Test
    fun `a question about the old day quotes the old day`() {
        val item = FoundItem(
            action = Action.CHANGE, title = "Kelas Statistika", shiftDays = 7,
            oldDate = SaidDate(weekday = SaidWeekday.MONDAY), quotes = Quotes(date = "diundur seminggu", old = "Senin"),
        )
        val row = sheet(item).rows.single() as Row.WhichDay
        assertEquals("Kelasnya Senin 11 Januari atau Senin 18 Januari?", SheetWording.question(row))
        assertEquals("Di pesan hanya tertulis \"Senin\".", SheetWording.reason(row, item.date))
        assertEquals("Di pesan hanya tertulis \"Senin\".", SheetWording.reason(row, item.oldDate))
    }

    @Test
    fun `what a repeated announcement adds`() {
        val before = entry(1, "Jarkom").copy(start = null, bring = listOf("laptop"))
        fun additions(after: Event) =
            SheetWording.additions(Row.Completed(0, draftOf(new("Kelas"), "", monday), true, before, after))
        val withRoom = before.copy(place = "Ruang 305", bring = listOf("laptop", "kalkulator"))
        assertEquals("Ruang 305, bawa kalkulator", additions(withRoom))
        assertEquals("10.00", additions(before.copy(start = LocalTime.of(10, 0))))
        assertEquals("tautan, keterangan", additions(before.copy(link = "https://s.id/a", note = "Buku tertutup.")))
        assertEquals("prioritas tinggi", additions(before.copy(priority = Priority.HIGH)))
        assertEquals("", additions(before))
    }
}
