package io.github.mrramdn.sevendy.sheet

import android.graphics.Rect
import android.widget.Checkable
import android.widget.TextView
import androidx.core.widget.NestedScrollView
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.Sample
import io.github.mrramdn.sevendy.core.Action
import io.github.mrramdn.sevendy.core.Changed
import io.github.mrramdn.sevendy.core.Changes
import io.github.mrramdn.sevendy.core.Event
import io.github.mrramdn.sevendy.core.FoundItem
import io.github.mrramdn.sevendy.core.Kind
import io.github.mrramdn.sevendy.core.Relative
import io.github.mrramdn.sevendy.core.SaidDate
import io.github.mrramdn.sevendy.core.SaidWeekday
import io.github.mrramdn.sevendy.core.State
import io.github.mrramdn.sevendy.waitUntil
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Which entry, which hour, and which day the message was sent. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "in-rID-w390dp-h848dp-xhdpi")
class SheetQuestionsTest {

    private val sheet = SheetOnScreen()
    private val button get() = sheet.find<TextView>(R.id.sheet_main).text.toString()
    private val tomorrow = LocalDate.of(2027, 1, 5)

    private fun save() {
        sheet.tapMain()
        waitUntil("it is saved") { sheet.title == "Tersimpan" }
    }

    private fun openLater() {
        val meeting = Event(title = "Rapat angkatan", kind = Kind.MEETING, date = tomorrow, timeWords = "ba'da Isya")
        Sample.save(sheet.app) { Changes(added = listOf(meeting)) }
        sheet.finds(Messages.later)
        sheet.share(Messages.LATER)
    }

    @Test
    fun `the new hour comes from the clock`() {
        openLater()
        assertTrue(sheet.sees("Jam barunya?"))
        assertEquals("Pilih jamnya dulu", button)
        sheet.tap("Pilih jam")
        sheet.confirmPicker("hour 0", com.google.android.material.R.id.material_timepicker_ok_button)
        waitUntil("the hour is taken") { button == "Pindahkan jadwal" }
        save()
        assertEquals(LocalTime.of(8, 0), sheet.agenda().events.single().start)
    }

    @Test
    fun `an hour that nobody knows does not hold it up`() {
        openLater()
        sheet.tap("Belum tahu")
        waitUntil("it can be saved") { button != "Pilih jamnya dulu" }
        save()
        val meeting = sheet.agenda().events.single()
        assertNull(meeting.start)
        assertTrue(meeting.timeWords.contains("diundur 1 jam"))
    }

    @Test
    fun `morning or evening can be changed, but one is taken already`() {
        sheet.finds(Messages.seven)
        sheet.share(Messages.SEVEN)
        assertTrue(sheet.sees("Jamnya 07.00 atau 19.00?"))
        assertEquals("Simpan jadwal", button)
        val other = if (sheet.spoken().single().contains("07.00")) "19.00" else "07.00"
        sheet.tap(other)
        waitUntil("the other one is taken") { sheet.spoken().single().contains(other) }
        save()
        assertEquals(LocalTime.parse(other.replace('.', ':')), sheet.agenda().events.single().start)
    }

    private fun openWhichEntry() {
        sheet.fillTimetable()
        sheet.finds(Messages.cancelled.copy(title = "Kelas", course = "", oldDate = SaidDate()))
        sheet.share("Guys kelas kosong ya")
    }

    private fun cancelled(): List<String> =
        sheet.agenda().events.filter { it.state == State.CANCELLED }.map { it.title }

    @Test
    fun `one of the entries that fit`() {
        openWhichEntry()
        sheet.tap("Basis Data, Sen 4 Jan 13.20")
        waitUntil("it is taken") { button == "Tandai batal" }
        save()
        assertEquals(listOf("Basis Data"), cancelled())
    }

    private val wednesday = SaidDate(weekday = SaidWeekday.WEDNESDAY)
    private val allClasses =
        FoundItem(action = Action.CHANGE, kind = Kind.CLASS, title = "Semua kelas", oldDate = wednesday)

    @Test
    fun `all classes of a day at once, each with its own block`() {
        sheet.fillTimetable()
        sheet.finds(allClasses.copy(place = "Zoom"))
        sheet.share("Rabu semua kelas online di Zoom ya")
        sheet.tap("Semuanya")
        waitUntil("both are taken") { button == "Simpan 2 perubahan" }
        save()
        val online = sheet.agenda().events.filter { it.place == "Zoom" }.map { it.title }
        assertEquals(listOf("Mobile Programming", "PBO"), online)
    }

    @Test
    fun `one hour for all of them is not offered`() {
        sheet.fillTimetable()
        sheet.finds(allClasses.copy(startTime = "10:00"))
        sheet.share("Rabu kelas jam 10 ya")
        assertFalse(sheet.sees("Semuanya"))
        assertTrue(sheet.sees("Bukan salah satunya"))
    }

    @Test
    fun `a class that left the day that is off can still be cancelled`() {
        sheet.fillTimetable()
        val session = sheet.agenda().events.first { it.title == "PBO" }
        val moved = session.copy(date = session.date.plusDays(1), movedFrom = session.date)
        Sample.save(sheet.app) { Changes(changed = listOf(Changed(session, moved))) }
        sheet.finds(Messages.cancelled.copy(title = "Kelas PBO", course = "PBO", oldDate = wednesday))
        sheet.share("Ingat ya, Rabu kelas PBO kosong")
        assertTrue(sheet.spoken().single().contains("Sudah ada di jadwalmu"))
        sheet.tap("Pilih jadwalnya")
        sheet.pickEntry("PBO, Kam 7 Jan 13.20")
        waitUntil("it is taken") { button == "Tandai batal" }
        save()
        assertEquals(listOf("PBO"), cancelled())
    }

    /** With letters as wide as on a phone. */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `no name of an entry is cut off`() {
        openWhichEntry()
        val long = sheet.saying("Mobile Programming, Rab 6 Jan 09.20").single() as TextView
        assertEquals(0, (0 until long.lineCount).sumOf { long.layout.getEllipsisCount(it) })
    }

    @Test
    fun `another entry than the one that was found`() {
        sheet.fillTimetable()
        sheet.finds(Messages.cancelled)
        sheet.share(Messages.CANCELLED)
        sheet.blocks().single().performClick()
        sheet.tapInMenu("Pilih jadwal lain")
        sheet.pickEntry("PBO, Rab 6 Jan 13.20")
        waitUntil("it is taken") { sheet.spoken().single().contains("PBO") }
        save()
        assertEquals(listOf("PBO"), cancelled())
    }

    @Test
    fun `another sending day can be picked again`() {
        sheet.fillTimetable()
        sheet.finds(Messages.replacement, Messages.report)
        sheet.share(Messages.TWO)
        sheet.model.decide { countFrom(LocalDate.of(2027, 1, 1)) }
        sheet.settle()
        sheet.tap("Jum 1 Jan")
        sheet.confirmPicker("sending-day", com.google.android.material.R.id.confirm_button)
        assertTrue(sheet.sees("Jum 1 Jan"))
    }

    @Test
    fun `a message from the night counts from the day in its header or the one before`() {
        sheet.finds(Messages.replacement)
        sheet.share("[3/1 01.32] Rina: " + Messages.TWO)
        assertTrue(sheet.sees("Dikirim lewat tengah malam. Dihitung dari hari apa?"))
        assertFalse(sheet.sees("Sudah lewat tengah malam. Dihitung dari hari apa?"))
        assertEquals("Pilih hari kirimnya dulu", button)
        // The day after the 2nd was yesterday.
        sheet.tap("Sab 2 Jan")
        waitUntil("it is over") { sheet.spoken().single().contains("Sudah lewat, tidak disimpan") }
        sheet.tap("Kemarin")
        waitUntil("it is counted from the 3rd") { button == "Simpan jadwal" }
        save()
        assertEquals(LocalDate.of(2027, 1, 4), sheet.agenda().events.single().date)
    }

    /** On Monday 15 February the classes of the sample still go on until 25 April. */
    private fun openNextTimetable() {
        sheet.fillTimetable()
        sheet.app.now = { LocalDate.of(2027, 2, 15).atTime(10, 0) }
        sheet.finds(*Messages.nextTimetable.toTypedArray(), inPicture = Messages.nextTimetableText)
        sheet.sharePicture(Messages.photo(Messages.nextTimetableText))
        waitUntil("the question is there") { sheet.sees("Kelas yang sekarang berjalan sampai 25 April 2027.") }
        assertEquals("Pilih semesternya dulu", button)
        assertFalse(sheet.sees("Masa kuliah"))
    }

    @Test
    @Config(qualifiers = "in-rID-w360dp-h500dp-xhdpi")
    fun `the button that says what is missing scrolls to the whole question`() {
        sheet.askForLessMovement()
        openNextTimetable()
        val scroll = sheet.find<NestedScrollView>(R.id.sheet_scroll)
        val question = sheet.saying("Untuk semester yang mana?").single()
        sheet.tapMain()
        assertTrue(scroll.scrollY > 0)
        val place = Rect().also { question.getDrawingRect(it) }
        scroll.offsetDescendantRectToMyCoords(question, place)
        // At the edge the text fades.
        assertTrue(place.top - scroll.scrollY >= scroll.verticalFadingEdgeLength)
    }

    private fun classes() = sheet.agenda().timetable.classes.associate { it.name to (it.firstDay to it.lastDay) }

    @Test
    fun `a new term begins on the day that the user picks, and the old classes stop before it`() {
        openNextTimetable()
        sheet.tap("Semester baru")
        sheet.confirmPicker("first-day", com.google.android.material.R.id.confirm_button)
        waitUntil("the term is known") { button == "Simpan 4 kelas" }
        assertTrue(sheet.sees("Kelas yang sekarang berjalan sampai 14 Februari 2027."))
        assertTrue(sheet.sees("Masa kuliah"))
        assertFalse(sheet.sees("Ini masih perkiraan. Ketuk Ubah kalau tanggal kuliahmu beda."))
        save()
        assertTrue(sheet.sees("4 kelas mingguan"))
        val first = LocalDate.of(2027, 2, 15)
        assertEquals(first, classes().getValue("Kalkulus Lanjut").first)
        assertEquals(first.minusDays(1), classes().getValue("Statistika").second)
        assertEquals(11, classes().size)
    }

    @Test
    fun `the first day of the term is called a guess until the user has picked it`() {
        val guess = "Ini masih perkiraan. Ketuk Ubah kalau tanggal kuliahmu beda."
        sheet.finds(*Messages.timetable.toTypedArray(), inPicture = Messages.timetableText)
        sheet.sharePicture(Messages.photo())
        assertTrue(sheet.sees(guess))
        sheet.tap("Ubah")
        sheet.confirmPicker("term", com.google.android.material.R.id.confirm_button)
        waitUntil("it is no guess any more") { !sheet.sees(guess) }
    }

    @Test
    fun `the calendar for a new term can be closed, and the answer can change`() {
        openNextTimetable()
        sheet.tap("Semester baru")
        sheet.confirmPicker("first-day", com.google.android.material.R.id.cancel_button)
        assertEquals("Pilih semesternya dulu", button)
        sheet.tap("Semester ini")
        waitUntil("it is this one") { button == "Simpan 4 kelas" }
        assertTrue(sheet.sees("Kelas yang sekarang berjalan sampai 25 April 2027."))
        sheet.tap("Semester baru")
        sheet.confirmPicker("first-day", com.google.android.material.R.id.confirm_button)
        waitUntil("it is a new one") { sheet.sees("Kelas yang sekarang berjalan sampai 14 Februari 2027.") }
        sheet.tap("Semester ini")
        waitUntil("it is this one again") { sheet.sees("Kelas yang sekarang berjalan sampai 25 April 2027.") }
        save()
        assertEquals(LocalDate.of(2027, 4, 25), classes().getValue("Statistika").second)
        assertEquals(LocalDate.of(2027, 4, 25), classes().getValue("Kalkulus Lanjut").second)
    }

    @Test
    fun `undo gives the old classes back their days`() {
        openNextTimetable()
        sheet.tap("Semester baru")
        sheet.confirmPicker("first-day", com.google.android.material.R.id.confirm_button)
        waitUntil("the term is known") { button == "Simpan 4 kelas" }
        save()
        sheet.tap("Urungkan")
        waitUntil("it is undone") { sheet.agenda().timetable.classes.size == 7 }
        assertEquals(setOf(LocalDate.of(2027, 4, 25)), sheet.agenda().timetable.classes.map { it.lastDay }.toSet())
    }

    @Test
    fun `a class that is cancelled for good is one block, and can be cancelled only once`() {
        sheet.fillTimetable()
        sheet.finds(Messages.cancelledForGood)
        sheet.share(Messages.CANCELLED_FOR_GOOD)
        assertEquals("16 jadwal batal", sheet.title)
        assertTrue(sheet.spoken().single().contains("Batal, 7 Januari sampai 22 April 2027"))
        sheet.tap("Kali ini saja")
        waitUntil("it is only one day") { sheet.title == "Satu jadwal batal" }
        sheet.tap("Seterusnya")
        waitUntil("it is every week") { sheet.title == "16 jadwal batal" }
        save()
        assertTrue(sheet.spoken().single().contains("Batal, 7 Januari sampai 22 April 2027"))
        assertEquals(List(16) { "IMK" }, cancelled())
    }

    @Test
    fun `a new weekly class says what to bring and when it begins`() {
        sheet.fillTimetable()
        sheet.finds(Messages.laterClass)
        sheet.share(Messages.LATER_CLASS)
        val block = sheet.spoken().single()
        assertTrue(block, block.contains("bawa kalkulator") && block.contains("Mulai Kamis 14 Januari"))
        save()
        val sessions = sheet.agenda().events.filter { it.title == "Kelas tambahan Kalkulus" }
        assertEquals(LocalDate.of(2027, 1, 14), sessions.first().date)
        assertTrue(sessions.all { it.bring == listOf("kalkulator") })
    }

    @Test
    fun `a class that goes for good to the hour of another one says so`() {
        sheet.fillTimetable()
        sheet.finds(Messages.withClash)
        sheet.share(Messages.WITH_CLASH)
        assertEquals("Satu kelas mingguan berubah", sheet.title)
        val (before, after) = sheet.spoken()
        assertFalse(before, before.contains("Bentrok"))
        assertTrue(after, after.contains("Bentrok dengan Mobile Programming, 09.20"))
    }

    @Test
    fun `after midnight the day of sending is only shown when it makes no difference`() {
        sheet.app.now = { tomorrow.atTime(0, 30) }
        val thursday = SaidDate(weekday = SaidWeekday.THURSDAY, relative = Relative.THIS)
        sheet.finds(Messages.replacement.copy(date = thursday))
        for (header in listOf("", "[5/1 00.15] Rina: ")) {
            sheet.share(header + Messages.TWO.replace("besok", "Kamis ini"))
            assertTrue(sheet.sees("Pesannya dikirim"))
            assertTrue((sheet.saying("Hari ini").single() as Checkable).isChecked)
            assertEquals("Simpan jadwal", button)
        }
    }

    @Test
    fun `a screen reader hears which of the two days is the old one`() {
        sheet.fillTimetable()
        sheet.finds(Messages.moved)
        sheet.share(Messages.MOVES)
        val (before, after) = sheet.spoken()
        assertTrue(before.startsWith("Jadwal lama: Pemweb"))
        assertTrue(after.startsWith("Pemweb"))

        sheet.tap("Seterusnya")
        waitUntil("it is for good") { button == "Ubah kelas" }
        assertTrue(sheet.spoken().first().startsWith("Jadwal lama: Pemweb"))
        // The first Thursday, and not the Monday of that week.
        assertTrue(sheet.spoken().last().contains("Mulai Kamis 7 Januari"))
    }

    @Test
    fun `the hint is only there when there is something to tap`() {
        sheet.fillTimetable()
        sheet.finds(Messages.exam)
        sheet.share(Messages.WHICH_DAY)
        assertFalse(sheet.sees("Ketuk jadwalnya kalau ada yang perlu diubah."))
        sheet.tap("Jumat 8")
        assertTrue(sheet.sees("Ketuk jadwalnya kalau ada yang perlu diubah."))
    }
}
