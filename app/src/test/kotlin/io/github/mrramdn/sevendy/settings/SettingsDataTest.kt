package io.github.mrramdn.sevendy.settings

import android.app.Activity
import android.content.DialogInterface
import android.content.Intent
import android.view.View
import io.github.mrramdn.sevendy.NO_APP
import io.github.mrramdn.sevendy.Pictures
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.Sample
import io.github.mrramdn.sevendy.core.Backup
import io.github.mrramdn.sevendy.core.Event
import io.github.mrramdn.sevendy.core.Note
import io.github.mrramdn.sevendy.core.Timetable
import io.github.mrramdn.sevendy.setFull
import io.github.mrramdn.sevendy.waitUntil
import io.github.mrramdn.sevendy.withoutRoom
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

/** Saving, restoring and deleting everything. */
class SettingsDataTest : SettingsTest() {

    @Test
    fun `a backup is written to the file that was picked`() {
        Sample.fill(app)
        val written = ByteArrayOutputStream()
        shadowOf(app.contentResolver).registerOutputStream(file, written)
        val screen = open()

        screen.tap(R.id.settings_backup)
        val asked = shadowOf(screen).peekNextStartedActivityForResult().intent
        assertEquals("sevendy-2027-01-04.json", asked.getStringExtra(Intent.EXTRA_TITLE))
        screen.pick()

        screen.waitFor("Cadangan tersimpan")
        assertEquals(runBlocking { app.store.backup() }, Backup.parse(written.toString()))
    }

    @Test
    fun `a backup replaces everything, and that can be undone`() {
        Sample.fill(app)
        fileContains(runBlocking { app.store.backup() }.toJson())
        val sample = agenda()
        runBlocking { app.store.clear() }
        val screen = open()

        screen.tap(R.id.settings_restore)
        screen.pick()
        waitUntil("the question is there") { ShadowDialog.getLatestDialog()?.isShowing == true }
        assertEquals(
            "Berisi 7 kelas mingguan dan 8 jadwal. Jadwal dan catatan yang ada sekarang diganti.", dialog().message(),
        )
        Pictures.save(screen, "settings-restore-light")
        assertTrue(agenda().isEmpty)

        tapOnDialog(DialogInterface.BUTTON_POSITIVE)
        screen.waitFor("Cadangan dipulihkan")
        assertEquals(sample, agenda())
        Pictures.save(screen, "settings-restored-light")

        screen.findViewById<View>(com.google.android.material.R.id.snackbar_action).performClick()
        waitUntil("it is empty again") { agenda().isEmpty }
    }

    @Test
    fun `a backup says how many notes are in it, also when there is nothing else`() {
        fun question(): String {
            fileContains(runBlocking { app.store.backup() }.toJson())
            val screen = open()
            screen.tap(R.id.settings_restore)
            screen.pick()
            waitUntil("the question is there") { ShadowDialog.getLatestDialog()?.isShowing == true }
            return dialog().message().also { tapOnDialog(DialogInterface.BUTTON_NEGATIVE) }
        }
        runBlocking { app.store.save(Note(text = "Beli map", date = Sample.now.toLocalDate())) }
        assertEquals("Berisi 1 catatan. Jadwal dan catatan yang ada sekarang diganti.", question())
        Sample.fill(app)
        assertEquals(
            "Berisi 7 kelas mingguan, 8 jadwal, dan 1 catatan. Jadwal dan catatan yang ada sekarang diganti.",
            question(),
        )
    }

    private fun beginWithRestore() =
        Robolectric.buildActivity(SettingsActivity::class.java, SettingsActivity.restore(app)).setup()

    @Test
    fun `from the start screen the file picker opens at once, and the question comes here`() {
        Sample.fill(app)
        fileContains(runBlocking { app.store.backup() }.toJson())
        val sample = agenda()
        runBlocking { app.store.clear() }

        val screen = beginWithRestore().get()
        assertEquals(
            Intent.ACTION_OPEN_DOCUMENT, shadowOf(screen).peekNextStartedActivityForResult().intent.action,
        )
        screen.pick()
        waitUntil("the question is there") { ShadowDialog.getLatestDialog()?.isShowing == true }
        tapOnDialog(DialogInterface.BUTTON_POSITIVE)
        screen.waitFor("Cadangan dipulihkan")
        assertEquals(sample, agenda())
    }

    @Test
    fun `the file picker does not come back after turning the phone`() {
        val controller = beginWithRestore()
        assertNotNull(shadowOf(controller.get()).nextStartedActivityForResult)
        val turned = controller.recreate().get()
        assertNull(shadowOf(turned).nextStartedActivityForResult)
    }

    @Test
    fun `whoever closes the file picker is in the settings, and can still pick a file there`() {
        val screen = beginWithRestore().get()
        val question = shadowOf(screen).nextStartedActivityForResult
        shadowOf(screen).receiveResult(question.intent, Activity.RESULT_CANCELED, null)
        assertFalse(screen.isFinishing)
        assertNull(ShadowDialog.getLatestDialog())

        screen.tap(R.id.settings_restore)
        assertNotNull(shadowOf(screen).nextStartedActivityForResult)
    }

    @Test
    fun `without a file picker the settings say so at once`() {
        shadowOf(app).checkActivities(true)
        beginWithRestore().get().waitFor(NO_APP)
    }

    @Test
    fun `the settings themselves open no file picker`() {
        assertNull(shadowOf(open()).nextStartedActivityForResult)
    }

    @Test
    fun `a file that is no backup changes nothing`() {
        fileContains("""{"nama": "Rina"}""")
        val screen = open()
        screen.tap(R.id.settings_restore)
        screen.pick()
        screen.waitFor("File ini bukan cadangan Sevendy.")
    }

    @Test
    fun `a broken backup changes nothing`() {
        Sample.fill(app)
        val sample = agenda()
        val backup = runBlocking { app.store.backup() }
        // Every entry twice, with the same number.
        fileContains(backup.copy(events = backup.events + backup.events).toJson())
        val screen = open()
        screen.tap(R.id.settings_restore)
        screen.pick()
        screen.waitFor("File ini bukan cadangan Sevendy.")
        assertEquals(sample, agenda())
    }

    @Test
    fun `a good backup on a phone without free space is not called a wrong file`() {
        Sample.fill(app)
        val sample = agenda()
        val large = Event(title = "Pameran", date = Sample.now.toLocalDate(), note = "Bawa karya. ".repeat(20_000))
        fileContains(Backup(Backup.VERSION, listOf(large.copy(id = 1)), Timetable(), emptyMap()).toJson())
        val screen = open()
        app.setFull(true)
        screen.tap(R.id.settings_restore)
        screen.pick()
        waitUntil("the question is there") { ShadowDialog.getLatestDialog()?.isShowing == true }
        tapOnDialog(DialogInterface.BUTTON_POSITIVE)
        screen.waitFor("Cadangan belum dipulihkan. Ruang penyimpanan ponselmu penuh.")
        assertEquals(sample, agenda())
    }

    @Test
    fun `everything is deleted after a question`() {
        Sample.fill(app)
        giveEverything()
        val screen = open()
        screen.scrollDown()
        screen.tap(R.id.settings_forget)
        Pictures.save(screen, "settings-forget-light")
        assertFalse(agenda().isEmpty)

        tapOnDialog(DialogInterface.BUTTON_POSITIVE)
        screen.waitFor("Semua data dihapus")
        assertTrue(agenda().isEmpty)
        assertNull(app.choices.campus)
        assertNull(app.consent.givenOn)
        assertFalse(screen.row(R.id.settings_reading).isOn)
    }

    @Test
    fun `when nothing can be written everything stays, and it says so`() {
        Sample.fill(app)
        giveEverything()
        val screen = open()
        app.withoutRoom {
            screen.tap(R.id.settings_forget)
            tapOnDialog(DialogInterface.BUTTON_POSITIVE)
            screen.waitFor("Belum ada yang dihapus. Ruang penyimpanan ponselmu penuh.")
        }
        assertFalse(agenda().isEmpty)
        assertEquals("Binus Anggrek", app.choices.campus?.name)
        assertEquals(LocalDate.of(2027, 1, 4), app.consent.givenOn)
    }

    @Test
    @Config(qualifiers = "+night")
    fun `the question in the dark`() {
        val screen = open()
        screen.tap(R.id.settings_forget)
        Pictures.save(screen, "settings-forget-dark")
    }

    @Test
    fun `the question with large text`() {
        RuntimeEnvironment.setFontScale(2f)
        val screen = open()
        screen.tap(R.id.settings_forget)
        Pictures.save(screen, "settings-forget-large")
    }

    @Test
    fun `a backup can still be made before everything is deleted`() {
        val screen = open()
        screen.tap(R.id.settings_forget)
        tapOnDialog(DialogInterface.BUTTON_NEUTRAL)
        waitUntil("the file picker is open") { shadowOf(screen).peekNextStartedActivityForResult() != null }
        val asked = shadowOf(screen).peekNextStartedActivityForResult().intent
        assertEquals(Intent.ACTION_CREATE_DOCUMENT, asked.action)
    }

    @Test
    fun `a backup that cannot be written says so`() {
        val full = object : OutputStream() {
            override fun write(byte: Int) = throw IOException("no space left")
        }
        shadowOf(app.contentResolver).registerOutputStream(file, full)
        val screen = open()
        screen.tap(R.id.settings_backup)
        screen.pick()
        screen.waitFor("Cadangan belum tersimpan. Coba simpan di tempat lain.")
    }

    @Test
    fun `a file that cannot be opened says so`() {
        shadowOf(app.contentResolver).registerInputStreamSupplier(file) { throw SecurityException("not yours") }
        val screen = open()
        screen.tap(R.id.settings_restore)
        screen.pick()
        screen.waitFor("File itu tidak bisa dibuka. Pilih lagi, atau salin dulu ke ponsel ini.")
    }

    @Test
    fun `the question about a backup survives turning the phone`() {
        Sample.fill(app)
        fileContains(runBlocking { app.store.backup() }.toJson())
        val sample = agenda()
        runBlocking { app.store.clear() }
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        controller.get().tap(R.id.settings_restore)
        controller.get().pick()
        waitUntil("the question is there") { ShadowDialog.getLatestDialog()?.isShowing == true }

        controller.recreate()
        tapOnDialog(DialogInterface.BUTTON_POSITIVE)
        controller.get().waitFor("Cadangan dipulihkan")
        assertEquals(sample, agenda())
    }
}
