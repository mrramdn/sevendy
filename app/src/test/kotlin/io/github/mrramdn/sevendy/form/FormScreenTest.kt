package io.github.mrramdn.sevendy.form

import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.button.MaterialButton
import io.github.mrramdn.sevendy.Pictures
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.Sample
import io.github.mrramdn.sevendy.SevendyApp
import io.github.mrramdn.sevendy.core.EventForm
import io.github.mrramdn.sevendy.core.Kind
import io.github.mrramdn.sevendy.core.Priority
import io.github.mrramdn.sevendy.core.classId
import io.github.mrramdn.sevendy.ui.OptionRow
import io.github.mrramdn.sevendy.ui.dp
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "in-rID-w390dp-h848dp-xhdpi")
class FormScreenTest {

    private val app = RuntimeEnvironment.getApplication() as SevendyApp

    @Before
    fun fill() = Sample.fill(app)

    @Test
    fun `a session that changes for good`() {
        val agenda = runBlocking { app.store.agenda() }
        val session = agenda.events.first { it.title == "Basis Data" && it.date == LocalDate.of(2027, 1, 11) }
        val request = FormRequest(
            agenda.formFor(session), R.string.edit_class, Weekly.SESSION, isNew = false, entryId = session.id,
            classId = checkNotNull(session.classId),
        )
        val screen = open(request)
        assertEquals("Kelas Senin yang lain tidak berubah.", screen.words(R.id.form_session_note))
        assertFalse("it does not stand in its own way", screen.isShown(R.id.form_time_notes))
        Pictures.save(screen, "form-session-once-light")

        screen.findViewById<ViewGroup>(R.id.form_session).getChildAt(1).performClick()
        idle()
        assertEquals("Berlaku mulai Senin 11 Januari.", screen.words(R.id.form_session_note))
        assertTrue(screen.isShown(R.id.form_weekdays))
        assertFalse(screen.isShown(R.id.form_date))
        Pictures.save(screen, "form-session-light")

        screen.tapDay("Rabu")
        assertEquals("Berlaku mulai Rabu 13 Januari.", screen.words(R.id.form_session_note))
        screen.tap(R.id.form_save)
        assertEquals(setOf(DayOfWeek.WEDNESDAY), screen.result()?.form?.weekdays)
        assertTrue(checkNotNull(screen.result()).form.isWeekly)
    }

    @Test
    fun `next to the message`() {
        val message = "Selamat pagi semuanya, mohon maaf mengganggu waktunya. Untuk rapat himpunan minggu depan " +
            "jadinya hari Rabu ba'da Isya lewat Zoom ya, tautannya menyusul di grup ini. Yang belum mengisi daftar " +
            "hadir minggu lalu tolong segera diisi, dan jangan lupa membawa laporan tiap divisi. Terima kasih."
        val form = EventForm(kind = Kind.MEETING, title = "Rapat himpunan", timeWords = "ba'da Isya", place = "Zoom")
        val screen = open(FormRequest(form, message = message, offersAgenda = true))
        assertEquals("ba'da Isya", screen.typed(R.id.form_start))
        assertTrue(screen.isShown(R.id.form_message_toggle))
        Pictures.save(screen, "form-message-light")
        screen.tap(R.id.form_message_toggle)
        assertEquals("Tampilkan sebagian", screen.words(R.id.form_message_toggle))
        screen.tap(R.id.form_open_agenda)
        assertEquals(FormEnd.SHOW_AGENDA, screen.result()?.end)
    }

    @Test
    fun `next to the message with large text`() {
        RuntimeEnvironment.setFontScale(2f)
        val screen = open(FormRequest(meeting, message = "Rapat jadi Rabu.", offersAgenda = true))
        Pictures.save(screen, "form-message-large")
    }

    @Test
    fun `leaving for the timetable asks first when something was typed`() {
        val screen = open(FormRequest(EventForm(), message = "Basdat pindah ke Selasa", offersAgenda = true))
        screen.type(R.id.form_title, "Basdat")
        screen.tap(R.id.form_open_agenda)
        assertFalse(screen.isFinishing)
        (ShadowDialog.getLatestDialog() as AlertDialog).getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        idle()
        assertTrue(screen.isFinishing)
        assertEquals(FormEnd.SHOW_AGENDA, screen.result()?.end)
    }

    @Test
    fun `something new that comes back every week says until when`() {
        val screen = open(FormRequest(EventForm()))
        val weekly = screen.findViewById<OptionRow>(R.id.form_weekly)
        fun note() = weekly.findViewById<TextView>(R.id.option_note)
        assertFalse(note().isShown)
        screen.tap(R.id.form_kind_class)
        assertEquals("Sampai 25 April 2027", note().text)
        screen.tap(R.id.form_kind_event)
        screen.tap(R.id.form_weekly)
        assertEquals("Sampai 4 Januari 2028", note().text)
        Pictures.save(screen, "form-weekly-light")
    }

    @Test
    fun `turning the phone keeps what was typed`() {
        val screen = start(FormRequest(EventForm()))
        screen.get().type(R.id.form_title, "Rapat himpunan")
        screen.get().tap(R.id.form_kind_exam)
        screen.get().tap(R.id.form_more)
        screen.get().input(R.id.form_place).requestFocus()
        screen.recreate()
        idle()
        assertEquals("Rapat himpunan", screen.get().typed(R.id.form_title))
        assertTrue(screen.get().isShown(R.id.form_course))
        assertTrue(screen.get().isShown(R.id.form_note))
        assertFalse(screen.get().isShown(R.id.form_more))
        assertTrue("the cursor is still there", screen.get().input(R.id.form_place).isFocused)
    }

    @Test
    fun `turning the phone does not cut what messages brought`() {
        val long = exam.copy(
            title = "Ujian ".repeat(33), course = "Jarkom ".repeat(28), place = "Gedung ".repeat(28),
            bring = "kertas, ".repeat(240), link = "https://forms.gle/" + "a".repeat(1_900),
            note = "Catatan.\n".repeat(200),
        )
        val screen = start(FormRequest(long, weekly = Weekly.NEVER))
        screen.recreate()
        idle()
        screen.get().tap(R.id.form_save)
        assertEquals(long, screen.get().result()?.form)
    }

    @Test
    fun `an hour is only asked for when the entry comes back every week`() {
        val screen = open(FormRequest(EventForm()))
        fun start() = screen.field(R.id.form_start).placeholderText
        assertEquals("Tidak wajib", start())
        screen.tap(R.id.form_kind_deadline)
        assertEquals("Tidak wajib", start())
        screen.tap(R.id.form_kind_class)
        assertEquals("Pilih jam", start())
        screen.tap(R.id.form_weekly)
        assertEquals("Tidak wajib", start())
    }

    @Test
    fun `only a task has a priority`() {
        val screen = start(FormRequest(EventForm(kind = Kind.DEADLINE)))
        fun choice(place: Int) = screen.get().findViewById<ViewGroup>(R.id.form_priority).getChildAt(place)
        assertEquals("Tambah tugas", screen.get().words(R.id.top_title))
        assertTrue("Sedang", choice(1).let { it as MaterialButton }.isChecked)
        screen.get().type(R.id.form_title, "Laporan praktikum")
        assertFalse("no day yet", screen.get().isShown(R.id.form_reminders))
        screen.get().pickDay(LocalDate.of(2027, 1, 8))
        assertEquals("Pengingat: Kamis 19.00 dan Jumat 07.00", screen.get().words(R.id.form_reminders))
        choice(2).performClick()
        idle()
        assertEquals("Pengingat: Selasa 19.00, Kamis 19.00, dan Jumat 07.00", screen.get().words(R.id.form_reminders))
        Pictures.save(screen.get(), "form-task-light")

        // It is still there after another kind was looked at, and after the phone was turned.
        screen.get().tap(R.id.form_kind_event)
        assertFalse(screen.get().isShown(R.id.form_priority))
        screen.get().tap(R.id.form_kind_deadline)
        screen.recreate()
        idle()
        assertTrue("Tinggi", choice(2).let { it as MaterialButton }.isChecked)
        screen.get().tap(R.id.form_save)
        assertEquals(Priority.HIGH, screen.get().result()?.form?.priority)
    }

    @Test
    fun `a restart by the system keeps what was typed`() {
        val before = start(FormRequest(EventForm()))
        before.get().tap(R.id.form_kind_class)
        before.get().tapDay("Kamis")
        before.get().type(R.id.form_title, "Kalkulus")
        before.get().tap(R.id.form_save)
        val screen = restarted(before)
        assertEquals("Kalkulus", screen.typed(R.id.form_title))
        assertEquals("Pilih jam mulainya", screen.field(R.id.form_start).error)
        screen.pickHour(R.id.form_start, 7, 20)
        screen.tap(R.id.form_save)
        assertEquals(setOf(DayOfWeek.THURSDAY), screen.result()?.form?.weekdays)
    }

    @Test
    fun `choosing a class asks for days instead of a date`() {
        val screen = open(FormRequest(EventForm()))
        assertTrue(screen.isShown(R.id.form_date))
        screen.tap(R.id.form_kind_class)
        assertTrue(screen.findViewById<OptionRow>(R.id.form_weekly).isOn)
        assertTrue(screen.isShown(R.id.form_weekdays))
        assertFalse(screen.isShown(R.id.form_date))
        assertEquals("Mata kuliah", screen.field(R.id.form_title).hint)

        screen.tap(R.id.form_kind_event)
        assertFalse(screen.findViewById<OptionRow>(R.id.form_weekly).isOn)
        screen.tap(R.id.form_weekly)
        screen.tap(R.id.form_kind_class)
        screen.tap(R.id.form_kind_event)
        assertTrue("the user has turned it on", screen.findViewById<OptionRow>(R.id.form_weekly).isOn)
        screen.tap(R.id.form_kind_exam)
        assertFalse(screen.isShown(R.id.form_weekly))
        assertTrue(screen.isShown(R.id.form_date))
    }

    @Test
    fun `the button counts the classes`() {
        val screen = open(newClass)
        assertEquals("Simpan", screen.words(R.id.form_save))
        screen.tapDay("Senin")
        screen.tapDay("Rabu")
        assertEquals("Simpan 2 kelas", screen.words(R.id.form_save))
        screen.tapDay("Senin")
        assertEquals("Simpan", screen.words(R.id.form_save))
    }

    @Test
    fun `one class has one day`() {
        val request = newClass.copy(form = twoClasses.copy(weekdays = setOf(DayOfWeek.MONDAY)), isNew = false)
        val screen = open(request)
        screen.tapDay("Kamis")
        // Tapped again it stays, because a class without a day is no class.
        screen.tapDay("Kamis")
        screen.tap(R.id.form_save)
        assertEquals(setOf(DayOfWeek.THURSDAY), screen.result()?.form?.weekdays)
    }

    @Test
    fun `every mistake has its words, and they go away one by one`() {
        val screen = open(newClass)
        screen.tap(R.id.form_save)
        assertFalse(screen.isFinishing)
        assertEquals("Isi mata kuliahnya", screen.field(R.id.form_title).error)
        assertEquals("Pilih jam mulainya", screen.field(R.id.form_start).error)
        assertTrue(screen.isShown(R.id.form_weekdays_mistake))
        assertTrue(screen.input(R.id.form_title).isFocused)

        screen.type(R.id.form_title, "Kalkulus")
        assertNull(screen.field(R.id.form_title).error)
        screen.tap(R.id.form_save)
        assertTrue(screen.findViewById<WeekdayPicker>(R.id.form_weekdays).first.isFocused)

        screen.tapDay("Senin")
        assertFalse(screen.isShown(R.id.form_weekdays_mistake))
        screen.tap(R.id.form_save)
        assertTrue(screen.input(R.id.form_start).isFocused)

        screen.pickHour(R.id.form_start, 7, 20)
        assertNull(screen.field(R.id.form_start).error)
        screen.tap(R.id.form_save_and_more)
        assertEquals(FormEnd.SAVE_AND_MORE, screen.result()?.end)
    }

    @Test
    fun `an event needs a title and a date`() {
        val screen = open(FormRequest(EventForm()))
        screen.tap(R.id.form_save)
        assertEquals("Isi judulnya", screen.field(R.id.form_title).error)
        assertEquals("Pilih tanggalnya", screen.field(R.id.form_date).error)
        assertNull(screen.field(R.id.form_start).error)
    }

    @Test
    fun `the label and the value of a field stand clear of each other at every size of text`() {
        for (scale in listOf(1f, 1.3f, 1.8f, 2f)) {
            RuntimeEnvironment.setFontScale(scale)
            val screen = open(FormRequest(meeting))
            val label = TextView(screen).apply { setTextAppearance(R.style.Text_Sevendy_Small) }
            for (id in listOf(R.id.form_title, R.id.form_course, R.id.form_date, R.id.form_start, R.id.form_place)) {
                assertTrue("at $scale", screen.input(id).paddingTop >= screen.field(id).dp(8f) + label.lineHeight)
            }
        }
    }

    @Test
    fun `a link that is no link is a mistake`() {
        val screen = open(FormRequest(meeting.copy(link = "ruang zoom")))
        screen.tap(R.id.form_save)
        assertEquals("Tautannya belum benar", screen.field(R.id.form_link).error)
        assertTrue(screen.input(R.id.form_link).isFocused)
    }

    @Test
    fun `the length of the class before fills in the end, which can be taken out again`() {
        val screen = open(FormRequest.after(twoClasses, app).copy(weekly = Weekly.ALWAYS))
        assertEquals("“Kalkulus” tersimpan", screen.words(R.id.form_notice))
        assertEquals("“Kalkulus” tersimpan. Tambah jadwal", screen.title)
        Pictures.save(screen, "form-next-light")
        screen.pickHour(R.id.form_start, 7, 20)
        assertEquals("09.00", screen.typed(R.id.form_end))
        screen.field(R.id.form_end).findViewById<View>(com.google.android.material.R.id.text_input_end_icon)
            .performClick()
        idle()
        assertEquals("", screen.typed(R.id.form_end))
        screen.pickHour(R.id.form_start, 8, 20)
        assertEquals("", screen.typed(R.id.form_end))
    }

    @Test
    fun `a clash and a time that is over are only told`() {
        val today = Sample.now.toLocalDate()
        val early = meeting.copy(date = today, start = LocalTime.of(9, 30), end = LocalTime.of(10, 0))
        val screen = open(FormRequest(early))
        assertEquals("Waktunya sudah lewat.\nBentrok dengan Statistika, 09.20.", screen.words(R.id.form_time_notes))
        Pictures.save(screen, "form-notes-light")
        screen.tap(R.id.form_save)
        assertNotNull(screen.result())
    }

    @Test
    fun `leaving asks first when something was changed`() {
        val controller = start(FormRequest(meeting))
        controller.get().type(R.id.form_title, "Rapat")
        controller.get().onBackPressedDispatcher.onBackPressed()
        idle()
        assertFalse(controller.get().isFinishing)
        Pictures.save(controller.get(), "form-leave-light")
        // The question is still there after the phone was turned.
        val screen = controller.recreate().get()
        idle()
        (ShadowDialog.getLatestDialog() as AlertDialog).getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        idle()
        assertTrue(screen.isFinishing)
        assertNull(screen.result())
    }

    @Test
    fun `leaving without a change just closes`() {
        val screen = open(FormRequest(meeting))
        screen.type(R.id.form_title, "Rapat")
        screen.type(R.id.form_title, "Rapat himpunan")
        screen.findViewById<View>(R.id.top_back).performClick()
        assertTrue(screen.isFinishing)
    }

    /** Android gives the way back to whoever began to listen last. The keyboard only comes after the form. */
    @Test
    fun `the form listens to the way back before anything is typed, so an open keyboard goes first`() {
        val screen = open(FormRequest(EventForm()))
        assertTrue(screen.onBackPressedDispatcher.hasEnabledCallbacks())
        screen.onBackPressedDispatcher.onBackPressed()
        assertTrue(screen.isFinishing)
        assertNull(screen.result())
    }

    @Test
    fun `a time in words can be taken out like an hour`() {
        val screen = open(FormRequest(meeting.copy(start = null, timeWords = "ba'da Isya")))
        assertEquals("ba'da Isya", screen.typed(R.id.form_start))
        screen.field(R.id.form_start).findViewById<View>(com.google.android.material.R.id.text_input_end_icon)
            .performClick()
        idle()
        assertEquals("", screen.typed(R.id.form_start))
        screen.tap(R.id.form_save)
        assertEquals("", screen.result()?.form?.timeWords)
    }

    @Test
    fun `deleting gives back the entry as it was`() {
        val request = FormRequest(twoClasses, weekly = Weekly.ALWAYS, isNew = false, delete = R.string.undo)
        val screen = open(request)
        screen.type(R.id.form_title, "")
        screen.tap(R.id.form_delete)
        assertEquals(request.answer(end = FormEnd.DELETE), screen.result())
    }

    @Test
    fun `a weekly event of your own can only become a class`() {
        val futsal = EventForm(title = "Latihan futsal", isWeekly = true, weekdays = setOf(DayOfWeek.SATURDAY))
        val screen = open(FormRequest(futsal, weekly = Weekly.ALWAYS, isNew = false))
        assertTrue(screen.isShown(R.id.form_kind_class))
        assertFalse(screen.isShown(R.id.form_kind_exam))
        assertFalse(screen.isShown(R.id.form_colors))
        assertEquals("Tambah barang bawaan, tautan, atau keterangan", screen.words(R.id.form_more))
    }

    @Test
    fun `the names in the timetable are suggested`() {
        val screen = open(FormRequest(exam, weekly = Weekly.NEVER))
        assertTrue("Jaringan Komputer" in screen.courses())
        assertTrue(screen.isShown(R.id.form_bring))
        assertFalse(screen.isShown(R.id.form_more))
        assertTrue(screen.findViewById<MaterialButton>(R.id.form_save).isShown)
    }

    @Test
    fun `with large text the keyboard takes the place of the second button`() {
        RuntimeEnvironment.setFontScale(2f)
        val screen = open(newClass)
        val keyboard = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, 500))
            .setVisible(WindowInsetsCompat.Type.ime(), true)
            .build()
        ViewCompat.dispatchApplyWindowInsets(screen.window.decorView, keyboard)
        idle()
        assertTrue(screen.isShown(R.id.form_save))
        assertFalse(screen.isShown(R.id.form_save_and_more))
    }
}
