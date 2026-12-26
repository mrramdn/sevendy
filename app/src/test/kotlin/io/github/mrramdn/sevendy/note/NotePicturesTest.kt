package io.github.mrramdn.sevendy.note

import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import io.github.mrramdn.sevendy.Pictures
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.Sample
import io.github.mrramdn.sevendy.core.Note
import io.github.mrramdn.sevendy.main.MainActivity
import io.github.mrramdn.sevendy.main.Place
import io.github.mrramdn.sevendy.main.list
import io.github.mrramdn.sevendy.main.openAt
import io.github.mrramdn.sevendy.waitUntil
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val SMALL = "in-rID-w320dp-h568dp-xhdpi"
private const val ON_ITS_SIDE = "in-rID-w848dp-h390dp-land-xhdpi"
private const val KEYBOARD = 300
private const val LOW_KEYBOARD = 190

/** The place "Catatan" and the page of a note, to look at. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "in-rID-w390dp-h848dp-xhdpi")
class NotePicturesTest {

    private val page = NoteOnScreen()
    private val today = Sample.midterm.toLocalDate()
    private val long = "Regresi linear sederhana dan korelasi\n" + (1..14).joinToString("\n") {
        "$it. y = a + bx, a itu titik potong dan b kemiringannya. Hitung b dulu, baru a dari rata-ratanya."
    }

    @Before
    fun fill() = Sample.fillMidterm(page.app)

    private fun list(name: String, search: String = "", keyboard: Int = 0): MainActivity {
        val activity = openAt(Place.NOTES).apply { list() }
        if (search.isNotEmpty()) {
            activity.findViewById<EditText>(R.id.note_search_words).setText(search)
            waitUntil("it is found") {
                activity.findViewById<RecyclerView>(R.id.note_rows).childCount < 4
            }
        }
        Pictures.save(activity, name, keyboard)
        return activity
    }

    private fun old(name: String, keyboard: Int = 0) {
        page.open(NoteRequest(page.notes.first { it.course == "Statistika" }.id))
        Pictures.save(page.activity, name, keyboard)
    }

    private fun new(name: String, words: String = "", keyboard: Int = KEYBOARD) {
        page.open(NoteRequest(course = "Mobile Programming", date = today))
        page.field.append(words)
        page.pause()
        Pictures.save(page.activity, name, keyboard)
    }

    /** Names and titles that nobody expects, and that still have to be read. */
    private fun veryLong(name: String) {
        val course = "Pengembangan Aplikasi Perangkat Bergerak Lanjutan"
        val title = "Pertanggungjawaban proyek kelompok enam dan pembagian tugas sampai demo minggu ketiga belas"
        val text = "$title\nhttps://github.com/kelompok-enam/pengembangan-aplikasi-perangkat-bergerak/issues/12"
        val note = runBlocking { page.app.store.save(Note(text = text, course = course, date = today)) }
        page.open(NoteRequest(checkNotNull(note).id))
        Pictures.save(page.activity, "note-names-$name")
        list("notes-names-$name")
    }

    private fun long(name: String, keyboard: Int = 0) {
        val note = runBlocking { page.app.store.save(Note(text = long, course = "Basis Data", date = today)) }
        page.open(NoteRequest(checkNotNull(note).id))
        if (keyboard > 0) {
            page.field.requestFocus()
            page.field.setSelection(page.field.length())
            Pictures.openKeyboard(page.activity, keyboard)
            page.settle()
        }
        Pictures.save(page.activity, name, keyboard)
    }

    @Test
    fun `the list`() {
        list("notes-list-light")
        list("notes-found-light", "kuis", KEYBOARD)
    }

    @Test
    @Config(qualifiers = "+night")
    fun `the list in the dark`() {
        list("notes-list-dark")
        list("notes-found-dark", "statistika kuis")
    }

    @Test
    fun `the list with large text`() {
        RuntimeEnvironment.setFontScale(2f)
        list("notes-list-large")
        list("notes-found-large", "kuis", KEYBOARD)
    }

    @Test
    @Config(qualifiers = SMALL)
    fun `the list on a small phone`() {
        list("notes-list-320")
        list("notes-found-320", "minggu", 250)
    }

    @Test
    @Config(qualifiers = ON_ITS_SIDE)
    fun `the list on a phone on its side`() {
        list("notes-list-land")
        list("notes-found-land", "kuis", LOW_KEYBOARD)
    }

    @Test
    fun `a note`() {
        old("note-old-light")
        new("note-new-light")
        new("note-typing-light", "Navigasi\nBesok kuis bab 5, bawa laptop.", KEYBOARD)
        long("note-long-light")
        long("note-long-typing-light", KEYBOARD)
    }

    @Test
    @Config(qualifiers = "+night")
    fun `a note in the dark`() {
        old("note-old-dark")
        new("note-typing-dark", "Navigasi\nBesok kuis bab 5, bawa laptop.")
        page.open(NoteRequest(date = today))
        Pictures.save(page.activity, "note-new-dark")
    }

    @Test
    fun `a note with large text`() {
        RuntimeEnvironment.setFontScale(2f)
        old("note-old-large")
        new("note-typing-large", "Navigasi\nBesok kuis bab 5, bawa laptop.")
        long("note-long-typing-large", KEYBOARD)
    }

    @Test
    @Config(qualifiers = SMALL)
    fun `a note on a small phone`() {
        old("note-old-320")
        new("note-typing-320", "Navigasi\nBesok kuis bab 5, bawa laptop.", 250)
        long("note-long-typing-320", 250)
    }

    @Test
    @Config(qualifiers = SMALL)
    fun `a note on a small phone with large text`() {
        RuntimeEnvironment.setFontScale(2f)
        new("note-typing-320-large", "Navigasi\nBesok kuis bab 5.", 250)
        list("notes-list-320-large")
    }

    @Test
    @Config(qualifiers = ON_ITS_SIDE)
    fun `a note on a phone on its side`() {
        old("note-old-land")
        new("note-typing-land", "Navigasi\nBesok kuis bab 5, bawa laptop.", LOW_KEYBOARD)
    }

    @Test
    fun `very long names`() = veryLong("light")

    @Test
    @Config(qualifiers = SMALL)
    fun `very long names on a small phone with large text`() {
        RuntimeEnvironment.setFontScale(2f)
        veryLong("320-large")
    }

    @Test
    fun `the choice of the course`() {
        new("note-before-menu", "Navigasi", 0)
        page.find<View>(R.id.note_course).performClick()
        check(page.menu().last().title == "Umum" && page.find<TextView>(R.id.note_saved).isShown)
    }
}
