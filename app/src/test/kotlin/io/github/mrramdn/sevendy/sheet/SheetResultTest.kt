package io.github.mrramdn.sevendy.sheet

import android.widget.TextView
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.Sample
import io.github.mrramdn.sevendy.core.Action
import io.github.mrramdn.sevendy.core.Changed
import io.github.mrramdn.sevendy.core.Changes
import io.github.mrramdn.sevendy.core.SaidDate
import io.github.mrramdn.sevendy.core.State
import io.github.mrramdn.sevendy.form.FormEnd
import io.github.mrramdn.sevendy.form.Weekly
import io.github.mrramdn.sevendy.form.field
import io.github.mrramdn.sevendy.form.isShown
import io.github.mrramdn.sevendy.form.open
import io.github.mrramdn.sevendy.form.pickDay
import io.github.mrramdn.sevendy.form.result
import io.github.mrramdn.sevendy.form.tap
import io.github.mrramdn.sevendy.form.typed
import io.github.mrramdn.sevendy.ui.OptionRow
import io.github.mrramdn.sevendy.waitUntil
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What was found, and every answer the user can give to it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "in-rID-w390dp-h848dp-xhdpi")
class SheetResultTest {

    private val sheet = SheetOnScreen()
    private val button get() = sheet.find<TextView>(R.id.sheet_main).text.toString()

    private fun save() {
        sheet.tapMain()
        waitUntil("it is saved") { sheet.title == "Tersimpan" }
    }

    private fun openTwo() {
        sheet.fillTimetable()
        sheet.finds(Messages.replacement, Messages.report)
        sheet.share(Messages.TWO)
    }

    private fun openMove() {
        sheet.fillTimetable()
        sheet.finds(Messages.moved)
        sheet.share(Messages.MOVES)
    }

    private fun openQuestion() {
        sheet.fillTimetable()
        sheet.finds(Messages.exam)
        sheet.share(Messages.WHICH_DAY)
    }

    @Test
    fun `nothing is saved before the day is chosen`() {
        openQuestion()
        assertEquals("Pilih harinya dulu", button)
        sheet.tapMain()
        assertEquals("Ada satu jadwal", sheet.title)

        sheet.tap("Sabtu 9")
        assertEquals("Simpan jadwal", button)
        save()
        assertEquals(LocalDate.of(2027, 1, 9), sheet.agenda().events.single { it.id > 0 }.date)
    }

    @Test
    fun `another day comes from the calendar`() {
        openQuestion()
        sheet.tap("Tanggal lain")
        sheet.confirmPicker("day 0", com.google.android.material.R.id.confirm_button)
        waitUntil("the day is taken") { button == "Simpan jadwal" }
        save()
        // The calendar opens on the first of the two days.
        assertEquals(LocalDate.of(2027, 1, 8), sheet.agenda().events.single { it.id > 0 }.date)
    }

    @Test
    fun `the views stay when an answer is given`() {
        openTwo()
        val before = sheet.blocks()
        sheet.model.decide { include(1, false) }
        sheet.settle()
        assertEquals(before, sheet.blocks())
    }

    @Test
    fun `a class that moves only this time`() {
        openMove()
        assertEquals(2, sheet.blocks().size)
        save()
        val moved = sheet.agenda().events.single { it.movedFrom != null }
        assertEquals(LocalDate.of(2027, 1, 7), moved.date)
        assertEquals(DayOfWeek.FRIDAY, pemweb())
    }

    private fun pemweb(): DayOfWeek = sheet.agenda().timetable.classes.last { it.name == "Pemweb" }.weekday

    @Test
    fun `a class that moves for good, after changing your mind twice`() {
        openMove()
        sheet.tap("Seterusnya")
        waitUntil("it is for good") { button == "Ubah kelas" }
        sheet.tap("Kali ini saja")
        waitUntil("it is only once") { button == "Pindahkan jadwal" }
        sheet.tap("Seterusnya")
        waitUntil("it is for good") { button == "Ubah kelas" }
        save()
        assertEquals(DayOfWeek.THURSDAY, pemweb())
    }

    @Test
    fun `the form opens with the entry and changes it`() {
        openTwo()
        sheet.blocks().first().performClick()
        val request = sheet.form()
        assertEquals("Kelas pengganti Basis Data", request.form.title)
        assertEquals(Weekly.CHOICE, request.weekly)
        assertFalse(request.isNew)
        assertEquals(R.string.sheet_apply, request.save)
        assertEquals(R.string.sheet_leave_out, request.delete)
        assertEquals(Messages.TWO, request.message)

        sheet.answerForm(request.form.copy(place = "Ruang 402"))
        waitUntil("the change is there") { sheet.spoken().first().contains("Ruang 402") }
        assertTrue(sheet.agenda().events.none { it.id > 0 })
        save()
        assertTrue(sheet.agenda().events.any { it.place == "Ruang 402" })
    }

    @Test
    fun `a line of a timetable can be made one class in the form`() {
        sheet.fillTimetable()
        sheet.finds(*Messages.nextTimetable.toTypedArray(), inPicture = Messages.nextTimetableText)
        sheet.sharePicture(Messages.photo(Messages.nextTimetableText))
        sheet.blocks().first().performClick()
        val form = open(sheet.form())
        assertTrue(form.findViewById<OptionRow>(R.id.form_weekly).isOn)
        assertTrue(form.isShown(R.id.form_weekdays))
        assertFalse(form.isShown(R.id.form_date))
        assertEquals("Kalkulus Lanjut", form.typed(R.id.form_title))
        assertEquals("09.20", form.typed(R.id.form_start))
        assertEquals("Ruang 305", form.typed(R.id.form_place))
        assertEquals(setOf(DayOfWeek.MONDAY), sheet.form().form.weekdays)

        form.tap(R.id.form_weekly)
        assertTrue(form.isShown(R.id.form_date))
        form.tap(R.id.form_save)
        assertNull(form.result())
        assertEquals("Pilih tanggalnya", form.field(R.id.form_date).error)
        form.pickDay(LocalDate.of(2027, 1, 11))
        form.tap(R.id.form_save)

        sheet.answerForm(checkNotNull(form.result()).form)
        waitUntil("one of them is no weekly class") { sheet.title == "Ada 4 perubahan" }
        save()
        val once = sheet.agenda().events.single { it.id > 0 }
        assertEquals(LocalDate.of(2027, 1, 11) to "Kalkulus Lanjut", once.date to once.course)
        assertEquals(7 + 3, sheet.agenda().timetable.classes.size)
    }

    @Test
    fun `what was corrected in a moved class stays after Seterusnya`() {
        openMove()
        sheet.blocks().last().performClick()
        sheet.answerForm(sheet.form().form.copy(place = "Ruang 999", note = "bawa KTM"))
        waitUntil("the change is there") { sheet.spoken().last().contains("Ruang 999") }
        sheet.tap("Seterusnya")
        waitUntil("it is for good") { button == "Ubah kelas" }
        assertTrue(sheet.spoken().last(), sheet.spoken().last().contains("Ruang 999"))
        save()
        val pemweb = sheet.agenda().timetable.classes.last { it.name == "Pemweb" }
        assertEquals("Ruang 999" to "bawa KTM", pemweb.place to pemweb.note)
    }

    @Test
    fun `an entry can be left out in the form, and taken in again`() {
        openTwo()
        sheet.blocks().last().performClick()
        sheet.answerForm(sheet.form().form, FormEnd.DELETE)
        waitUntil("it is left out") { button == "Simpan jadwal" }
        assertTrue(sheet.spoken().last().contains("Tidak disimpan"))
        sheet.tap("Simpan juga")
        waitUntil("it is back") { button == "Simpan 2 jadwal" }
    }

    @Test
    fun `the form answers for the right entry after turning the phone`() {
        openTwo()
        sheet.blocks().last().performClick()
        val request = sheet.form()
        sheet.controller.recreate()
        sheet.settle()
        sheet.blocks().last().performClick()
        sheet.answerForm(request.form.copy(title = "Laporan Jarkom"))
        waitUntil("the change is there") { sheet.spoken().last().contains("Laporan Jarkom") }
        assertTrue(sheet.spoken().first().contains("Kelas pengganti Basis Data"))
    }

    @Test
    fun `a moved class goes to the form without a weekly choice`() {
        openMove()
        sheet.blocks().last().performClick()
        assertEquals(Weekly.NEVER, sheet.form().weekly)
    }

    @Test
    fun `a cancelled class has a menu to leave it out`() {
        sheet.fillTimetable()
        sheet.finds(Messages.cancelled, Messages.report)
        sheet.share("${Messages.CANCELLED}. ${Messages.TWO}")
        assertEquals("Ada 2 perubahan", sheet.title)
        assertTrue(sheet.spoken().first().contains("Batal", ignoreCase = true))
        sheet.blocks().first().performClick()
        sheet.tapInMenu("Jangan simpan ini")
        waitUntil("it is left out") { button == "Simpan jadwal" }
        save()
        assertTrue(sheet.agenda().events.none { it.state == State.CANCELLED })
    }

    @Test
    fun `when several entries fit, the user says which`() {
        sheet.fillTimetable()
        val vague = Messages.cancelled.copy(title = "Kelas", course = "", oldDate = SaidDate())
        sheet.finds(vague.copy(action = Action.CANCEL))
        sheet.share("Guys kelas kosong ya")
        assertEquals("Yang mana yang batal?", sheet.title)
        assertEquals("Pilih jadwalnya dulu", button)
    }

    @Test
    fun `after midnight it asks on which day the message was sent`() {
        sheet.app.now = { LocalDateTime.of(2027, 1, 5, 0, 30) }
        openTwoWithoutSample()
        assertTrue(sheet.sees("Sudah lewat tengah malam. Dihitung dari hari apa?"))
        assertEquals("Pilih hari kirimnya dulu", button)
        sheet.tap("Kemarin")
        waitUntil("the day counts") { button == "Simpan 2 jadwal" }
        save()
        assertTrue(sheet.agenda().events.any { it.date == LocalDate.of(2027, 1, 5) })
    }

    /** The sample sets the clock, so this one stays without. */
    private fun openTwoWithoutSample() {
        sheet.finds(Messages.replacement, Messages.report)
        sheet.share(Messages.TWO)
    }

    @Test
    fun `a day of sending further back comes from the calendar`() {
        openTwo()
        sheet.tap("Tanggal lain")
        sheet.confirmPicker("sending-day", com.google.android.material.R.id.confirm_button)
        // The calendar stands on today, so everything is as it was.
        assertEquals("Simpan 2 jadwal", button)
        assertTrue(sheet.sees("Hari ini"))
    }

    @Test
    fun `a timetable is saved for the whole term`() {
        sheet.finds(*Messages.timetable.toTypedArray(), inPicture = Messages.timetableText)
        sheet.sharePicture(Messages.photo())
        assertEquals("Ada 7 kelas mingguan", sheet.title)
        assertTrue(sheet.sees("Masa kuliah"))
        sheet.blocks().first().performClick()
        assertEquals(Weekly.CHOICE, sheet.form().weekly)
        sheet.tap("Ubah")
        sheet.confirmPicker("term", com.google.android.material.R.id.confirm_button)
        save()
        assertEquals(7, sheet.agenda().timetable.classes.size)
        assertTrue(sheet.sees("7 kelas mingguan"))
        assertTrue(sheet.blocks().isEmpty())
    }

    @Test
    fun `when the agenda changed in the meantime it says so and saves nothing`() {
        openMove()
        Sample.save(sheet.app) {
            val agenda = sheet.app.store.agenda()
            val session = agenda.events.first { it.title == "Pemweb" && it.date == LocalDate.of(2027, 1, 8) }
            Changes(changed = listOf(Changed(session, session.copy(place = "Ruang 101"))))
        }
        sheet.tapMain()
        waitUntil("it says so") { sheet.sees("Ada jadwal yang berubah barusan. Cek lagi sebelum disimpan.") }
        assertTrue(sheet.agenda().events.none { it.movedFrom != null })
        assertTrue(sheet.spoken().last().contains("Ruang 101"))
    }
}
