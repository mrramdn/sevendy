package io.github.mrramdn.sevendy.note

import android.content.Intent
import android.view.View
import io.github.mrramdn.sevendy.Pictures
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.Sample
import io.github.mrramdn.sevendy.core.FoundItem
import io.github.mrramdn.sevendy.core.Kind
import io.github.mrramdn.sevendy.core.Note
import io.github.mrramdn.sevendy.core.Quotes
import io.github.mrramdn.sevendy.core.ReadReply
import io.github.mrramdn.sevendy.core.Relative
import io.github.mrramdn.sevendy.core.Row
import io.github.mrramdn.sevendy.core.SaidDate
import io.github.mrramdn.sevendy.main.MainActivity
import io.github.mrramdn.sevendy.main.Place
import io.github.mrramdn.sevendy.main.tap
import io.github.mrramdn.sevendy.net.ReadRequest
import io.github.mrramdn.sevendy.net.ReadResult
import io.github.mrramdn.sevendy.sheet.SheetActivity
import io.github.mrramdn.sevendy.sheet.SheetOnScreen
import io.github.mrramdn.sevendy.sheet.SheetState
import io.github.mrramdn.sevendy.waitUntil
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** "Cari jadwal di catatan ini", from the button on. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "in-rID-w390dp-h848dp-xhdpi")
class NoteInSheetTest {

    private val sheet = SheetOnScreen()

    /** Written on Monday, and searched on Tuesday long before the morning. */
    private val monday: LocalDate = Sample.now.toLocalDate()
    private val note = Note(text = "Besok kuis bab 5, bawa kalkulator", course = "Statistika", date = monday)

    private val quiz = FoundItem(
        kind = Kind.EXAM, title = "Kuis Statistika", course = "Statistika",
        date = SaidDate(relative = Relative.TOMORROW), bring = listOf("kalkulator"),
        quotes = Quotes(title = "kuis bab 5", date = "Besok", bring = "bawa kalkulator"),
    )
    private val report = FoundItem(
        kind = Kind.DEADLINE, title = "Laporan regresi", course = "Statistika",
        date = SaidDate(relative = Relative.IN_DAYS, inDays = 3),
        quotes = Quotes(title = "laporan regresi", date = "tiga hari lagi"),
    )

    @Before
    fun fill() = sheet.fillTimetable()

    private fun search(note: Note) = sheet.open(SheetActivity.note(sheet.app, note))

    private fun save() {
        sheet.tapMain()
        waitUntil("it is saved") { sheet.state is SheetState.Saved }
        sheet.settle()
    }

    private fun entries() = sheet.agenda().events.filter { it.id > 0 }.map { it.title to it.date }

    @Test
    fun `tomorrow is the day after the note, and nobody is asked when it was sent`() {
        sheet.app.now = { monday.plusDays(1).atTime(2, 0) }
        sheet.finds(quiz)
        search(note)
        val result = sheet.state as SheetState.Result
        assertFalse(result.sheet.showsSendingDay)
        assertEquals(monday.plusDays(1), (result.sheet.rows.single() as Row.New).event.date)
        Pictures.save(sheet.activity, "note-sheet-light")
        save()
        assertEquals(listOf("Kuis Statistika" to monday.plusDays(1)), entries())
    }

    @Test
    fun `the course is what is sent first`() {
        val sent = mutableListOf<ReadRequest>()
        sheet.agree()
        sheet.app.send = { request ->
            sent += request
            ReadResult.Found(ReadReply(listOf(quiz)))
        }
        search(note)
        assertEquals(ReadRequest.Text("Statistika\nBesok kuis bab 5, bawa kalkulator"), sent.single())
    }

    @Test
    fun `nothing is sent before the user agreed`() {
        search(note)
        assertEquals(SheetState.AskConsent, sheet.state)
        Pictures.save(sheet.activity, "note-sheet-consent-light")
    }

    @Test
    fun `the same note is known, and one with more in it only brings that`() {
        sheet.finds(quiz)
        search(note)
        save()
        search(note)
        assertTrue("${sheet.state}", sheet.state is SheetState.AlreadySaved)

        sheet.finds(quiz, report)
        search(note.copy(text = "${note.text}\nKumpul laporan regresi tiga hari lagi"))
        val rows = (sheet.state as SheetState.Result).sheet.rows
        assertTrue(rows.first() is Row.Known)
        Pictures.save(sheet.activity, "note-sheet-again-light")
        save()
        assertEquals(
            listOf("Kuis Statistika" to monday.plusDays(1), "Laporan regresi" to monday.plusDays(3)), entries(),
        )
    }

    @Test
    fun `a note that is too long can be made shorter, and keeps its day`() {
        sheet.app.now = { monday.plusDays(1).atTime(9, 0) }
        sheet.finds(quiz)
        search(note.copy(text = "${note.text}\n" + "y = a + bx. ".repeat(700)))
        assertEquals(6_000, (sheet.state as SheetState.Failed).limit)
        sheet.model.shorten("Statistika\n${note.text}")
        waitUntil("it was read") { sheet.state is SheetState.Result }
        val row = (sheet.state as SheetState.Result).sheet.rows.single() as Row.New
        assertEquals(monday.plusDays(1), row.event.date)
    }

    @Test
    fun `the day is still that of the note after Android ended the app`() {
        sheet.app.now = { monday.plusDays(1).atTime(9, 0) }
        sheet.finds(quiz)
        search(note)
        sheet.endAndReturn()
        val row = (sheet.state as SheetState.Result).sheet.rows.single() as Row.New
        assertEquals(monday.plusDays(1), row.event.date)
    }

    @Test
    fun `the way to what was saved leads to the agenda, and not to the note once more`() {
        sheet.finds(quiz, report)
        search(note)
        save()
        search(note)
        sheet.tap("Lihat jadwal")
        val opened = shadowOf(sheet.activity).nextStartedActivity
        assertTrue(opened.filterEquals(MainActivity.agenda(sheet.app)))
        assertTrue(opened.flags and Intent.FLAG_ACTIVITY_CLEAR_TOP != 0)

        val main = Robolectric.buildActivity(MainActivity::class.java).setup()
        main.get().tap(Place.NOTES)
        main.newIntent(opened)
        waitUntil("the agenda is open") { main.get().findViewById<View>(R.id.place_agenda).isSelected }
    }

    @Test
    fun `another app cannot come in this way`() {
        sheet.finds(quiz)
        val intent = SheetActivity.note(sheet.app, note)
        sheet.openFromOutside(intent.setType("text/plain"))
        assertTrue("${sheet.model.message}", sheet.model.message == null)
    }
}
