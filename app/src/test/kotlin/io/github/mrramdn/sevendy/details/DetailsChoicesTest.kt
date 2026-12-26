package io.github.mrramdn.sevendy.details

import android.app.Activity
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.view.children
import androidx.core.view.descendants
import androidx.lifecycle.ViewModelProvider
import com.google.android.material.button.MaterialButton
import io.github.mrramdn.sevendy.Pictures
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.Sample
import io.github.mrramdn.sevendy.SevendyApp
import io.github.mrramdn.sevendy.core.Changes
import io.github.mrramdn.sevendy.core.Event
import io.github.mrramdn.sevendy.core.Kind
import io.github.mrramdn.sevendy.core.Note
import io.github.mrramdn.sevendy.core.Priority
import io.github.mrramdn.sevendy.core.State
import io.github.mrramdn.sevendy.core.attendanceOf
import io.github.mrramdn.sevendy.course.CourseActivity
import io.github.mrramdn.sevendy.course.CourseContract
import io.github.mrramdn.sevendy.course.CourseViewModel
import io.github.mrramdn.sevendy.course.agenda
import io.github.mrramdn.sevendy.course.said
import io.github.mrramdn.sevendy.course.undo
import io.github.mrramdn.sevendy.main.MainActivity
import io.github.mrramdn.sevendy.main.MainViewModel
import io.github.mrramdn.sevendy.note.NoteContract
import io.github.mrramdn.sevendy.note.NoteRequest
import io.github.mrramdn.sevendy.setFull
import io.github.mrramdn.sevendy.ui.Said
import io.github.mrramdn.sevendy.waitForLine
import io.github.mrramdn.sevendy.waitUntil
import java.time.Duration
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
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What is chosen in the details with one tap: who was there, and how much a task matters. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "in-rID-w390dp-h848dp-xhdpi")
class DetailsChoicesTest {

    private val app = RuntimeEnvironment.getApplication() as SevendyApp

    @Before
    fun fill() = Sample.fillMidterm(app)

    private fun find(title: String, month: Int = 2, day: Int = 0): Event =
        agenda().events.first { it.title == title && (day == 0 || it.date == LocalDate.of(2027, month, day)) }

    private fun open(event: Event): MainActivity {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        ViewModelProvider(activity)[MainViewModel::class.java].open(event.id)
        waitUntil("the details are filled") {
            activity.sheet()?.view?.findViewById<TextView>(R.id.details_title)?.text?.isNotEmpty() == true
        }
        return activity
    }

    private fun MainActivity.sheet() = supportFragmentManager.findFragmentByTag(DetailsSheet.TAG) as DetailsSheet?
    private fun MainActivity.view(id: Int): View = checkNotNull(sheet()?.view?.findViewById(id))

    /** "Mata kuliah: Basis Data", for each row in sight. */
    private fun MainActivity.rows(): List<String> = (view(R.id.details_rows) as ViewGroup).children.map { row ->
        val (label, value) = listOf(R.id.details_row_label, R.id.details_row_value)
            .map { row.findViewById<TextView>(it).text }
        "$label: $value"
    }.toList()

    private fun MainActivity.row(label: String): View = (view(R.id.details_rows) as ViewGroup).children
        .single { it.findViewById<TextView>(R.id.details_row_label).text == label }

    private fun MainActivity.choices(id: Int): List<MaterialButton> =
        (view(id) as ViewGroup).children.map { it as MaterialButton }.toList()

    private fun MainActivity.choose(id: Int, words: String) = choices(id).single { it.text == words }.performClick()
    private fun MainActivity.chosen(id: Int): String = choices(id).single { it.isChecked }.text.toString()
    private fun MainActivity.state(): String = (view(R.id.details_state) as TextView).text.toString()
    private fun MainActivity.action(): String = (view(R.id.details_action) as TextView).text.toString()

    /** How high the sheet is after everything that waits was done. */
    private fun MainActivity.height(): Int {
        repeat(5) { shadowOf(Looper.getMainLooper()).idle() }
        return checkNotNull(sheet()?.view).height
    }

    @Test
    fun `a lecture that goes on`() {
        val activity = open(find("Statistika", day = 8))
        Pictures.save(activity, "details-going-light")
        assertEquals("Masuk", activity.chosen(R.id.details_presence))
        assertEquals(
            listOf("Catatan: Tulis catatan", "Mata kuliah: Statistika", "Setiap Senin: Sampai 25 April 2027"),
            activity.rows(),
        )
        assertEquals("" to "Tandai batal", activity.state() to activity.action())
        assertFalse(activity.view(R.id.details_priority_part).isShown)
    }

    @Test
    @Config(qualifiers = "+night")
    fun `a lecture that goes on in the dark`() =
        Pictures.save(open(find("Statistika", day = 8)), "details-going-dark")

    @Test
    fun `it is saved at the tap, nothing is said, and the sheet stays as high as it was`() {
        val activity = open(find("Basis Data", month = 1, day = 18))
        val height = activity.height()
        assertTrue("Mata kuliah: Basis Data, 2 dari 5 tidak masuk" in activity.rows())
        activity.choose(R.id.details_presence, "Tidak masuk")
        waitUntil("the row counts it") { "Mata kuliah: Basis Data, 3 dari 5 tidak masuk" in activity.rows() }
        assertEquals(State.MISSED, find("Basis Data", month = 1, day = 18).state)
        assertEquals("Tidak masuk", activity.chosen(R.id.details_presence))
        assertEquals(height, activity.height())
        // The choice says it already.
        assertEquals("Sudah lewat", activity.state())

        activity.choose(R.id.details_presence, "Masuk")
        waitUntil("it is taken back") { "Mata kuliah: Basis Data, 2 dari 5 tidak masuk" in activity.rows() }
        assertEquals(height, activity.height())
        assertNull(activity.said())
        assertNotNull(activity.sheet())
    }

    @Test
    fun `two quick taps end with the last one`() {
        val activity = open(find("Statistika", day = 8))
        activity.choose(R.id.details_presence, "Tidak masuk")
        activity.choose(R.id.details_presence, "Masuk")
        activity.choose(R.id.details_presence, "Tidak masuk")
        waitUntil("the row counts it") { "Mata kuliah: Statistika, 1 dari 6 tidak masuk" in activity.rows() }
        activity.height()
        assertEquals("Tidak masuk", activity.chosen(R.id.details_presence))
        assertEquals(State.MISSED, find("Statistika", day = 8).state)
    }

    @Test
    fun `a class that was missed`() = checkMissed("light")

    @Test
    @Config(qualifiers = "+night")
    fun `a class that was missed in the dark`() = checkMissed("dark")

    private fun checkMissed(name: String) {
        val activity = open(find("Basis Data", day = 1))
        Pictures.save(activity, "details-missed-$name")
        assertEquals("Tidak masuk", activity.chosen(R.id.details_presence))
        assertEquals("Sudah lewat", activity.state())
        val said = checkNotNull(activity.sheet()?.view as ViewGroup).descendants.filterIsInstance<TextView>()
            .filter { it.isShown && it.text.toString() == "Tidak masuk" }
        assertEquals(1, said.count())
    }

    @Test
    fun `the lecturer never came`() {
        for (day in listOf(18, 11)) {
            val activity = open(find("Basis Data", month = 1, day = day))
            assertEquals("Tandai batal", activity.action())
            activity.view(R.id.details_action).performClick()
            waitUntil("the sheet is closed") { activity.sheet() == null }
            waitUntil("it says so") { activity.said() == "Ditandai batal" }
            assertEquals(State.CANCELLED, find("Basis Data", month = 1, day = day).state)
        }
        val course = agenda().attendanceOf(find("Basis Data", day = 1), Sample.midterm)
        assertEquals("1 dari 3 tidak masuk", course?.words)
    }

    @Test
    fun `a class that is over and was cancelled by mistake comes back on the day it was held`() {
        // Still on the same day, when a cancelled class is not over for the lists.
        app.now = { LocalDate.of(2027, 2, 13).atTime(20, 0) }
        // This one had moved from Monday to Saturday.
        val held = find("Basis Data", day = 13)
        for (state in listOf(State.CANCELLED, State.ACTIVE)) {
            val activity = open(held)
            assertEquals(if (state == State.ACTIVE) "Tidak jadi batal" else "Tandai batal", activity.action())
            activity.view(R.id.details_action).performClick()
            waitUntil("it is $state") { find("Basis Data", day = 13).state == state }
        }
        assertEquals(held, find("Basis Data", day = 13).copy(savedAt = held.savedAt))
    }

    @Test
    fun `a class that was cancelled has no choice`() {
        val activity = open(find("IMK", month = 1, day = 21))
        Pictures.save(activity, "details-class-cancelled-light")
        assertFalse(activity.view(R.id.details_presence_part).isShown)
        assertEquals("Batal", activity.state())
        assertEquals(listOf("Mata kuliah: IMK"), activity.rows())
    }

    @Test
    fun `a class that is still to come has no choice yet, and gets it when it begins`() {
        val activity = open(find("Basis Data", day = 8))
        assertFalse(activity.view(R.id.details_presence_part).isShown)
        assertTrue(activity.rows().none { it.startsWith("Catatan") })
        app.now = { LocalDate.of(2027, 2, 8).atTime(13, 20) }
        waitUntil("it has begun") {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(1))
            activity.view(R.id.details_presence_part).isShown
        }
    }

    @Test
    fun `a moved class and a replacement can be missed too`() {
        val extra = find("Basis Data", month = 1, day = 25)
            .copy(id = 0, title = "Kelas pengganti", course = "Basis Data", date = LocalDate.of(2027, 2, 6))
        Sample.save(app) { Changes(added = listOf(extra)) }
        app.now = { LocalDate.of(2027, 2, 14).atTime(9, 0) }
        for (event in listOf(find("Basis Data", day = 13), find("Kelas pengganti"))) {
            val activity = open(event)
            activity.choose(R.id.details_presence, "Tidak masuk")
            waitUntil("it is saved") { agenda().events.single { it.id == event.id }.state == State.MISSED }
            assertEquals(event.date, agenda().events.single { it.id == event.id }.date)
            // Its ordinary day is of no use any more.
            assertEquals("Tandai batal", activity.action())
        }
    }

    @Test
    fun `the note of this lecture`() {
        val activity = open(find("Statistika", day = 1))
        assertTrue("Catatan: Bab 4: uji hipotesis" in activity.rows())
        repeat(2) { activity.row("Catatan").performClick() }
        val intent = shadowOf(activity).nextStartedActivityForResult.intent
        val note = runBlocking { app.store.notes() }.single { it.course == "Statistika" }
        assertEquals(NoteRequest(note.id, "Statistika", LocalDate.of(2027, 2, 1)), NoteRequest.from(intent))
        assertNull(shadowOf(activity).nextStartedActivityForResult)

        val version = checkNotNull(runBlocking { app.store.delete(note) })
        shadowOf(activity).receiveResult(intent, Activity.RESULT_OK, NoteContract.deleted(version))
        waitUntil("the sheet makes room for the line") { activity.sheet() == null }
        waitUntil("it says so") { activity.said() == "Catatan dihapus" }
        activity.undo()
        waitUntil("the note is back") { runBlocking { app.store.notes() }.any { it.id == note.id } }
    }

    @Test
    fun `a note with a very long first line does not fill the sheet`() {
        runBlocking {
            app.store.save(Note(text = "panjang ".repeat(500), course = "Statistika", date = LocalDate.of(2027, 2, 8)))
        }
        val activity = open(find("Statistika", day = 8))
        val value = activity.row("Catatan").findViewById<TextView>(R.id.details_row_value)
        activity.height()
        assertTrue("${value.lineCount}", value.height < 3 * value.lineHeight)
        assertTrue("${activity.row("Catatan").height}", activity.row("Catatan").height < 6 * value.lineHeight)
    }

    @Test
    fun `a class without an hour can be missed all day`() {
        val day = LocalDate.of(2027, 2, 8)
        val extra = Event(title = "Kelas pengganti", kind = Kind.CLASS, course = "Basis Data", date = day)
        Sample.save(app) { Changes(added = listOf(extra)) }
        app.now = { day.atStartOfDay() }
        val activity = open(find("Kelas pengganti"))
        assertEquals("" to "Tandai batal", activity.state() to activity.action())
        activity.choose(R.id.details_presence, "Tidak masuk")
        waitUntil("it is saved") { find("Kelas pengganti").state == State.MISSED }
        app.now = { day.plusDays(1).atStartOfDay() }
        waitUntil("the day is over") {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(1))
            activity.state() == "Sudah lewat"
        }
        assertEquals("Tidak masuk", activity.chosen(R.id.details_presence))
    }

    @Test
    fun `the row of the course leads to its page`() {
        val activity = open(find("UTS Basis Data"))
        repeat(2) { activity.row("Mata kuliah").performClick() }
        val intent = shadowOf(activity).nextStartedActivityForResult.intent
        assertEquals(CourseActivity::class.java.name, intent.component?.className)
        assertNull(shadowOf(activity).nextStartedActivityForResult)
        val page = Robolectric.buildActivity(CourseActivity::class.java, intent).setup().get()
        waitUntil("it is that course") { page.title == "Basis Data" }
        assertNotNull(ViewModelProvider(page)[CourseViewModel::class.java])

        // The course was deleted there, and with it nothing of this exam.
        val classId = agenda().timetable.classes.first { it.name == "Basis Data" }.id
        val written = Sample.save(app) { agenda().deletingClass(classId) }
        val line = CourseContract.closedAfter(Said(R.string.deleted, written.version))
        shadowOf(activity).receiveResult(intent, Activity.RESULT_OK, line)
        waitUntil("the screen below says it") { activity.said() == "Dihapus" }
        waitUntil("the sheet makes room for the line") { activity.sheet() == null }

        assertTrue(open(find("Rapat himpunan")).rows().none { it.startsWith("Mata kuliah") })
    }

    @Test
    @Config(qualifiers = "in-rID-w360dp-h640dp-xhdpi")
    fun `with another priority it reminds at other times, and does not jump`() {
        val activity = open(find("Tugas 3 Statistika"))
        val height = activity.height()
        assertEquals("Sedang", activity.chosen(R.id.details_priority))
        val times = mapOf(
            "Tinggi" to "Senin 19.00, Rabu 19.00, dan Kamis 20.00",
            "Rendah" to "Rabu 19.00",
            "Sedang" to "Rabu 19.00 dan Kamis 20.00",
        )
        for ((words, reminders) in times) {
            activity.choose(R.id.details_priority, words)
            waitUntil("it reminds at $reminders") { activity.rows().first() == "Pengingat: $reminders" }
            Pictures.save(activity, "details-priority-${words.lowercase()}-small")
            assertEquals(words, activity.chosen(R.id.details_priority))
            assertEquals(height, activity.height())
        }
        assertEquals(Priority.MEDIUM, find("Tugas 3 Statistika").priority)
        assertNull(activity.said())
    }

    @Test
    fun `a task with each priority`() {
        val tasks = mapOf("high" to "Laporan praktikum", "medium" to "Tugas 3 Statistika", "low" to "Makalah PBO")
        for ((priority, title) in tasks) {
            Pictures.save(open(find(title)), "details-task-$priority-light")
        }
    }

    @Test
    fun `a task that was not ticked off in time, and one that was`() {
        app.now = { LocalDate.of(2027, 2, 12).atTime(9, 0) }
        val late = open(find("Tugas 3 Statistika"))
        Pictures.save(late, "details-overdue-light")
        assertEquals("Sudah lewat batas" to "Tandai selesai", late.state() to late.action())
        assertTrue(late.view(R.id.details_priority_part).isShown)
        assertTrue(late.rows().none { it.startsWith("Pengingat") })

        val done = open(find("Tugas 2 Statistika"))
        assertFalse(done.view(R.id.details_priority_part).isShown)
        assertEquals("Sudah selesai" to "Belum selesai", done.state() to done.action())
    }

    @Test
    fun `a task that is due in an hour has no reminder left, whatever its priority`() {
        app.now = { LocalDate.of(2027, 2, 11).atTime(23, 30) }
        val activity = open(find("Tugas 3 Statistika"))
        assertEquals("Pengingat: Tidak ada lagi", activity.rows().first())
        activity.choose(R.id.details_priority, "Tinggi")
        waitUntil("it is saved") { find("Tugas 3 Statistika").priority == Priority.HIGH }
        activity.height()
        assertEquals("Pengingat: Tidak ada lagi", activity.rows().first())
    }

    @Test
    fun `an exam has neither`() {
        val activity = open(find("UTS Basis Data"))
        Pictures.save(activity, "details-uts-light")
        assertFalse(activity.view(R.id.details_presence_part).isShown)
        assertFalse(activity.view(R.id.details_priority_part).isShown)
        assertEquals("Mata kuliah: Basis Data, 2 dari 5 tidak masuk", activity.rows().first())
    }

    @Test
    fun `on a full phone it says so on the sheet, and the choice goes back`() {
        val activity = open(find("Statistika", day = 8))
        app.store.setFull(true)
        // A mark is one small row, so what is left in the last page has to be filled first.
        val filler = find("Rapat himpunan").copy(id = 0, date = LocalDate.of(2027, 6, 1))
        val left = generateSequence {
            runCatching { Sample.save(app) { Changes(added = listOf(filler)) } }.getOrNull()
        }
        assertTrue(left.count() < 1_000)
        activity.choose(R.id.details_presence, "Tidak masuk")
        val rows = activity.view(R.id.details_rows)
        waitForLine(rows, "Belum tersimpan. Ruang penyimpanan ponselmu penuh.")
        assertEquals("Masuk", activity.chosen(R.id.details_presence))
        Pictures.save(activity, "details-full-light")
    }

    @Test
    fun `an entry that disappears at the same moment`() {
        val event = find("Tugas 3 Statistika")
        val activity = open(event)
        runBlocking { app.store.apply(Changes(removed = listOf(event))) }
        activity.choose(R.id.details_priority, "Tinggi")
        waitUntil("the sheet is closed") { activity.sheet() == null }
        waitUntil("it says so") { activity.said() == "Jadwal itu sudah dihapus." }
    }

    @Test
    fun `with text twice as large`() {
        RuntimeEnvironment.setFontScale(2f)
        for ((title, day, name) in listOf(Triple("Statistika", 8, "going"), Triple("Tugas 3 Statistika", 11, "task"))) {
            val activity = open(find(title, day = day))
            Pictures.save(activity, "details-$name-large")
            (activity.view(R.id.details_rows).parent.parent as View).scrollBy(0, 10_000)
            Pictures.save(activity, "details-$name-large-end")
        }
    }

    @Test
    @Config(qualifiers = "w320dp-h568dp-xhdpi")
    fun `on the smallest phone`() {
        Pictures.save(open(find("Statistika", day = 1)), "details-over-smallest")
        Pictures.save(open(find("Laporan praktikum")), "details-task-smallest")
    }

    @Test
    @Config(qualifiers = "in-rID-w848dp-h390dp-land-xhdpi")
    fun `on a phone on its side`() {
        val start = LocalTime.of(9, 20)
        val event = find("Statistika", day = 8)
        assertEquals(start, event.start)
        Pictures.save(open(event), "details-going-land")
    }
}
