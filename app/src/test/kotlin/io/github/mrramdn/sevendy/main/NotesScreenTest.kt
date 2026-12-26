package io.github.mrramdn.sevendy.main

import android.app.Activity
import android.os.Looper
import android.text.Spanned
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.widget.EditText
import android.widget.TextView
import androidx.core.text.getSpans
import androidx.core.view.children
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.RecyclerView
import io.github.mrramdn.sevendy.Pictures
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.Sample
import io.github.mrramdn.sevendy.SevendyApp
import io.github.mrramdn.sevendy.core.Note
import io.github.mrramdn.sevendy.note.FontSpan
import io.github.mrramdn.sevendy.note.NoteBlockView
import io.github.mrramdn.sevendy.note.NoteContract
import io.github.mrramdn.sevendy.note.NoteRequest
import io.github.mrramdn.sevendy.waitForLine
import io.github.mrramdn.sevendy.waitUntil
import java.time.Duration
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The place "Catatan": all notes, and searching them. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "in-rID-w390dp-h848dp-xhdpi")
class NotesScreenTest {

    private val app = RuntimeEnvironment.getApplication() as SevendyApp
    private val today: LocalDate = Sample.midterm.toLocalDate()

    private fun open(): MainActivity {
        Sample.fillMidterm(app)
        return openAt(Place.NOTES).apply { list() }
    }

    private val MainActivity.words: EditText get() = findViewById(R.id.note_search_words)
    private val MainActivity.blocks: List<NoteBlockView>
        get() = findViewById<RecyclerView>(R.id.note_rows).children.filterIsInstance<NoteBlockView>().toList()
    private val MainActivity.titles: List<String> get() = blocks.map { it.said(R.id.note_title).toString() }

    private fun View.said(id: Int): CharSequence = findViewById<TextView>(id).text

    private fun MainActivity.search(words: String, vararg found: String) {
        this.words.setText(words)
        waitUntil("$words is found") { titles == found.toList() }
    }

    private fun MainActivity.says(words: String): Boolean =
        findViewById<RecyclerView>(R.id.note_rows).children.filterIsInstance<TextView>().any { it.text == words }

    @Test
    fun `it finds while somebody types, and shows where`() {
        val activity = open()
        val all = listOf("Proyek akhir", "Bab 4: uji hipotesis", "Beli kertas A4 dan map biru", "Aturan kelas")
        assertEquals(all, activity.titles)
        activity.search("kuis", "Bab 4: uji hipotesis")
        val line = activity.blocks.single().said(R.id.note_rest) as Spanned
        assertEquals("Kuis minggu depan, bab 3 dan 4, boleh bawa kalkulator.", line.toString())
        val marks = line.getSpans<FontSpan>().map { line.substring(line.getSpanStart(it), line.getSpanEnd(it)) }
        assertEquals(listOf("Kuis"), marks)
        activity.search("basis", "Aturan kelas")

        val clear = activity.findViewById<View>(R.id.note_search_clear)
        assertTrue(clear.isShown)
        clear.performClick()
        waitUntil("all are back") { activity.titles == all }
        assertFalse(clear.isShown)
    }

    @Test
    fun `a word that is nowhere says so`() {
        val activity = open()
        activity.words.setText("kalkulus")
        waitUntil("it says so") { activity.says("Tidak ada catatan dengan kata itu.") }
        assertTrue("the field stays", activity.words.isShown)
        Pictures.save(activity, "notes-not-found-light")
    }

    @Test
    fun `a screen reader says what was found once somebody stops typing`() {
        val manager = app.getSystemService(AccessibilityManager::class.java)
        shadowOf(manager).setEnabled(true)
        val activity = open()
        fun heard() = shadowOf(manager).sentAccessibilityEvents
            .filter { it.eventType == AccessibilityEvent.TYPE_ANNOUNCEMENT }.flatMap { it.text }.map { it.toString() }

        activity.search("kuis", "Bab 4: uji hipotesis")
        assertEquals(emptyList<String>(), heard())
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        assertEquals(listOf("1 catatan ditemukan"), heard())
        activity.search("kalkulus")
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        assertEquals("Tidak ada catatan dengan kata itu.", heard().last())
    }

    @Test
    fun `without a note it says what this is for, and there is nothing to search`() {
        Sample.fill(app)
        val activity = openAt(Place.NOTES).apply { list() }
        assertFalse(activity.words.isShown)
        Pictures.save(activity, "notes-none-light")
    }

    @Test
    fun `the words stay after turning the phone and in another place`() {
        Sample.fillMidterm(app)
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        controller.get().tap(Place.NOTES)
        controller.get().list()
        controller.get().search("kuis", "Bab 4: uji hipotesis")
        controller.recreate()
        waitUntil("it is found again") { controller.get().titles == listOf("Bab 4: uji hipotesis") }
        assertEquals("kuis", controller.get().words.text.toString())

        controller.get().tap(Place.TASKS)
        controller.get().tap(Place.NOTES)
        waitUntil("it is found again") { controller.get().titles == listOf("Bab 4: uji hipotesis") }
        assertEquals("kuis", controller.get().words.text.toString())
    }

    @Test
    fun `a note opens from the list, and what was searched stays`() {
        val activity = open()
        activity.search("kuis", "Bab 4: uji hipotesis")
        activity.words.requestFocus()
        activity.blocks.single().performClick()
        val opened = NoteRequest.from(shadowOf(activity).nextStartedActivityForResult.intent)
        assertEquals(runBlocking { app.store.notes() }.first { it.course == "Statistika" }.id, opened.id)
        assertFalse(activity.words.isFocused)
        assertEquals("kuis", activity.words.text.toString())
    }

    @Test
    fun `a new note is about the lecture that goes on, once`() {
        val activity = open()
        activity.search("kuis", "Bab 4: uji hipotesis")
        activity.findViewById<View>(R.id.write_note).performClick()
        val asked = shadowOf(activity).nextStartedActivityForResult.intent
        assertEquals(NoteRequest(course = "Statistika", date = today), NoteRequest.from(asked))
        waitUntil("the new one will be in sight") { activity.titles.size == 4 }
        assertEquals("the field says so too", "", activity.words.text.toString())
        assertFalse(activity.findViewById<View>(R.id.note_search_clear).isShown)

        runBlocking { app.store.save(Note(text = "Regresi", course = "Statistika", date = today)) }
        waitUntil("it is there") { activity.titles.first() == "Regresi" }
        shadowOf(activity).receiveResult(asked, Activity.RESULT_CANCELED, null)
        assertEquals(NoteRequest(date = today), activity.model().newNote())
    }

    private fun MainActivity.model() = ViewModelProvider(this)[MainViewModel::class.java]

    @Test
    fun `a note that was deleted on its page can come back here`() {
        val activity = open()
        activity.blocks.first().performClick()
        val asked = shadowOf(activity).nextStartedActivityForResult.intent
        val note = runBlocking { app.store.notes() }.first()
        val version = checkNotNull(runBlocking { app.store.delete(note) })
        shadowOf(activity).receiveResult(asked, Activity.RESULT_OK, NoteContract.deleted(version))
        waitForLine(activity.window.decorView, "Catatan dihapus")
        waitUntil("it is gone") { "Proyek akhir" !in activity.titles }
        Pictures.save(activity, "notes-deleted-light")
        activity.findViewById<View>(com.google.android.material.R.id.snackbar_action).performClick()
        waitUntil("it is back") { activity.titles.first() == "Proyek akhir" }
    }

    @Test
    fun `the keyboard takes the room of the buttons, and not that of the list`() {
        val activity = open()
        Pictures.openKeyboard(activity, 300)
        assertFalse(activity.findViewById<View>(R.id.write_note).isShown)
        assertFalse(activity.findViewById<View>(R.id.places).isShown)
        Pictures.openKeyboard(activity, 0)
        assertTrue(activity.findViewById<View>(R.id.write_note).isShown)
        assertTrue(activity.findViewById<View>(R.id.places).isShown)
    }

    @Test
    fun `a tap on the place that is open goes to the first note`() {
        Sample.fillMidterm(app)
        repeat(30) { runBlocking { app.store.save(Note(text = "Catatan $it", date = today)) } }
        val activity = openAt(Place.NOTES)
        val list = activity.list()
        list.scrollToPosition(25)
        waitUntil("it is scrolled") { list.canScrollVertically(-1) }
        activity.findViewById<View>(R.id.place_notes).performClick()
        waitUntil("it is at the top") { !list.canScrollVertically(-1) }
    }
}
