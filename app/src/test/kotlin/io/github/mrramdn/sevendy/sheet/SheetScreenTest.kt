package io.github.mrramdn.sevendy.sheet

import android.Manifest.permission.POST_NOTIFICATIONS
import android.app.NotificationManager
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.widget.EditText
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.Sample
import io.github.mrramdn.sevendy.core.EventForm
import io.github.mrramdn.sevendy.core.Kind
import io.github.mrramdn.sevendy.form.FormEnd
import io.github.mrramdn.sevendy.main.MainActivity
import io.github.mrramdn.sevendy.net.ReadRequest
import io.github.mrramdn.sevendy.net.Reason
import io.github.mrramdn.sevendy.remind.Notifications
import io.github.mrramdn.sevendy.waitUntil
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.awaitCancellation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

/** What comes in, what the buttons at the bottom do, and how the sheet goes away. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "in-rID-w390dp-h848dp-xhdpi")
class SheetScreenTest {

    private val sheet = SheetOnScreen()

    private fun started(): Intent = shadowOf(sheet.activity).nextStartedActivity

    private fun outside(): View =
        ShadowDialog.getLatestDialog().findViewById(com.google.android.material.R.id.touch_outside)

    private fun openResult() {
        sheet.fillTimetable()
        sheet.finds(Messages.replacement, Messages.report)
        sheet.share(Messages.TWO)
    }

    private fun save() {
        sheet.tapMain()
        waitUntil("it is saved") { sheet.title == "Tersimpan" }
    }

    @Test
    fun `the cross brings the user back to the chat`() {
        openResult()
        sheet.find<View>(R.id.sheet_close).performClick()
        sheet.waitForMovement()
        assertTrue(sheet.activity.isFinishing)
    }

    @Test
    fun `going back does so as well`() {
        openResult()
        @Suppress("DEPRECATION")
        ShadowDialog.getLatestDialog().onBackPressed()
        sheet.waitForMovement()
        assertTrue(sheet.activity.isFinishing)
    }

    @Test
    fun `a tap beside the sheet closes it, but not while there are answers to lose`() {
        openResult()
        outside().performClick()
        sheet.waitForMovement()
        assertFalse(sheet.activity.isFinishing)

        save()
        outside().performClick()
        sheet.waitForMovement()
        assertTrue(sheet.activity.isFinishing)
    }

    @Test
    fun `turning the phone keeps the sheet and what was decided`() {
        openResult()
        sheet.model.decide { include(1, false) }
        sheet.settle()
        sheet.controller.recreate()
        sheet.settle()
        assertFalse(sheet.activity.isFinishing)
        assertTrue(sheet.sees("Simpan juga"))
        assertEquals("Ada satu jadwal", sheet.title)
    }

    @Test
    fun `what other apps send never crashes it`() {
        val text = Intent(Intent.ACTION_SEND).setType("text/plain")
        val image = Intent(Intent.ACTION_SEND).setType("image/jpeg")
        val strange = listOf(
            Intent(), text, image, Intent(text).putExtra(Intent.EXTRA_TEXT, 7), Intent(text).putExtra("other", "x"),
            Intent(image).putExtra(Intent.EXTRA_STREAM, "no address"),
            Intent(text).putExtra(Intent.EXTRA_TEXT, "  \n "),
        )
        for (intent in strange) {
            sheet.open(intent)
            assertEquals("$intent", "Belum ada pesan", sheet.title)
        }
        sheet.open(Intent(image).putExtra(Intent.EXTRA_STREAM, Uri.parse("content://nobody/1")))
        assertEquals("Gambarnya tidak bisa dibuka", sheet.title)
    }

    @Test
    fun `another app cannot have Sevendy read what was copied`() {
        sheet.agree()
        sheet.app.send = { error("Nobody shared this") }
        sheet.paste(Messages.TWO)
        val own = SheetActivity.paste(sheet.app)
        sheet.openFromOutside(own)
        assertEquals("Belum ada pesan", sheet.title)
        assertNull(sheet.model.message)
    }

    @Test
    fun `nothing is sent before the consent`() {
        var sent = 0
        sheet.app.send = { sent++; awaitCancellation() }
        sheet.share(Messages.TWO)
        assertTrue(sheet.sees("Yang akan dikirim"))
        assertEquals(0, sent)
        sheet.tap("Setuju dan baca")
        waitUntil("it is being read") { sheet.title == "Membaca pesan" }
        assertEquals(1, sent)
    }

    @Test
    fun `the privacy policy can be read first`() {
        sheet.share(Messages.TWO)
        sheet.tap("Baca kebijakan privasi")
        assertEquals("io.github.mrramdn.sevendy.settings.PrivacyActivity", started().component?.className)
    }

    @Test
    fun `after ten seconds the form is offered as well`() {
        sheet.agree()
        sheet.app.send = { awaitCancellation() }
        sheet.share(Messages.TWO)
        assertFalse(sheet.sees("Tulis sendiri"))
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(11))
        assertTrue(sheet.sees("Tulis sendiri"))
        assertTrue(sheet.sees("Tutup"))
    }

    @Test
    fun `what was copied is read, but a password only after a look at it`() {
        val sent = mutableListOf<ReadRequest>()
        sheet.agree()
        sheet.app.send = { sent.add(it); awaitCancellation() }
        sheet.paste("hunter2")
        assertEquals("Cek dulu yang kamu salin", sheet.title)
        assertTrue(sent.isEmpty())
        sheet.tap("Tetap baca")
        waitUntil("it is being read") { sent.size == 1 }

        sheet.paste(Messages.TWO)
        waitUntil("the message is read at once") { sent.size == 2 }
    }

    @Test
    fun `a new message always opens a new sheet`() {
        openResult()
        val first = sheet.model
        sheet.finds(Messages.exam)
        sheet.share(Messages.WHICH_DAY)
        assertFalse(first === sheet.model)
        assertTrue(sheet.sees("Ujiannya Jumat atau Sabtu?"))
    }

    @Test
    fun `saving, taking it back and saving again`() {
        openResult()
        save()
        assertEquals(2, sheet.agenda().events.count { it.id > 0 })
        assertTrue(sheet.sees("Diingatkan pertama kali hari ini, 19.00."))
        sheet.tap("Urungkan")
        waitUntil("the result is back") { sheet.title == "Ada 2 jadwal" }
        assertEquals(0, sheet.agenda().events.count { it.id > 0 })
        save()
        sheet.tap("Selesai")
        sheet.waitForMovement()
        assertTrue(sheet.activity.isFinishing)
    }

    @Test
    fun `there is nothing to take back once something else was saved`() {
        openResult()
        save()
        Sample.save(sheet.app) { sheet.app.store.agenda().adding(form("Rapat"), Sample.now.toLocalDate()) }
        waitUntil("the button is gone") { !sheet.sees("Urungkan") }
        assertTrue(sheet.sees("Selesai"))
    }

    @Test
    fun `without notifications it says so and asks for them`() {
        shadowOf(sheet.app.getSystemService(NotificationManager::class.java)).setNotificationsEnabled(false)
        openResult()
        save()
        assertTrue(sheet.sees("Kamu belum akan diingatkan, karena notifikasi Sevendy mati."))
        sheet.tap("Nyalakan pengingat")
        assertEquals(
            listOf(POST_NOTIFICATIONS), shadowOf(sheet.activity).lastRequestedPermission.requestedPermissions.toList(),
        )
    }

    @Test
    @Config(sdk = [30])
    fun `an older phone has the settings for it`() {
        shadowOf(sheet.app.getSystemService(NotificationManager::class.java)).setNotificationsEnabled(false)
        openResult()
        save()
        sheet.tap("Nyalakan pengingat")
        assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, started().action)
    }

    private fun form(title: String) =
        EventForm(title = title, date = LocalDate.of(2027, 1, 6), start = LocalTime.of(15, 0))

    @Test
    fun `writing it yourself keeps the message, and what was typed`() {
        sheet.share(Messages.TWO)
        sheet.tap("Tulis sendiri")
        assertEquals(Messages.TWO, sheet.form().message)
        sheet.answerForm(form("Rapat"))
        waitUntil("it is saved") { sheet.title == "Tersimpan" }
        assertEquals(Messages.TWO, sheet.agenda().events.single().message)

        sheet.tap("Urungkan")
        waitUntil("the question is back") { sheet.sees("Setuju dan baca") }
        sheet.tap("Tulis sendiri")
        assertEquals("Rapat", sheet.form().form.title)
    }

    @Test
    fun `with classes in the timetable the form leads there as well`() {
        sheet.share(Messages.TWO)
        sheet.tap("Tulis sendiri")
        assertFalse("there is nothing to change yet", sheet.form().offersAgenda)

        sheet.fillTimetable()
        sheet.share(Messages.TWO)
        sheet.tap("Tulis sendiri")
        assertTrue(sheet.form().offersAgenda)
        sheet.answerForm(form("Rapat"), FormEnd.SHOW_AGENDA)
        assertEquals(MainActivity::class.java.name, started().component?.className)
        assertTrue(sheet.activity.isFinishing)
        assertTrue(sheet.agenda().events.none { it.id > 0 })
    }

    @Test
    fun `a text that is too long can be made shorter`() {
        val sent = mutableListOf<ReadRequest>()
        sheet.agree()
        sheet.app.send = { sent.add(it); awaitCancellation() }
        sheet.share("a".repeat(7_240))
        assertEquals("Pesannya terlalu panjang", sheet.title)
        val field = sheet.find<EditText>(R.id.sheet_shorten_text)
        assertTrue(sheet.sees("Isinya terlalu banyak untuk sekali baca. Hapus bagian yang tidak perlu di bawah ini."))
        sheet.tap("Masih kelebihan 1.240 karakter")
        assertTrue("it only goes to the field", field.isFocused && sent.isEmpty())
        field.setText(Messages.TWO)
        sheet.tap("Baca")
        waitUntil("it is being read") { sheet.title == "Membaca pesan" }
        assertEquals(ReadRequest.Text(Messages.TWO), sent.single())
    }

    @Test
    fun `an error can be reported and tried again`() {
        sheet.fails(Reason.BROKEN, requestId = "3F9A2C")
        sheet.share(Messages.TWO)
        sheet.tap("Kode P-RUSAK 3F9A2C")
        val copied = sheet.app.getSystemService(ClipboardManager::class.java).primaryClip
        assertEquals("P-RUSAK 3F9A2C", copied?.getItemAt(0)?.text)

        sheet.finds(Messages.report)
        sheet.tap("Coba lagi")
        waitUntil("there is an answer") { sheet.title == "Ada satu jadwal" }
    }

    @Test
    fun `a message that was saved leads to the agenda`() {
        openResult()
        save()
        sheet.share(Messages.TWO)
        assertEquals("Sudah ada di jadwalmu", sheet.title)
        assertEquals(2, sheet.blocks().size)
        sheet.tap("Lihat jadwal")
        val opened = started()
        assertEquals(MainActivity::class.java.name, opened.component?.className)
        assertFalse("there are two of them", opened.hasExtra(Notifications.EXTRA_EVENT_ID))
        assertTrue(sheet.activity.isFinishing)
    }

    /** Without internet, so nothing but the agenda can tell. */
    private fun shareAgain(text: String) {
        sheet.fails(Reason.OFFLINE)
        sheet.share(text)
        assertEquals("Sudah ada di jadwalmu", sheet.title)
    }

    @Test
    fun `a message that brought a weekly class is known, also when its weekday was corrected`() {
        sheet.finds(Messages.everyWeek)
        sheet.share(Messages.EVERY_WEEK)
        sheet.blocks().single().performClick()
        sheet.answerForm(sheet.form().form.copy(weekdays = setOf(DayOfWeek.WEDNESDAY)))
        save()
        shareAgain(Messages.EVERY_WEEK)
        assertTrue(sheet.sees("Rabu"))
        assertTrue(sheet.spoken().single().contains("Kalkulus"))

        // There is no entry of one day to show.
        sheet.tap("Lihat jadwal")
        assertFalse(started().hasExtra(Notifications.EXTRA_EVENT_ID))
    }

    @Test
    fun `a message that brought a whole timetable is known`() {
        sheet.finds(*Messages.timetable.toTypedArray())
        sheet.share(Messages.timetableText)
        save()
        shareAgain(Messages.timetableText)
        assertEquals(7, sheet.blocks().size)
    }

    @Test
    fun `a message that changed a class for good is known, and shows the class as it is now`() {
        sheet.fillTimetable()
        sheet.finds(Messages.fromNowOn)
        sheet.share(Messages.EXCEPT_NEXT_WEEK)
        save()
        shareAgain(Messages.EXCEPT_NEXT_WEEK)
        assertTrue(sheet.spoken().single().contains("10.00"))
    }

    @Test
    fun `a class that was written by hand from a message is known as well`() {
        sheet.share(Messages.EVERY_WEEK)
        sheet.tap("Tulis sendiri")
        val weekly = EventForm(
            kind = Kind.CLASS, title = "Kalkulus", start = LocalTime.of(10, 0), isWeekly = true,
            weekdays = setOf(DayOfWeek.TUESDAY),
        )
        sheet.answerForm(weekly)
        waitUntil("it is saved") { sheet.title == "Tersimpan" }
        shareAgain(Messages.EVERY_WEEK)
    }

    @Test
    fun `a message that brought one entry leads to its details`() {
        sheet.finds(Messages.report)
        sheet.share(Messages.TWO)
        save()
        sheet.share(Messages.TWO)
        assertEquals("Sudah ada di jadwalmu", sheet.title)
        sheet.tap("Lihat jadwal")
        val opened = started()
        assertEquals(MainActivity::class.java.name, opened.component?.className)
        val id = opened.getLongExtra(Notifications.EXTRA_EVENT_ID, 0)
        assertEquals(sheet.agenda().events.single().id, id)
        assertTrue(sheet.activity.isFinishing)
    }

    private fun readCaption() {
        assertTrue(sheet.sees("Gambar ini punya keterangan yang belum dibaca."))
        val sent = mutableListOf<ReadRequest>()
        sheet.app.send = { sent.add(it); awaitCancellation() }
        sheet.tap("Baca keterangannya")
        waitUntil("the caption is read") { sent.isNotEmpty() }
        assertEquals(ReadRequest.Text(Messages.TWO), sent.single())
        assertFalse(sheet.sees("Baca keterangannya"))
    }

    @Test
    fun `the caption of a picture can be read once the picture is saved`() {
        sheet.finds(Messages.report, inPicture = "Laporan praktikum Jarkom, Rabu 23.59")
        sheet.sharePicture(Messages.photo(), caption = Messages.TWO)
        assertFalse(sheet.sees("Baca keterangannya"))
        save()
        readCaption()
    }

    @Test
    fun `the caption can be read when the picture gave nothing or was not read`() {
        sheet.finds()
        sheet.sharePicture(Messages.photo(), caption = Messages.TWO)
        readCaption()
        sheet.fails(Reason.UNREADABLE)
        sheet.sharePicture(Messages.photo(), caption = Messages.TWO)
        readCaption()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE) // The real size of a picture is only known there.
    fun `the caption of a picture that is too long or cannot be opened is not lost`() {
        sheet.agree()
        val pictures = mapOf(
            Messages.longPicture() to "Gambarnya terlalu panjang",
            "no picture".toByteArray() to "Gambarnya tidak bisa dibuka",
        )
        for ((picture, title) in pictures) {
            sheet.sharePicture(picture)
            assertEquals(title, sheet.title)
            assertFalse(sheet.sees("Baca keterangannya"))
            sheet.sharePicture(picture, caption = Messages.TWO)
            assertEquals(title, sheet.title)
            assertTrue(sheet.sees("Pilih foto"))
            readCaption()
        }
    }

    @Test
    fun `a picture can be enlarged with a button and with a tap on it`() {
        sheet.finds(Messages.exam, inPicture = Messages.WHICH_DAY)
        sheet.sharePicture(Messages.photo())
        sheet.tap("Perbesar gambar")
        assertTrue(sheet.sees("Perkecil gambar"))
        sheet.find<View>(R.id.sheet_message_picture).performClick()
        assertTrue(sheet.sees("Perbesar gambar"))
    }

    @Test
    fun `the example only shows`() {
        sheet.open(SheetActivity.example(sheet.app))
        assertTrue(sheet.sees("Contoh. Tidak dikirim dan tidak disimpan."))
        assertTrue(sheet.blocks().none { it.isClickable })
        assertFalse(sheet.sees("Ketuk jadwalnya kalau ada yang perlu diubah."))
        assertNull(shadowOf(sheet.activity).nextStartedActivity)
        sheet.tap("Tutup")
        sheet.waitForMovement()
        assertTrue(sheet.activity.isFinishing)
        assertTrue(sheet.agenda().events.isEmpty())
    }
}
