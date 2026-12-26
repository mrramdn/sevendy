package io.github.mrramdn.sevendy.course

import android.app.Activity
import android.os.Bundle
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.children
import androidx.core.view.descendants
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.Sample
import io.github.mrramdn.sevendy.SevendyApp
import io.github.mrramdn.sevendy.core.EventForm
import io.github.mrramdn.sevendy.core.Kind
import io.github.mrramdn.sevendy.core.Note
import io.github.mrramdn.sevendy.core.State
import io.github.mrramdn.sevendy.details.DetailsSheet
import io.github.mrramdn.sevendy.form.FormContract
import io.github.mrramdn.sevendy.form.FormEnd
import io.github.mrramdn.sevendy.form.answer
import io.github.mrramdn.sevendy.main.Place
import io.github.mrramdn.sevendy.main.list
import io.github.mrramdn.sevendy.main.openAt
import io.github.mrramdn.sevendy.note.NoteActivity
import io.github.mrramdn.sevendy.note.NoteContract
import io.github.mrramdn.sevendy.note.NoteRequest
import io.github.mrramdn.sevendy.timetable.TimetableActivity
import io.github.mrramdn.sevendy.ui.BlockView
import io.github.mrramdn.sevendy.waitUntil
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What a student does on the page of a course. It is Monday 8 February 2027, in the sixth week. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "in-rID-w390dp-h848dp-xhdpi")
class CourseScreenTest {

    private val app = RuntimeEnvironment.getApplication() as SevendyApp

    private fun jan(day: Int) = LocalDate.of(2027, 1, day)
    private fun feb(day: Int) = LocalDate.of(2027, 2, day)
    private fun stateOf(course: String, day: LocalDate): State = session(course, day).state

    private fun CourseActivity.waitForWords(words: String) =
        waitUntil("the page says $words") { words in words() }

    @Test
    fun `a tap marks a class as missed, and another one takes that back`() {
        Sample.fillMidterm(app)
        val screen = openCourse("Basis Data")
        assertTrue(screen.words().toString(), "2 dari 5 tidak masuk" in screen.words())
        screen.square("18 Jan").performClick()
        screen.waitForWords("3 dari 5 tidak masuk")
        assertEquals(State.MISSED, stateOf("Basis Data", jan(18)))
        assertEquals("Ditandai tidak masuk", screen.said())

        screen.square("18 Jan").performClick()
        screen.waitForWords("2 dari 5 tidak masuk")
        waitUntil("it says so") { screen.said() == "Ditandai masuk" }
        assertEquals(State.ACTIVE, stateOf("Basis Data", jan(18)))

        screen.undo()
        screen.waitForWords("3 dari 5 tidak masuk")
    }

    @Test
    fun `a class that moved stays where it is when it is marked`() {
        Sample.fillMidterm(app)
        app.now = { feb(14).atTime(9, 0) }
        val screen = openCourse("Basis Data")
        assertFalse("15 Feb" in screen.squares())
        for (state in listOf(State.MISSED, State.ACTIVE)) {
            screen.square("13 Feb").performClick()
            waitUntil("it is $state") { stateOf("Basis Data", feb(13)) == state }
            assertEquals(LocalTime.of(13, 0), session("Basis Data", feb(13)).start)
            waitUntil("the square shows it") {
                screen.square("13 Feb").state() == if (state == State.MISSED) "tidak masuk" else "masuk"
            }
        }
    }

    @Test
    fun `a replacement is one of the classes`() {
        Sample.fill(app)
        app.now = { jan(6).atTime(9, 0) }
        val screen = openCourse("Basis Data")
        assertEquals(listOf("4 Jan", "5 Jan", "11 Jan"), screen.squares().take(3))
        screen.square("5 Jan").performClick()
        screen.waitForWords("1 dari 2 tidak masuk")
        assertEquals(State.MISSED, stateOf("Kelas pengganti Basis Data", jan(5)))
    }

    @Test
    fun `what was cancelled or is still to come does nothing, and is no button`() {
        Sample.fillMidterm(app)
        val screen = openCourse("IMK")
        val squares = mapOf("21 Jan" to "batal", "11 Feb" to "batal", "18 Feb" to "belum mulai", "28 Jan" to "masuk")
        for ((date, state) in squares) {
            val square = screen.square(date)
            assertEquals(state, square.state())
            assertEquals(date == "28 Jan", square.isClickable)
            assertEquals(date == "28 Jan", square.accessibilityClassName == Button::class.java.name)
        }
        assertEquals("Kamis 21 Januari", screen.square("21 Jan").contentDescription)
        val before = agenda()
        screen.square("21 Jan").performClick()
        screen.square("18 Feb").performClick()
        repeat(20) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5) }
        assertEquals(before, agenda())
        assertNull(screen.said())
    }

    /** What a screen reader says that a tap does. */
    private fun View.tapDoes(): String? = createAccessibilityNodeInfo().actionList
        .find { it.id == AccessibilityNodeInfo.ACTION_CLICK }?.label?.toString()

    @Test
    fun `a screen reader hears what a tap does, and no longer after the class was cancelled`() {
        Sample.fillMidterm(app)
        val screen = openCourse("Basis Data")
        assertEquals("tandai masuk", screen.square("1 Feb").tapDoes())
        assertEquals("tandai tidak masuk", screen.square("25 Jan").tapDoes())
        Sample.save(app) { agenda().run { cancelling(session("Basis Data", jan(25))) } }
        waitUntil("it is cancelled") { screen.square("25 Jan").state() == "batal" }
        assertNull(screen.square("25 Jan").tapDoes())
    }

    @Test
    fun `only the date of today stands out, and a screen reader hears that it is today`() {
        Sample.fillMidterm(app)
        val screen = openCourse("Basis Data")
        val bold = ResourcesCompat.getFont(app, R.font.semibold)
        assertEquals(listOf("8 Feb"), screen.squares().filter { screen.square(it).typeface == bold })
        assertEquals("Senin 8 Februari, hari ini", screen.square("8 Feb").contentDescription)
        assertEquals("Senin 11 Januari", screen.square("11 Jan").contentDescription)
    }

    @Test
    fun `quick taps on several dates are all saved, and two on the same one count once`() {
        Sample.fillMidterm(app)
        val screen = openCourse("Basis Data")
        for (date in listOf("4 Jan", "18 Jan", "18 Jan", "25 Jan", "1 Feb")) screen.square(date).performClick()
        screen.waitForWords("4 dari 5 tidak masuk")
        assertEquals(State.ACTIVE, stateOf("Basis Data", feb(1)))
    }

    @Test
    fun `the line of a quick second tap is still there after memory was cleaned up`() {
        Sample.fillMidterm(app)
        val screen = openCourse("Basis Data")
        screen.square("18 Jan").performClick()
        waitUntil("the first line is there") { screen.said() == "Ditandai tidak masuk" }
        screen.square("18 Jan").performClick()
        // It waits until the first one has slid away, and in that time nothing but the library knows it.
        waitUntil("it is saved") { stateOf("Basis Data", jan(18)) == State.ACTIVE }
        for (step in 1..300) {
            if (screen.said() == "Ditandai masuk") return
            System.gc()
            shadowOf(Looper.getMainLooper()).runOneTask()
        }
        fail("The second line was lost, and with it the way back")
    }

    @Test
    fun `the end of a class while the page is open`() {
        Sample.fillMidterm(app)
        val screen = openCourse("Statistika")
        assertEquals("sedang berlangsung", screen.square("8 Feb").state())
        assertTrue(screen.square("8 Feb").isClickable)
        app.now = { feb(8).atTime(11, 0) }
        waitUntil("it is over") {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(1))
            screen.square("8 Feb").state() == "masuk"
        }
        screen.square("8 Feb").performClick()
        screen.waitForWords("1 dari 6 tidak masuk")
    }

    @Test
    fun `it says how to mark a class until somebody has done it`() {
        Sample.fill(app)
        val how = "Ketuk tanggal kalau kamu tidak masuk."
        // Nothing of it was held yet, so there is nothing to tap, and "Beranda" goes on explaining it.
        val early = openCourse("IMK").words()
        assertTrue("Kelas yang sudah mulai bisa ditandai tidak masuk di sini." in early)
        assertFalse(how in early)
        assertFalse(app.choices.knowsCourses)

        val screen = openCourse("Statistika")
        assertTrue(how in screen.words())
        assertTrue(app.choices.knowsCourses)
        screen.square("4 Jan").performClick()
        waitUntil("the line is gone") { how !in screen.words() }
        screen.undo()
        waitUntil("it is taken back") { stateOf("Statistika", jan(4)) == State.ACTIVE }
        assertFalse(how in openCourse("Statistika").words())
    }

    private fun addThursday() = Sample.save(app) {
        val thursday = EventForm(
            kind = Kind.CLASS, title = "Basis Data", start = LocalTime.of(7, 20), end = LocalTime.of(9, 0),
            place = "Lab 2", isWeekly = true, weekdays = setOf(DayOfWeek.THURSDAY),
        )
        agenda().adding(thursday, jan(4))
    }

    @Test
    fun `a course with two classes a week and a break`() {
        Sample.fillMidterm(app)
        addThursday()
        val screen = openCourse("Basis Data")
        val classes = listOf("Senin 13.20 sampai 15.00, Ruang 401", "Kamis 07.20 sampai 09.00, Lab 2")
        assertEquals(classes, screen.words().subList(1, 3))
        assertEquals(listOf("4 Jan", "7 Jan", "11 Jan"), screen.squares().take(3))
        // The weeks of the exams have no classes.
        assertEquals("15 Mar", screen.squares()[screen.squares().indexOf("25 Feb") + 1])

        // Nobody knows which of the two is meant.
        screen.tap(R.id.course_change)
        val opened = shadowOf(screen).nextStartedActivity
        assertEquals(TimetableActivity::class.java.name, opened.component?.className)
    }

    @Test
    fun `without one of its two classes the page stays, and without both it closes`() {
        Sample.fillMidterm(app)
        addThursday()
        val screen = openCourse("Basis Data")
        val (first, second) = agenda().timetable.classes.filter { it.name == "Basis Data" }.map { it.id }
        Sample.save(app) { agenda().deletingClass(first) }
        screen.waitForWords("Kamis 07.20 sampai 09.00, Lab 2")
        Sample.save(app) { agenda().deletingClass(second) }
        waitUntil("the page is closed") { screen.isFinishing }
        assertEquals(Activity.RESULT_CANCELED, shadowOf(screen).resultCode)
    }

    @Test
    fun `a class that changes halfway says from when, and both parts can be changed`() {
        Sample.fillMidterm(app)
        val session = session("Basis Data", feb(22))
        val friday = agenda().formFor(session).run {
            copy(isWeekly = true, weekdays = setOf(DayOfWeek.FRIDAY), date = feb(26), place = "Ruang 512")
        }
        Sample.save(app) { agenda().changing(session, friday) }
        val screen = openCourse("Basis Data")
        val classes = listOf(
            "Senin 13.20 sampai 15.00, Ruang 401. Sampai 21 Februari",
            "Jumat 13.20 sampai 15.00, Ruang 512. Mulai 22 Februari",
        )
        assertEquals(classes, screen.words().subList(1, 3))
        screen.tap(R.id.course_change)
        assertEquals(TimetableActivity::class.java.name, shadowOf(screen).nextStartedActivity.component?.className)
    }

    @Test
    fun `a course that gets another name here keeps its page and its notes`() {
        Sample.fillMidterm(app)
        val screen = openCourse("Basis Data")
        repeat(2) { screen.tap(R.id.course_change) }
        val request = screen.answerForm { it.answer(it.form.copy(title = "Basis Data Lanjut", place = "Aula")) }
        assertEquals("Basis Data", request.form.title)
        assertEquals("Ubah kelas" to "Hapus kelas", app.getString(request.title) to request.delete?.let(app::getString))
        assertNull(shadowOf(screen).nextStartedActivityForResult)
        screen.waitForWords("Basis Data Lanjut")
        assertTrue("Senin 13.20 sampai 15.00, Aula" in screen.words())
        assertTrue("Aturan kelas" in screen.words())
        assertFalse(screen.isFinishing)

        waitUntil("it can be taken back") { screen.said() == "Tersimpan" }
        screen.undo()
        screen.waitForWords("Basis Data")
    }

    @Test
    fun `a course that is deleted here can still come back on the screen below`() {
        Sample.fillMidterm(app)
        val home = openAt(Place.HOME)
        waitUntil("the course is in the list") {
            home.list().scrollToPosition(checkNotNull(home.list().adapter).itemCount - 1)
            home.course("Basis Data") != null
        }
        checkNotNull(home.course("Basis Data")).performClick()
        val opened = shadowOf(home).nextStartedActivityForResult.intent
        assertEquals(CourseActivity::class.java.name, opened.component?.className)

        val screen = Robolectric.buildActivity(CourseActivity::class.java, opened).setup().get()
        screen.waitUntilFilled()
        screen.tap(R.id.course_change)
        screen.answerForm { it.answer(end = FormEnd.DELETE) }
        waitUntil("the page is closed") { screen.isFinishing }

        shadowOf(home).receiveResult(opened, shadowOf(screen).resultCode, shadowOf(screen).resultIntent)
        waitUntil("the screen below says it") { home.said() == "Dihapus" }
        home.undo()
        waitUntil("the course is back") { agenda().timetable.classes.any { it.name == "Basis Data" } }
        assertEquals(State.MISSED, stateOf("Basis Data", jan(11)))
    }

    private fun Activity.course(name: String): View? =
        (window.decorView as ViewGroup).descendants.filterIsInstance<CourseBlockView>()
            .find { it.contentDescription.startsWith(name) }

    @Test
    fun `a new task is about this course, and so is the one after it`() {
        Sample.fillMidterm(app)
        val screen = openCourse("Basis Data")
        repeat(2) { screen.tap(R.id.course_add_task) }
        val request = screen.answerForm {
            it.answer(it.form.copy(title = "ERD", date = feb(9)), FormEnd.SAVE_AND_MORE)
        }
        assertEquals(EventForm(kind = Kind.DEADLINE, course = "Basis Data"), request.form)
        assertEquals("Tambah tugas", app.getString(request.title))
        screen.waitForWords("ERD")
        val next = screen.answerForm { it.answer(it.form.copy(title = "Normalisasi", date = feb(10))) }
        assertEquals(EventForm(kind = Kind.DEADLINE, course = "Basis Data"), next.form)
        assertEquals("“ERD” tersimpan", next.notice)
        screen.waitForWords("Normalisasi")
    }

    private fun CourseActivity.openedNote(): NoteRequest? =
        shadowOf(this).nextStartedActivityForResult?.intent?.let {
            assertEquals(NoteActivity::class.java.name, it.component?.className)
            NoteRequest.from(it)
        }

    @Test
    fun `a new note belongs to the lecture that goes on, or else to today`() {
        Sample.fillMidterm(app)
        val screen = openCourse("Statistika")
        assertEquals("Tulis catatan", (screen.findViewById<TextView>(R.id.course_write_note)).text.toString())
        repeat(2) { screen.tap(R.id.course_write_note) }
        assertEquals(NoteRequest(0, "Statistika", feb(8)), screen.openedNote())
        assertNull(screen.openedNote())

        // The lecture has its note now, and that one opens again.
        val note = runBlocking { app.store.save(Note(text = "Regresi", course = "Statistika", date = feb(8))) }
        val again = openCourse("Statistika")
        assertEquals("Buka catatan", (again.findViewById<TextView>(R.id.course_write_note)).text.toString())
        again.tap(R.id.course_write_note)
        assertEquals(note?.id, again.openedNote()?.id)

        // Also in the evening, when nothing goes on any more.
        app.now = { feb(8).atTime(20, 0) }
        val evening = openCourse("Statistika")
        assertEquals("Buka catatan", (evening.findViewById<TextView>(R.id.course_write_note)).text.toString())
        evening.tap(R.id.course_write_note)
        assertEquals(note?.id, evening.openedNote()?.id)

        val other = openCourse("Pemweb")
        other.tap(R.id.course_write_note)
        assertEquals(NoteRequest(0, "Pemweb", feb(8)), other.openedNote())
    }

    @Test
    fun `a note opens, and when it was deleted there it can come back`() {
        Sample.fillMidterm(app)
        val screen = openCourse("Basis Data")
        val block = screen.list.children.last()
        block.performClick()
        val intent = shadowOf(screen).nextStartedActivityForResult.intent
        val note = runBlocking { app.store.notes() }.single { it.course == "Basis Data" }
        assertEquals(note.id, NoteRequest.from(intent).id)

        val version = checkNotNull(runBlocking { app.store.delete(note) })
        shadowOf(screen).receiveResult(intent, Activity.RESULT_OK, NoteContract.deleted(version))
        waitUntil("it says so") { screen.said() == "Catatan dihapus" }
        assertFalse("Catatan" in screen.words())
        screen.undo()
        screen.waitForWords("Aturan kelas")
    }

    private fun CourseActivity.block(title: String): BlockView =
        list.children.filterIsInstance<BlockView>().single { it.contentDescription.startsWith(title) }

    private fun CourseActivity.sheet() = supportFragmentManager.findFragmentByTag(DetailsSheet.TAG) as DetailsSheet?

    @Test
    fun `what is to be remembered opens its details, and a task is ticked off`() {
        Sample.fillMidterm(app)
        val screen = openCourse("Statistika")
        screen.block("Tugas 3 Statistika").performClick()
        waitUntil("the details are there") {
            screen.sheet()?.view?.findViewById<TextView>(R.id.details_title)?.text?.isNotEmpty() == true
        }
        val rows = checkNotNull(screen.sheet()?.view?.findViewById<View>(R.id.details_rows))
        val words = (rows as ViewGroup).descendants.filterIsInstance<TextView>().map { "${it.text}" }
        assertTrue("Pengingat" in words)
        assertFalse("its own page lies below it", "Mata kuliah" in words)
        checkNotNull(screen.sheet()).dismiss()
        waitUntil("the sheet is closed") { screen.sheet() == null }

        repeat(2) { screen.block("Tugas 3 Statistika").findViewById<View>(R.id.block_check).performClick() }
        waitUntil("it is done") { stateOf("Tugas 3 Statistika", feb(11)) == State.DONE }
        waitUntil("it says so") { screen.said() == "Ditandai selesai" }
        // Nothing is left to be remembered.
        waitUntil("the part is gone") { "Perlu diingat" !in screen.words() }
    }

    @Test
    fun `the details are still open after the phone was turned`() {
        Sample.fillMidterm(app)
        val phone = startCourse("Statistika")
        phone.get().block("Tugas 3 Statistika").performClick()
        waitUntil("the sheet is there") { phone.get().sheet() != null }
        val screen = phone.recreate().get()
        waitUntil("the details are there") {
            screen.sheet()?.view?.findViewById<View>(R.id.details_action)?.isShown == true
        }
        checkNotNull(screen.sheet()?.view?.findViewById<View>(R.id.details_action)).performClick()
        waitUntil("it is done") { stateOf("Tugas 3 Statistika", feb(11)) == State.DONE }
        waitUntil("it says so") { screen.said() == "Ditandai selesai" }
    }

    @Test
    fun `a class without an end and without a room`() {
        Sample.fillMidterm(app)
        val form = EventForm(
            kind = Kind.CLASS, title = "Seminar", start = LocalTime.of(10, 0), isWeekly = true,
            weekdays = setOf(DayOfWeek.MONDAY),
        )
        Sample.save(app) { agenda().adding(form, jan(4)) }
        val screen = openCourse("Seminar")
        assertTrue(screen.words().toString(), "Senin 10.00" in screen.words())
        assertEquals("sedang berlangsung", screen.square("8 Feb").state())
    }

    @Test
    fun `the main button says what it does before the course is read`() {
        Sample.fillMidterm(app)
        val id = agenda().timetable.classes.first { it.name == "Basis Data" }.id
        val screen = Robolectric.buildActivity(CourseActivity::class.java, CourseActivity.intent(app, id)).create()
        assertEquals("Tulis catatan", "${screen.get().findViewById<TextView>(R.id.course_write_note).text}")
    }

    @Test
    fun `a cancelled class from the sheet is cancelled on the page`() {
        Sample.fillMidterm(app)
        val screen = openCourse("Basis Data")
        screen.block("Basis Data").performClick()
        waitUntil("the details are there") {
            screen.sheet()?.view?.findViewById<View>(R.id.details_action)?.isShown == true
        }
        checkNotNull(screen.sheet()?.view?.findViewById<View>(R.id.details_action)).performClick()
        waitUntil("the class is back on its own day") { "15 Feb" in screen.squares() }
        waitUntil("the page says it") { screen.said() == "Sudah kembali ke jadwal biasa" }
    }

    @Test
    fun `the phone is turned, and the app was closed behind the form`() {
        Sample.fillMidterm(app)
        val turned = startCourse("Basis Data").recreate().get()
        turned.waitUntilFilled()
        turned.tap(R.id.course_change)
        val started = shadowOf(turned).nextStartedActivityForResult
        assertNotNull(started)

        val before = startCourse("Basis Data")
        before.get().tap(R.id.course_change)
        val form = shadowOf(before.get()).nextStartedActivityForResult
        val state = Bundle()
        before.pause().stop().saveInstanceState(state).destroy()
        val screen = Robolectric.buildActivity(CourseActivity::class.java, before.intent).setup(state).get()
        val request = FormContract.requestOf(form.intent)
        val answer = FormContract.resultOf(request.answer(request.form.copy(place = "Aula")))
        screen.activityResultRegistry.dispatchResult(form.requestCode, Activity.RESULT_OK, answer)
        screen.waitForWords("Senin 13.20 sampai 15.00, Aula")
    }

    @Test
    fun `the name moves into the bar when it is scrolled away`() {
        Sample.fillMidterm(app)
        addThursday()
        RuntimeEnvironment.setFontScale(1.3f)
        val screen = openCourse("Basis Data")
        val bar: TextView = screen.findViewById(R.id.top_title)
        assertEquals("", bar.text.toString())
        screen.list.scrollBy(0, 1_000)
        assertEquals("Basis Data", bar.text.toString())
        screen.list.scrollBy(0, -2_000)
        assertEquals("", bar.text.toString())
    }
}
