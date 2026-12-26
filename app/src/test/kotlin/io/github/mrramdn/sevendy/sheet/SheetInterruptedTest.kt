package io.github.mrramdn.sevendy.sheet

import android.Manifest.permission.POST_NOTIFICATIONS
import android.app.Activity
import android.app.NotificationManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager.PERMISSION_DENIED
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.net.Uri
import android.provider.Settings
import android.view.View
import androidx.core.os.bundleOf
import androidx.core.widget.NestedScrollView
import io.github.mrramdn.sevendy.NO_APP
import io.github.mrramdn.sevendy.Pictures
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.Sample
import io.github.mrramdn.sevendy.core.Changed
import io.github.mrramdn.sevendy.core.Changes
import io.github.mrramdn.sevendy.core.Event
import io.github.mrramdn.sevendy.core.EventForm
import io.github.mrramdn.sevendy.form.FormContract
import io.github.mrramdn.sevendy.form.FormEnd
import io.github.mrramdn.sevendy.form.answer
import io.github.mrramdn.sevendy.intake.Shared
import io.github.mrramdn.sevendy.net.Reason
import io.github.mrramdn.sevendy.setFull
import io.github.mrramdn.sevendy.waitForLine
import io.github.mrramdn.sevendy.waitUntil
import java.io.ByteArrayInputStream
import java.time.LocalDate
import java.util.concurrent.CountDownLatch
import kotlinx.coroutines.awaitCancellation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val FULL =
    "Belum tersimpan. Ruang penyimpanan ponselmu penuh, jadi kosongkan sedikit lalu coba lagi."
private const val FULL_AT_UNDO =
    "Belum diurungkan. Ruang penyimpanan ponselmu penuh, jadi kosongkan sedikit lalu coba lagi."

/** What can come in between: a double tap, the end of the app in the background, a permission that is refused. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "in-rID-w390dp-h848dp-xhdpi")
class SheetInterruptedTest {

    private val sheet = SheetOnScreen()
    private val notifications = sheet.app.getSystemService(NotificationManager::class.java)

    private fun copy(text: String) =
        sheet.app.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("", text))

    private fun openResult() {
        sheet.fillTimetable()
        sheet.finds(Messages.replacement, Messages.report)
        sheet.share(Messages.TWO)
    }

    private fun save() {
        sheet.tapMain()
        waitUntil("it is saved") { sheet.title == "Tersimpan" }
    }

    /** Otherwise a form that is half filled in cannot be found again after a look at another app. */
    @Test
    fun `a shared message stands in the list of recent apps until its sheet is closed`() {
        for (name in listOf("SheetActivity", "ShareTarget")) {
            val component = ComponentName(sheet.app, "io.github.mrramdn.sevendy.sheet.$name")
            val flags = sheet.app.packageManager.getActivityInfo(component, 0).flags
            assertEquals(name, 0, flags and ActivityInfo.FLAG_EXCLUDE_FROM_RECENTS)
            assertNotEquals(name, 0, flags and ActivityInfo.FLAG_AUTO_REMOVE_FROM_RECENTS)
        }
    }

    @Test
    fun `a pasted message is still there after the app was ended`() {
        sheet.paste(Messages.TWO)
        copy("something else")
        sheet.endAndReturn()
        assertTrue(sheet.sees("Setuju dan baca"))
        assertEquals(Messages.TWO, (sheet.model.message as Message.Text).text)
    }

    @Test
    fun `a password is not sent after the app was ended`() {
        sheet.agree()
        sheet.app.send = { error("Nobody said that it can be sent") }
        sheet.paste("hunter2")
        sheet.endAndReturn()
        assertEquals("Cek dulu yang kamu salin", sheet.title)
    }

    @Test
    fun `when nothing was copied it still says so after the app was ended`() {
        sheet.paste(null)
        sheet.endAndReturn()
        assertEquals("Belum ada pesan", sheet.title)
    }

    @Test
    fun `when a picture was copied it still says so after the app was ended, and after undo`() {
        val picture = ClipData("", arrayOf("image/png"), ClipData.Item(Uri.parse("content://chat/copied")))
        sheet.app.getSystemService(ClipboardManager::class.java).setPrimaryClip(picture)
        sheet.paste(null)
        val title = sheet.title
        assertNotEquals("Belum ada pesan", title)
        sheet.endAndReturn()
        assertEquals(title, sheet.title)

        writeAndEnd()
        sheet.tap("Urungkan")
        waitUntil("it is undone") { sheet.title != "Tersimpan" }
        assertEquals(title, sheet.title)
    }

    @Test
    fun `what was written in the form is saved, also when the app was ended behind it`() {
        sheet.paste(Messages.TWO)
        sheet.tap("Tulis sendiri")
        val form = shadowOf(sheet.activity).nextStartedActivityForResult
        sheet.endAndReturn()
        // The form that was open belongs to the sheet that is back.
        sheet.tap("Tulis sendiri")
        assertEquals(form.requestCode, shadowOf(sheet.activity).peekNextStartedActivityForResult().requestCode)
        sheet.answerForm(EventForm(title = "Rapat", date = LocalDate.of(2027, 1, 6)))
        waitUntil("it is saved") { sheet.title == "Tersimpan" }
        assertEquals(Messages.TWO, sheet.agenda().events.single().message)
        sheet.tap("Urungkan")
        waitUntil("the question is back") { sheet.sees("Setuju dan baca") }
    }

    @Test
    fun `a double tap on the save button leaves the sheet open`() {
        openResult()
        save()
        // "Selesai" stands now where "Simpan 2 jadwal" was.
        sheet.find<View>(R.id.sheet_main).performClick()
        sheet.waitForMovement()
        assertFalse(sheet.activity.isFinishing)
        assertTrue(sheet.sees("Urungkan"))
    }

    @Test
    fun `a double tap on a block opens one form`() {
        openResult()
        repeat(2) { sheet.blocks().first().performClick() }
        assertNotNull(shadowOf(sheet.activity).nextStartedActivityForResult)
        assertNull(shadowOf(sheet.activity).nextStartedActivityForResult)

        sheet.controller.pause().resume()
        sheet.blocks().last().performClick()
        assertNotNull(shadowOf(sheet.activity).nextStartedActivityForResult)
    }

    @Test
    fun `a very long text is cut, so that the phone can keep it`() {
        sheet.agree()
        sheet.share("Rapat besok. ".repeat(30_000))
        assertEquals("Pesannya terlalu panjang", sheet.title)
        assertEquals(50_000, (sheet.model.message as Message.Text).text.length)
    }

    @Test
    @Config(qualifiers = "w360dp-h500dp-xhdpi")
    fun `news at the top is scrolled into sight, but an answer moves nothing`() {
        openResult()
        val scroll = sheet.find<NestedScrollView>(R.id.sheet_scroll)
        scroll.scrollTo(0, 50)
        sheet.model.decide { include(1, false) }
        sheet.settle()
        assertEquals(50, scroll.scrollY)

        // Moves the class of Friday, and that one changes elsewhere in the meantime.
        sheet.finds(Messages.moved)
        sheet.share(Messages.MOVES)
        val friday = sheet.agenda().events.first { it.title == "Pemweb" }
        Sample.save(sheet.app) { Changes(changed = listOf(Changed(friday, friday.copy(place = "Ruang 101")))) }
        val second = sheet.find<NestedScrollView>(R.id.sheet_scroll)
        second.scrollTo(0, 50)
        assertEquals(50, second.scrollY)
        sheet.tapMain()
        waitUntil("it says so") { sheet.sees("Ada jadwal yang berubah barusan. Cek lagi sebelum disimpan.") }
        assertEquals(0, second.scrollY)
    }

    @Test
    fun `a room that is changed elsewhere stays when only the note was typed here`() {
        sheet.fillTimetable()
        sheet.finds(Messages.moved)
        sheet.share(Messages.MOVES)
        sheet.blocks().last().performClick()
        val friday = sheet.agenda().events.first { it.title == "Pemweb" }
        Sample.save(sheet.app) { Changes(changed = listOf(Changed(friday, friday.copy(place = "Ruang 101")))) }
        sheet.answerForm(sheet.form().form.copy(note = "bawa kartu"))
        sheet.tapMain()
        waitUntil("it says so") { sheet.sees("Ada jadwal yang berubah barusan. Cek lagi sebelum disimpan.") }
        save()
        val saved = sheet.agenda().events.first { it.id == friday.id }
        assertEquals("Ruang 101" to "bawa kartu", saved.place to saved.note)
    }

    /** The class of Friday changes elsewhere while the sheet says that it moves. */
    private fun openOutdated() {
        sheet.fillTimetable()
        sheet.finds(Messages.moved)
        sheet.share(Messages.MOVES)
        val friday = sheet.agenda().events.first { it.title == "Pemweb" }
        Sample.save(sheet.app) { Changes(changed = listOf(Changed(friday, friday.copy(place = "Ruang 101")))) }
        sheet.tapMain()
        waitUntil("it says so") { sheet.sees("Ada jadwal yang berubah barusan. Cek lagi sebelum disimpan.") }
    }

    @Test
    fun `a double tap on the save button does not save past the line that something changed`() {
        openOutdated()
        sheet.find<View>(R.id.sheet_main).performClick()
        // While it saves nothing can be decided, so this shows that it does not.
        sheet.model.decide { include(0, false) }
        assertTrue((sheet.state as SheetState.Result).sheet.rows.none { it.isIncluded })
        sheet.model.decide { include(0, true) }
        sheet.settle()
        save()
        assertTrue(sheet.agenda().events.any { it.movedFrom != null })
    }

    private val pickers get() =
        checkNotNull(sheet.activity.supportFragmentManager.findFragmentByTag(SheetFragment.TAG)).childFragmentManager

    /** After the app was ended the message is read again, and this time there is only one thing in it. */
    private fun readAgainWithLess() {
        // The last answer was only in memory.
        sheet.app.withdrawConsent()
        sheet.finds(Messages.replacement)
        sheet.endAndReturn()
        waitUntil("it is read again") { sheet.state is SheetState.Result }
        assertEquals("Ada satu jadwal", sheet.title)
    }

    @Test
    fun `a calendar is not there any more when the app was ended behind it`() {
        sheet.fillTimetable()
        sheet.finds(Messages.replacement, Messages.exam)
        sheet.share(Messages.WHICH_DAY)
        // The first one is for the day of sending.
        sheet.saying("Tanggal lain").last().performClick()
        waitUntil("the calendar is there") { pickers.findFragmentByTag("day 1")?.view != null }
        readAgainWithLess()
        assertNull(pickers.findFragmentByTag("day 1"))
        assertEquals("Ada satu jadwal", sheet.title)
    }

    @Test
    fun `a list of entries is not there any more when the app was ended behind it`() {
        sheet.fillTimetable()
        sheet.finds(Messages.replacement, Messages.cancelled)
        sheet.share(Messages.CANCELLED)
        sheet.blocks().last().performClick()
        sheet.tapInMenu("Pilih jadwal lain")
        waitUntil("the list is there") { pickers.findFragmentByTag(EntryPicker.RESULT) != null }
        readAgainWithLess()
        assertNull(pickers.findFragmentByTag(EntryPicker.RESULT))
    }

    @Test
    fun `a pick for something that is not on the sheet does nothing`() {
        sheet.finds(Messages.replacement)
        sheet.share(Messages.TWO)
        val before = sheet.state
        pickers.setFragmentResult(EntryPicker.RESULT, bundleOf(EntryPicker.ITEM to 1, EntryPicker.PICKED to 7L))
        sheet.settle()
        assertEquals(before.toString(), sheet.state.toString())
    }

    @Test
    fun `turning the phone keeps the calendar, and it still answers`() {
        sheet.fillTimetable()
        sheet.finds(Messages.exam)
        sheet.share(Messages.WHICH_DAY)
        sheet.tap("Tanggal lain")
        waitUntil("the calendar is there") { pickers.findFragmentByTag("day 0")?.view != null }
        sheet.controller.recreate()
        sheet.settle()
        sheet.confirmPicker("day 0", com.google.android.material.R.id.confirm_button)
        waitUntil("the day is taken") { sheet.sees("Simpan jadwal") }
    }

    /** Longer than what is still free in the file of the agenda. */
    private val long = Messages.TWO + " Terima kasih.".repeat(350)

    @Test
    fun `on a phone without free space it says so, and saves once there is room`() {
        sheet.fillTimetable()
        sheet.finds(Messages.replacement, Messages.report)
        sheet.share(long)
        sheet.model.decide { include(1, false) }
        sheet.settle()
        sheet.app.store.setFull(true)
        sheet.tapMain()
        waitUntil("it says so") { sheet.sees(FULL) }
        assertEquals("Ada satu jadwal", sheet.title)
        assertTrue(sheet.agenda().events.none { it.id > 0 })

        sheet.app.store.setFull(false)
        save()
        assertFalse(sheet.sees(FULL))
        assertEquals(1, sheet.agenda().events.count { it.id > 0 })
    }

    @Test
    fun `on a phone without free space what was written by hand is not lost`() {
        sheet.share(long)
        sheet.tap("Tulis sendiri")
        sheet.app.store.setFull(true)
        sheet.answerForm(EventForm(title = "Rapat", date = LocalDate.of(2027, 1, 6)))
        waitUntil("it says so") { sheet.sees(FULL) }
        assertTrue(sheet.sees("Setuju dan baca"))

        sheet.app.store.setFull(false)
        sheet.tap("Tulis sendiri")
        assertEquals("Rapat", sheet.form().form.title)
        sheet.answerForm(sheet.form().form)
        waitUntil("it is saved") { sheet.title == "Tersimpan" }
        assertEquals("Rapat", sheet.agenda().events.single().title)
    }

    /** The file becomes smaller when a long message goes, so that taking this back needs room again. */
    @Test
    fun `on a phone without free space undo says so, and works once there is room`() {
        sheet.fillTimetable()
        val friday = sheet.agenda().events.filter { it.title == "Pemweb" }[2]
        val later = Changed(friday, friday.copy(place = "Ruang 101", message = long.repeat(10)))
        Sample.save(sheet.app) { Changes(changed = listOf(later)) }
        sheet.finds(Messages.moved)
        sheet.share(Messages.MOVES)
        sheet.tap("Seterusnya")
        waitUntil("it is for good") { sheet.sees("Ubah kelas") }
        save()
        val saved = sheet.agenda().timetable

        sheet.app.store.setFull(true)
        sheet.tap("Urungkan")
        waitUntil("it says so") { sheet.sees(FULL_AT_UNDO) }
        assertEquals("Tersimpan", sheet.title)
        assertEquals(saved, sheet.agenda().timetable)

        sheet.app.store.setFull(false)
        sheet.tap("Urungkan")
        waitUntil("the result is back") { sheet.title == "Satu kelas mingguan berubah" }
        assertFalse(sheet.sees(FULL_AT_UNDO))
        assertEquals("Ruang 101", sheet.agenda().events.single { it.id == friday.id }.place)
    }

    private fun askForPermission() {
        shadowOf(notifications).setNotificationsEnabled(false)
        openResult()
        save()
        sheet.tap("Nyalakan pengingat")
    }

    private fun answer(result: Int) {
        val asked = shadowOf(sheet.activity).lastRequestedPermission
        sheet.activity.onRequestPermissionsResult(
            asked.requestCode, arrayOf(POST_NOTIFICATIONS), intArrayOf(result),
        )
        sheet.settle()
    }

    @Test
    fun `with the permission it says when the first reminder comes`() {
        askForPermission()
        shadowOf(notifications).setNotificationsEnabled(true)
        answer(PERMISSION_GRANTED)
        assertTrue(sheet.sees("Diingatkan pertama kali hari ini, 19.00."))
        assertFalse(sheet.sees("Nyalakan pengingat"))
    }

    @Test
    fun `a double tap on the reminders opens the settings of the phone once`() {
        val evening = notifications.getNotificationChannel("evening")
        evening.importance = NotificationManager.IMPORTANCE_NONE
        notifications.createNotificationChannel(evening)
        openResult()
        save()
        repeat(2) { sheet.saying("Nyalakan pengingat").first().performClick() }
        assertEquals(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS, shadowOf(sheet.activity).nextStartedActivity.action)
        assertNull(shadowOf(sheet.activity).nextStartedActivity)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `on a phone without the page of the reminders it says so, and the sheet stays`() {
        val evening = notifications.getNotificationChannel("evening")
        evening.importance = NotificationManager.IMPORTANCE_NONE
        notifications.createNotificationChannel(evening)
        openResult()
        save()
        shadowOf(sheet.app).checkActivities(true)
        sheet.tap("Nyalakan pengingat")
        waitForLine(sheet.root, NO_APP)
        Pictures.save(sheet.activity, "sheet-no-page-light")
        assertTrue(sheet.sees("Urungkan"))

        shadowOf(sheet.app).checkActivities(false)
        sheet.tap("Nyalakan pengingat")
        assertEquals(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS, shadowOf(sheet.activity).nextStartedActivity.action)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w320dp-h640dp-xhdpi")
    fun `on a small phone with the largest text the whole line can be read`() {
        RuntimeEnvironment.setFontScale(2f)
        sheet.paste(null)
        shadowOf(sheet.app).checkActivities(true)
        sheet.tap("Pilih foto")
        waitForLine(sheet.root, NO_APP)
        Pictures.save(sheet.activity, "sheet-no-page-large-small")
    }

    @Test
    fun `on a phone without a picker for photos it says so, and the button still works`() {
        sheet.paste(null)
        shadowOf(sheet.app).checkActivities(true)
        sheet.tap("Pilih foto")
        waitForLine(sheet.root, NO_APP)

        shadowOf(sheet.app).checkActivities(false)
        sheet.tap("Pilih foto")
        assertNotNull(shadowOf(sheet.activity).nextStartedActivityForResult)
    }

    @Test
    fun `when the phone does not ask any more, its settings open`() {
        askForPermission()
        answer(PERMISSION_DENIED)
        assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, shadowOf(sheet.activity).nextStartedActivity.action)
    }

    @Test
    fun `one kind of reminder that is off is not called all of them`() {
        val evening = notifications.getNotificationChannel("evening")
        evening.importance = NotificationManager.IMPORTANCE_NONE
        notifications.createNotificationChannel(evening)
        openResult()
        save()
        assertTrue(sheet.sees(sheet.app.getString(R.string.one_kind_off)))
        assertTrue(sheet.sees("Nyalakan pengingat"))
    }

    @Test
    fun `a photo that was picked opens in a new sheet`() {
        sheet.paste(null)
        sheet.tap("Pilih foto")
        val gallery = shadowOf(sheet.activity).nextStartedActivityForResult
        val photo = Uri.parse("content://photos/1")
        shadowOf(sheet.activity).receiveResult(gallery.intent, Activity.RESULT_OK, Intent().setData(photo))
        val next = shadowOf(sheet.activity).nextStartedActivity
        assertEquals(SheetActivity::class.java.name, next.component?.className)
        @Suppress("DEPRECATION")
        assertEquals(photo, next.getParcelableExtra(Intent.EXTRA_STREAM))
        assertTrue(sheet.activity.isFinishing)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE) // The real size of a picture is only known there.
    fun `the text that came with a picture goes along with the one that is picked instead`() {
        sheet.agree()
        sheet.sharePicture(Messages.longPicture(), caption = Messages.TWO)
        sheet.tap("Pilih foto")
        val gallery = shadowOf(sheet.activity).nextStartedActivityForResult
        val photo = Uri.parse("content://photos/1")
        shadowOf(sheet.activity).receiveResult(gallery.intent, Activity.RESULT_OK, Intent().setData(photo))
        val next = shadowOf(sheet.activity).nextStartedActivity
        assertEquals(Shared.Image(photo, Messages.TWO), Shared.from(next))
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `the text that came with a picture is still there when the app was ended behind the photos`() {
        sheet.agree()
        sheet.sharePicture(Messages.longPicture(), caption = Messages.TWO)
        sheet.tap("Pilih foto")
        val photo = Uri.parse("content://photos/1")
        sheet.endBehind { Intent().setData(photo) }
        val next = shadowOf(sheet.activity).nextStartedActivity
        assertEquals(Shared.Image(photo, Messages.TWO), Shared.from(next))
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `what was written for a picture stays when the app was ended behind the form`() {
        sheet.fails(Reason.OFFLINE)
        sheet.sharePicture(Messages.photo(), caption = Messages.TWO)
        sheet.tap("Tulis sendiri")
        sheet.app.send = { error("Nobody asked for this") }
        val form = EventForm(title = "Rapat", date = LocalDate.of(2027, 1, 6))
        sheet.endBehind { FormContract.resultOf(FormContract.requestOf(it).answer(form, FormEnd.SAVE)) }
        waitUntil("the picture is here again") { sheet.model.message != null && sheet.title == "Tersimpan" }
        assertTrue(sheet.sees("Baca keterangannya"))

        sheet.fails(Reason.OFFLINE)
        sheet.tap("Urungkan")
        waitUntil("the picture is read") { sheet.title == "Tidak tersambung" }
        assertEquals(emptyList<Event>(), sheet.agenda().events)
    }

    /** Saves an entry in the form, while Android ends the app behind it. */
    private fun writeAndEnd() {
        sheet.tap("Tulis sendiri")
        val form = EventForm(title = "Rapat", date = LocalDate.of(2027, 1, 6))
        sheet.endBehind { FormContract.resultOf(FormContract.requestOf(it).answer(form, FormEnd.SAVE)) }
        waitUntil("it is saved") { sheet.title == "Tersimpan" }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `after undo it still says what was wrong with the picture, also when the app was ended`() {
        for ((picture, title) in listOf(
            Messages.longPicture() to "Gambarnya terlalu panjang",
            byteArrayOf(1, 2, 3) to "Gambarnya tidak bisa dibuka",
        )) {
            sheet.sharePicture(picture)
            assertEquals(title, sheet.title)
            writeAndEnd()
            sheet.tap("Urungkan")
            waitUntil("it is undone") { sheet.title != "Tersimpan" }
            assertEquals(title, sheet.title)
        }
    }

    /** A picture from the cloud takes a while. [isTurned]: the phone, while the picture is still on its way. */
    private fun undoBeforeThePicture(isTurned: Boolean) {
        sheet.fails(Reason.OFFLINE)
        sheet.sharePicture(Messages.photo())
        val isHere = CountDownLatch(1)
        shadowOf(sheet.app.contentResolver).registerInputStreamSupplier(Uri.parse("content://chat/picture")) {
            isHere.await()
            ByteArrayInputStream(Messages.photo())
        }
        writeAndEnd()
        if (isTurned) sheet.controller.recreate()
        // Not with tap, which waits for more than "Membuka".
        waitUntil("it can be undone") { sheet.sees("Urungkan") }
        sheet.waitForNextTap()
        sheet.saying("Urungkan").first().performClick()
        waitUntil("it is undone") { sheet.agenda().events.isEmpty() && sheet.title != "Tersimpan" }
        assertEquals(sheet.app.getString(R.string.sheet_opening), sheet.title)

        isHere.countDown()
        waitUntil("the picture is read") { sheet.title == "Tidak tersambung" }
        assertTrue(sheet.model.message is Message.Picture)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `a picture that is still loading comes after undo`() = undoBeforeThePicture(isTurned = false)

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `a picture that is still loading comes after undo, also when the phone was turned`() =
        undoBeforeThePicture(isTurned = true)

    @Test
    fun `turning the phone keeps the message while it is still being read`() {
        var sent = 0
        sheet.agree()
        sheet.app.send = { sent++; awaitCancellation() }
        sheet.share(Messages.TWO)
        waitUntil("it is being read") { sheet.title == "Membaca pesan" }
        sheet.controller.recreate()
        sheet.settle()
        assertEquals("Membaca pesan", sheet.title)
        assertEquals(1, sent)
    }

    @Test
    fun `trying again twice asks the server once`() {
        sheet.fails(Reason.OFFLINE)
        sheet.share(Messages.TWO)
        var sent = 0
        sheet.app.send = { sent++; awaitCancellation() }
        sheet.tap("Coba lagi")
        sheet.find<View>(R.id.sheet_main).performClick()
        sheet.waitForMovement()
        assertFalse(sheet.activity.isFinishing)
        assertEquals(1, sent)
    }
}
