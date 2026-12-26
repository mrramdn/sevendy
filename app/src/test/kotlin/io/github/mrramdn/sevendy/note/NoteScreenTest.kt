package io.github.mrramdn.sevendy.note

import android.content.Intent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import androidx.appcompat.app.AlertDialog
import io.github.mrramdn.sevendy.Pictures
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.Sample
import io.github.mrramdn.sevendy.core.Note
import io.github.mrramdn.sevendy.setFull
import io.github.mrramdn.sevendy.sheet.SheetActivity
import io.github.mrramdn.sevendy.waitUntil
import java.time.LocalDate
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowToast

/** One note: that nothing typed is lost, and that it is never there twice. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "in-rID-w390dp-h848dp-xhdpi")
class NoteScreenTest {

    private val page = NoteOnScreen()
    private val today: LocalDate = Sample.midterm.toLocalDate()
    private val lecture = NoteRequest(course = "Statistika", date = today)
    private val old get() = page.notes.first { it.title == "Bab 4: uji hipotesis" }

    @Before
    fun fill() = Sample.fillMidterm(page.app)

    /** The notes that were not there at the beginning. */
    private fun added(): List<Note> = page.notes.filter { it.date == today }

    @Test
    fun `what was typed is saved when the user leaves`() {
        page.open(lecture)
        assertEquals("Statistika" to "Senin 8 Februari", page.words(R.id.note_course_name) to page.words(R.id.note_day))
        page.type("Regresi\ny = a + bx")
        assertNull(page.leave())
        val note = added().single()
        assertEquals(Triple("Regresi\ny = a + bx", "Statistika", today), Triple(note.text, note.course, note.date))
    }

    @Test
    fun `it saves itself while somebody writes, always as the same note`() {
        page.open(lecture)
        page.type("Regresi")
        page.settle()
        assertEquals(emptyList<Note>(), added())
        assertFalse(page.find<View>(R.id.note_saved).isShown)
        page.pause()
        assertEquals(listOf("Regresi"), added().map { it.text })
        assertTrue(page.find<View>(R.id.note_saved).isShown)

        page.type("\ny = a + bx")
        page.pause()
        page.type("!")
        page.leave()
        assertEquals(listOf("Regresi\ny = a + bx!"), added().map { it.text })
    }

    @Test
    fun `the first letters count, also when the page is not ready yet`() {
        page.open(lecture, early = "Re")
        page.type("gresi")
        page.leave()
        assertEquals(listOf("Regresi" to "Statistika"), added().map { it.text to it.course })
    }

    @Test
    fun `turning the phone keeps the text and the cursor`() {
        page.open(lecture)
        page.type("Regresi linear")
        page.field.setSelection(7)
        page.turn()
        assertEquals("Regresi linear" to 7, page.field.text.toString() to page.field.selectionStart)
        page.type(" dan korelasi")
        page.turn()
        page.leave()
        assertEquals(listOf("Regresi dan korelasi linear"), added().map { it.text })
    }

    @Test
    fun `the note is still the same one after Android ended the app`() {
        page.open(lecture)
        page.type("Regresi")
        page.endAndReturn()
        assertEquals("Regresi", page.field.text.toString())
        page.type(" linear")
        page.endAndReturn()
        page.leave()
        assertEquals(listOf("Regresi linear"), added().map { it.text })
    }

    @Test
    fun `a note for no course is still the same one after Android ended the app`() {
        page.open(NoteRequest(date = today))
        page.type("Beli map")
        page.endAndReturn()
        page.type("!")
        page.leave()
        assertEquals(listOf("Beli map!" to ""), added().map { it.text to it.course })
    }

    @Test
    fun `a new note without a word is not kept`() {
        page.open(lecture)
        page.type(" \n ")
        page.pause()
        assertNull(page.leave())
        assertEquals(emptyList<Note>(), added())
    }

    @Test
    fun `an old note that was emptied goes, and comes back whole`() {
        val before = old
        page.open(NoteRequest(before.id))
        page.field.text?.delete(4, page.field.length())
        page.pause()
        page.field.text?.clear()
        page.pause()
        assertNotNull("it stays until the user leaves", page.notes.find { it.id == before.id })
        val version = checkNotNull(page.leave())
        assertNull(page.notes.find { it.id == before.id })
        assertTrue(runBlocking { page.app.store.undo(version) })
        assertEquals(before.text, page.notes.first { it.id == before.id }.text)
    }

    @Test
    fun `an old note that was emptied before Android ended the app comes back whole as well`() {
        val before = old
        page.open(NoteRequest(before.id))
        page.field.text?.clear()
        page.endAndReturn()
        assertEquals("", page.field.text.toString())
        val version = checkNotNull(page.leave())
        runBlocking { page.app.store.undo(version) }
        assertEquals(before.text, page.notes.first { it.id == before.id }.text)
    }

    @Test
    fun `a screen reader says what the top of the page is and does`() {
        page.open(lecture)
        val button = page.find<View>(R.id.note_course)
        val spoken = AccessibilityNodeInfo()
        button.onInitializeAccessibilityNodeInfo(spoken)
        assertEquals(Button::class.java.name, spoken.className)
        val tap = spoken.actionList.first { it.id == AccessibilityNodeInfo.ACTION_CLICK }
        assertEquals("Ganti mata kuliah", tap.label)
    }

    @Test
    @Config(qualifiers = "in-rID-w1280dp-h800dp-land-xhdpi")
    fun `on a wide screen all of it is one column`() {
        page.open(NoteRequest(old.id))
        page.settle()
        fun left(id: Int) = IntArray(2).also { page.find<View>(id).getLocationInWindow(it) }[0]
        val density = page.activity.resources.displayMetrics.density
        val text = left(R.id.note_text) + page.field.paddingLeft
        assertEquals(340 * density, text.toFloat(), 1f)
        assertEquals(336 * density, left(R.id.note_find).toFloat(), 1f)
        assertEquals("the head begins there too", 324 * density, left(R.id.note_back).toFloat(), 1f)
        Pictures.save(page.activity, "note-old-tablet")
    }

    @Test
    fun `deleting takes a note away at once, and gives the way back`() {
        val before = old
        page.open(NoteRequest(before.id))
        page.field.setSelection(page.field.length())
        page.type("\nBawa tabel z.")
        page.find<View>(R.id.note_more).performClick()
        assertEquals(listOf("Hapus catatan"), page.menu().map { it.title })
        page.tapInMenu("Hapus catatan")
        val version = checkNotNull(page.end())
        assertNull(page.notes.find { it.id == before.id })
        runBlocking { page.app.store.undo(version) }
        assertEquals("${before.text}\nBawa tabel z.", page.notes.first { it.id == before.id }.text)
    }

    @Test
    fun `one that was never saved can be deleted and come back as well`() {
        page.open(lecture)
        page.type("Regresi")
        page.find<View>(R.id.note_more).performClick()
        page.tapInMenu("Hapus catatan")
        val version = checkNotNull(page.end())
        assertEquals(emptyList<Note>(), added())
        runBlocking { page.app.store.undo(version) }
        assertEquals(listOf("Regresi"), added().map { it.text })
    }

    @Test
    fun `the course can be another one, and the day stays`() {
        page.open(lecture)
        page.type("Regresi")
        page.find<View>(R.id.note_course).performClick()
        val courses = listOf(
            "Statistika", "Basis Data", "Jaringan Komputer", "Mobile Programming", "PBO", "IMK", "Pemweb", "Umum",
        )
        assertEquals(courses, page.menu().map { it.title })
        assertEquals(listOf("Statistika"), page.menu().filter { it.isChecked }.map { it.title })
        page.tapInMenu("PBO")
        assertEquals("PBO", page.words(R.id.note_course_name))
        assertEquals("it is saved at once", listOf("PBO" to today), added().map { it.course to it.date })

        page.find<View>(R.id.note_course).performClick()
        page.tapInMenu("Umum")
        page.leave()
        assertEquals(listOf("" to "Regresi"), added().map { it.course to it.text })
    }

    @Test
    fun `empty lines do not take the place of the words that were there`() {
        page.open(lecture)
        page.type("Kuis?")
        page.pause()
        page.field.text?.clear()
        page.type("\n\n  \n\n\n\n")
        val version = checkNotNull(page.leave())
        assertEquals(emptyList<Note>(), added())
        assertTrue(runBlocking { page.app.store.undo(version) })
        assertEquals(listOf("Kuis?"), added().map { it.text })
    }

    @Test
    fun `a course that is gone can still be kept`() {
        val note = runBlocking { page.app.store.save(Note(text = "Limit", course = "Kalkulus", date = today)) }
        page.open(NoteRequest(checkNotNull(note).id))
        page.find<View>(R.id.note_course).performClick()
        assertEquals(listOf("Pemweb", "Kalkulus", "Umum"), page.menu().map { it.title }.takeLast(3))
        assertEquals(listOf("Kalkulus"), page.menu().filter { it.isChecked }.map { it.title })
    }

    @Test
    fun `a lecture that got its note in the meantime opens that one`() {
        val note = runBlocking { page.app.store.save(Note(text = "Regresi", course = "Statistika", date = today)) }
        page.open(lecture)
        assertEquals("Regresi", page.field.text.toString())
        page.field.setSelection(7)
        page.type(" linear")
        page.leave()
        assertEquals(listOf(note?.id to "Regresi linear"), added().map { it.id to it.text })
    }

    @Test
    fun `also when that happens while the new one is still blank below it`() {
        page.open(lecture)
        page.whileAway { page.app.store.save(Note(text = "Regresi", course = "Statistika", date = today)) }
        assertEquals("Regresi", page.field.text.toString())
        page.leave()
        assertEquals(1, added().size)
    }

    @Test
    fun `what was changed or deleted on another page is so here too`() {
        page.open(NoteRequest(old.id))
        page.whileAway { page.app.store.save(old.copy(text = "Bab 5", course = "PBO")) }
        assertEquals("Bab 5" to "PBO", page.field.text.toString() to page.words(R.id.note_course_name))

        page.whileAway { page.app.store.delete(page.notes.first { it.title == "Bab 5" }) }
        assertNull(page.end())
        assertEquals("Catatan ini sudah dihapus.", ShadowToast.getTextOfLatestToast())
        assertNull(page.notes.find { it.title == "Bab 5" })
    }

    @Test
    fun `the keyboard only comes by itself for a new note`() {
        fun opensKeyboard() = page.activity.window.attributes.softInputMode and
            WindowManager.LayoutParams.SOFT_INPUT_MASK_STATE == WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE

        page.open(lecture)
        assertTrue(opensKeyboard() && page.field.isFocused)
        page.open(NoteRequest(old.id))
        assertFalse(opensKeyboard() || page.field.isFocused)
        assertEquals(0, page.find<View>(R.id.note_scroll).scrollY)
    }

    @Test
    fun `the way to the sheet is only there when something is written, and takes the course and the day along`() {
        page.open(NoteRequest(course = "Statistika", date = today.minusDays(6)))
        val find = page.find<View>(R.id.note_find)
        assertFalse(find.isShown)
        page.type("Besok kuis bab 5")
        assertTrue(find.isShown)
        find.performClick()
        find.performClick()
        page.settle()

        val sheet = shadowOf(page.activity).nextStartedActivity
        val note = page.notes.first { it.text == "Besok kuis bab 5" }
        assertTrue(sheet.filterEquals(SheetActivity.note(page.app, note)))
        assertEquals("Statistika\nBesok kuis bab 5", sheet.getStringExtra(Intent.EXTRA_TEXT))
        assertNull("it is only opened once", shadowOf(page.activity).nextStartedActivity)
    }

    @Test
    fun `on a full phone it says so, and nothing is lost`() {
        val long = "Regresi\n" + "y = a + bx. ".repeat(2_000)
        page.open(lecture)
        page.app.setFull(true)
        page.field.append(long)
        page.pause()
        waitUntil("it says so") { page.find<View>(R.id.note_problem).isShown }
        assertEquals("Belum tersimpan. Ruang penyimpanan ponselmu penuh.", page.words(R.id.note_problem))
        assertFalse(page.find<View>(R.id.note_saved).isShown)
        Pictures.save(page.activity, "note-no-room-light")

        page.endAndReturn()
        assertEquals("the text survives the end of the app", long, page.field.text.toString())
        page.activity.onBackPressedDispatcher.onBackPressed()
        waitUntil("it asks") { ShadowDialog.getLatestDialog()?.isShowing == true }
        assertFalse(page.activity.isFinishing)
        Pictures.save(page.activity, "note-leave-light")
        tapOnDialog(AlertDialog.BUTTON_NEGATIVE)
        assertFalse(page.activity.isFinishing)

        page.app.setFull(false)
        page.type("Selesai")
        page.pause()
        waitUntil("it is saved") { page.find<View>(R.id.note_saved).isShown }
        assertFalse(page.find<View>(R.id.note_problem).isShown)
        page.leave()
        assertEquals(1, added().size)
    }

    @Test
    fun `on a full phone the user can also throw it away`() {
        page.open(lecture)
        page.app.setFull(true)
        page.field.append("y = a + bx. ".repeat(2_000))
        page.activity.onBackPressedDispatcher.onBackPressed()
        waitUntil("it asks") { ShadowDialog.getLatestDialog()?.isShowing == true }
        page.app.setFull(false)
        tapOnDialog(AlertDialog.BUTTON_POSITIVE)
        assertNull(page.end())
        assertEquals(emptyList<Note>(), added())
    }

    private fun tapOnDialog(button: Int) {
        (ShadowDialog.getLatestDialog() as AlertDialog).getButton(button).performClick()
        page.settle()
    }
}
