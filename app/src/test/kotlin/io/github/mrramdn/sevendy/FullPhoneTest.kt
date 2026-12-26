package io.github.mrramdn.sevendy

import android.app.Activity
import android.content.Intent
import android.database.sqlite.SQLiteOpenHelper
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.ViewModelProvider
import io.github.mrramdn.sevendy.core.Changes
import io.github.mrramdn.sevendy.core.Event
import io.github.mrramdn.sevendy.core.EventForm
import io.github.mrramdn.sevendy.core.Kind
import io.github.mrramdn.sevendy.data.EventStore
import io.github.mrramdn.sevendy.details.DetailsSheet
import io.github.mrramdn.sevendy.form.FormActivity
import io.github.mrramdn.sevendy.form.FormContract
import io.github.mrramdn.sevendy.form.FormEnd
import io.github.mrramdn.sevendy.form.answer
import io.github.mrramdn.sevendy.form.meeting
import io.github.mrramdn.sevendy.form.typed
import io.github.mrramdn.sevendy.form.words
import io.github.mrramdn.sevendy.main.MainActivity
import io.github.mrramdn.sevendy.main.MainViewModel
import io.github.mrramdn.sevendy.main.Place
import io.github.mrramdn.sevendy.main.openAt
import io.github.mrramdn.sevendy.timetable.TimetableActivity
import io.github.mrramdn.sevendy.timetable.block
import io.github.mrramdn.sevendy.timetable.blocks
import io.github.mrramdn.sevendy.timetable.list
import io.github.mrramdn.sevendy.timetable.tap
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowActivity

private const val NO_ROOM = "Belum tersimpan. Ruang penyimpanan ponselmu penuh."

/** The database can no longer grow, as on a phone without free space, until [isFull] is false again. */
fun SevendyApp.setFull(isFull: Boolean) {
    val helper = EventStore::class.java.getDeclaredField("db").apply { isAccessible = true }.get(store)
    val database = (helper as SQLiteOpenHelper).writableDatabase
    val used = database.rawQuery("PRAGMA page_count", null).use { it.moveToFirst(); it.getLong(0) }
    database.maximumSize = database.pageSize * if (isFull) used else 100_000
}

/** A row that keeps its size still fits on a disk that is full, so during [act] nothing can be written at all. */
fun SevendyApp.withoutRoom(act: () -> Unit) {
    val helper = EventStore::class.java.getDeclaredField("db").apply { isAccessible = true }.get(store)
    val database = (helper as SQLiteOpenHelper).writableDatabase
    database.execSQL("PRAGMA query_only = 1")
    act()
    database.execSQL("PRAGMA query_only = 0")
}

/** Saving on a phone without free space: the app says so, and what was typed is not lost. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "in-rID-w390dp-h848dp-xhdpi")
class FullPhoneTest {

    private val app = RuntimeEnvironment.getApplication() as SevendyApp

    /** Too much for what is left in the last page of the database. */
    private val long = "Bawa catatan minggu lalu. ".repeat(1_000)

    @Before
    fun fill() = Sample.fill(app)

    private fun titles(): List<String> = runBlocking { app.store.agenda() }.events.map { it.title }

    private fun agenda(): MainActivity = openAt(Place.AGENDA)

    private fun timetable(): TimetableActivity {
        val screen = Robolectric.buildActivity(TimetableActivity::class.java).setup().get()
        waitUntil("the classes are shown") { screen.list.blocks().isNotEmpty() }
        return screen
    }

    private fun Activity.openedForm(): ShadowActivity.IntentForResult? {
        var opened: ShadowActivity.IntentForResult? = null
        waitUntil("the form is open") {
            opened = shadowOf(this).nextStartedActivityForResult
            opened != null
        }
        return opened
    }

    /** The user fills in [change], and gets the answer of the app. */
    private fun Activity.fillIn(end: FormEnd = FormEnd.SAVE, change: EventForm.() -> EventForm) {
        val asked = checkNotNull(openedForm())
        val request = FormContract.requestOf(asked.intent)
        val result = FormContract.resultOf(request.answer(request.form.change(), end))
        shadowOf(this).receiveResult(asked.intent, Activity.RESULT_OK, result)
    }

    /** The form that opens again by itself. */
    private fun Activity.formAgain(): FormActivity {
        val intent: Intent = checkNotNull(openedForm()).intent
        val form = Robolectric.buildActivity(FormActivity::class.java, intent).setup().get()
        waitUntil("the form is filled") { form.words(R.id.form_save).isNotEmpty() }
        assertEquals(NO_ROOM, form.words(R.id.form_notice))
        return form
    }

    private fun FormActivity.asksBeforeLeaving() {
        onBackPressedDispatcher.onBackPressed()
        assertFalse(isFinishing)
    }

    @Test
    fun `what was typed for something new comes back`() {
        val screen = agenda()
        app.setFull(true)
        screen.findViewById<View>(R.id.write).performClick()
        screen.fillIn(FormEnd.SAVE_AND_MORE) { meeting.copy(title = "Kumpul panitia", note = long) }
        waitForLine(screen.window.decorView, NO_ROOM)

        val form = screen.formAgain()
        assertEquals("Kumpul panitia", form.typed(R.id.form_title))
        // The field takes no more than a note may be long.
        assertEquals(long.take(100), form.typed(R.id.form_note).take(100))
        assertTrue("the note is in sight", form.findViewById<View>(R.id.form_note).isShown)
        Pictures.save(form, "form-no-room-light")
        form.asksBeforeLeaving()
        assertFalse("Kumpul panitia" in titles())
        assertNull(shadowOf(screen).nextStartedActivityForResult)
    }

    @Test
    fun `the next form only opens once the one before is saved`() {
        val screen = agenda()
        screen.findViewById<View>(R.id.write).performClick()
        screen.fillIn(FormEnd.SAVE_AND_MORE) { meeting.copy(title = "Kumpul panitia") }
        val next = FormContract.requestOf(checkNotNull(screen.openedForm()).intent)
        assertEquals("“Kumpul panitia” tersimpan", next.notice)
        assertEquals("", next.form.title)
        assertTrue("Kumpul panitia" in titles())
    }

    @Test
    fun `what was typed for a new class comes back`() {
        val screen = timetable()
        app.setFull(true)
        screen.tap("Tambah kelas")
        val calculus = EventForm(
            kind = Kind.CLASS, title = "Kalkulus", isWeekly = true, weekdays = setOf(DayOfWeek.SATURDAY),
            start = LocalTime.of(9, 20), note = long,
        )
        screen.fillIn { calculus }
        val form = screen.formAgain()
        assertEquals("Kalkulus", form.typed(R.id.form_title))
        assertEquals("Tambah kelas", form.findViewById<TextView>(R.id.top_title).text)
        assertFalse("Kalkulus" in titles())
    }

    @Test
    fun `what was changed in a class comes back`() {
        val screen = timetable()
        app.setFull(true)
        screen.block("Statistika").performClick()
        screen.fillIn { copy(place = "Aula", note = long) }
        val opened = checkNotNull(screen.openedForm())
        val again = FormContract.requestOf(opened.intent)
        assertEquals("Aula", again.typed?.place)
        assertEquals("Ruang 305", again.form.place)

        app.setFull(false)
        val result = FormContract.resultOf(again.answer(checkNotNull(again.typed)))
        shadowOf(screen).receiveResult(opened.intent, Activity.RESULT_OK, result)
        waitUntil("it is saved") { runBlocking { app.store.agenda() }.events.any { it.place == "Aula" } }
    }

    @Test
    fun `what was changed in an entry comes back, and is saved when there is room again`() {
        val screen = agenda()
        val id = runBlocking { app.store.agenda() }.events.first { it.title == "Rapat himpunan" }.id
        ViewModelProvider(screen)[MainViewModel::class.java].open(id)
        waitUntil("the details are open") { screen.details()?.view?.isShown == true }
        app.setFull(true)
        screen.details()?.requireView()?.findViewById<View>(R.id.details_change)?.performClick()
        screen.fillIn { copy(title = "Rapat besar", note = long) }
        val opened = checkNotNull(screen.openedForm())
        val again = FormContract.requestOf(opened.intent)
        assertEquals(NO_ROOM, again.notice)
        assertEquals("Rapat himpunan", again.form.title)

        app.setFull(false)
        val form = Robolectric.buildActivity(FormActivity::class.java, opened.intent).setup().get()
        waitUntil("the form is filled") { form.words(R.id.form_save).isNotEmpty() }
        form.findViewById<View>(R.id.form_save).performClick()
        shadowOf(screen).receiveResult(opened.intent, Activity.RESULT_OK, shadowOf(form).resultIntent)
        waitUntil("it is saved") { "Rapat besar" in titles() }
        waitUntil("the details are closed") { screen.details() == null }
    }

    private fun AppCompatActivity.details() =
        supportFragmentManager.findFragmentByTag(DetailsSheet.TAG) as DetailsSheet?

    @Test
    fun `an undo that has no room says so`() {
        val old = Event(title = "Pameran", date = LocalDate.of(2027, 1, 20), note = long)
        Sample.save(app) { Changes(added = listOf(old)) }
        val screen = agenda()
        val model = ViewModelProvider(screen)[MainViewModel::class.java]
        val saved = runBlocking { app.store.agenda() }.events.first { it.title == "Pameran" }
        val written = Sample.save(app) { Changes(removed = listOf(saved)) }
        // What was deleted leaves room behind in the file, and something else takes that.
        val helper = EventStore::class.java.getDeclaredField("db").apply { isAccessible = true }.get(app.store)
        (helper as SQLiteOpenHelper).writableDatabase.execSQL("VACUUM")
        app.setFull(true)
        model.undo(written.version)
        waitForLine(screen.window.decorView, NO_ROOM)
        assertFalse("Pameran" in titles())
    }
}
