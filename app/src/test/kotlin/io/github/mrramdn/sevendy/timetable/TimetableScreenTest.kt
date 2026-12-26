package io.github.mrramdn.sevendy.timetable

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Outline
import android.graphics.Rect
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.ListView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.graphics.createBitmap
import io.github.mrramdn.sevendy.Flaws
import io.github.mrramdn.sevendy.NO_APP
import io.github.mrramdn.sevendy.Pictures
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.Sample
import io.github.mrramdn.sevendy.SevendyApp
import io.github.mrramdn.sevendy.core.EventForm
import io.github.mrramdn.sevendy.core.Kind
import io.github.mrramdn.sevendy.core.State
import io.github.mrramdn.sevendy.core.Term
import io.github.mrramdn.sevendy.form.FormContract
import io.github.mrramdn.sevendy.form.FormEnd
import io.github.mrramdn.sevendy.form.Weekly
import io.github.mrramdn.sevendy.form.answer
import io.github.mrramdn.sevendy.sheet.SheetActivity
import io.github.mrramdn.sevendy.waitForLine
import io.github.mrramdn.sevendy.waitUntil
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "in-rID-w390dp-h848dp-xhdpi")
class TimetableScreenTest {

    private val app = RuntimeEnvironment.getApplication() as SevendyApp

    @Test
    fun `the timetable`() {
        fill()
        val screen = open()
        assertEquals("4 Januari sampai 25 April 2027", screen.note(R.id.timetable_term))
        assertEquals("1 sampai 13 Maret", screen.note(R.id.timetable_breaks))
        Pictures.save(screen, "timetable-light")
    }

    @Test
    @Config(qualifiers = "+night")
    fun `the timetable in the dark`() {
        fill()
        Pictures.save(open(), "timetable-dark")
    }

    @Test
    @Config(qualifiers = "in-rID-w848dp-h390dp-land-xhdpi")
    fun `the timetable on a phone on its side`() {
        fill()
        Pictures.save(open(), "timetable-land")
    }

    @Test
    fun `the timetable with large text`() {
        RuntimeEnvironment.setFontScale(2f)
        fill()
        Pictures.save(open(), "timetable-large")
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-xhdpi")
    fun `the timetable on a small phone`() {
        fill()
        Pictures.save(open(), "timetable-small")
    }

    @Test
    fun `the empty timetable`() {
        app.now = { Sample.now }
        val screen = open()
        assertFalse(screen.list.isShown)
        assertEquals("Foto atau teks", screen.words(R.id.timetable_main))
        Pictures.save(screen, "timetable-empty-light")
    }

    @Test
    fun `with only a training of your own there is no term, and the classes can still come`() {
        app.now = { Sample.now }
        val training = EventForm(
            title = "Latihan futsal", isWeekly = true, weekdays = setOf(DayOfWeek.SATURDAY),
            start = LocalTime.of(16, 0),
        )
        Sample.save(app) { agenda().adding(training, Sample.now.toLocalDate()) }
        val screen = open()
        assertNull(screen.findViewById(R.id.timetable_term))
        assertEquals(
            listOf("Latihan futsal, 16.00, Sampai 4 Januari 2028"),
            screen.list.blocks().map { it.contentDescription.toString() },
        )
        assertEquals("Foto atau teks", screen.words(R.id.timetable_main))
        Pictures.save(screen, "timetable-own-light")
    }

    @Test
    fun `the classes of the term before are gone once there are new ones`() {
        fill(breaks = emptyList())
        app.now = { LocalDate.of(2027, 8, 30).atTime(9, 0) }
        val screen = open()
        assertEquals(7, screen.list.blocks().size)
        screen.tap("Tambah kelas")
        val calculus = EventForm(
            kind = Kind.CLASS, title = "Kalkulus Lanjut", isWeekly = true, weekdays = setOf(DayOfWeek.MONDAY),
            start = LocalTime.of(9, 20),
        )
        screen.answer { it.answer(calculus) }
        waitUntil("only the new one is there") { screen.list.blocks().size == 1 }
        assertEquals("30 Agustus sampai 19 Desember 2027", screen.note(R.id.timetable_term))
        assertFalse(screen.findViewById<View>(R.id.timetable_over).isShown)
        assertEquals("Tambah kelas", screen.words(R.id.timetable_main))
        assertEquals(8, agenda().timetable.classes.size)
    }

    @Test
    fun `a class that changes halfway the term`() {
        fill()
        val agenda = agenda()
        val session = agenda.events.first { it.title == "Basis Data" && it.date == LocalDate.of(2027, 1, 18) }
        val form = agenda.formFor(session).copy(isWeekly = true, weekdays = setOf(DayOfWeek.TUESDAY))
        Sample.save(app) { agenda.changing(session, form) }
        val screen = open()
        val basdat = screen.list.blocks().map { it.contentDescription.toString() }.filter { "Basis Data" in it }
        assertEquals(
            listOf(
                "Basis Data, 13.20 sampai 15.00, Ruang 401, Sampai 17 Januari",
                "Basis Data, 13.20 sampai 15.00, Ruang 401, Mulai 18 Januari",
            ),
            basdat,
        )
        Pictures.save(screen, "timetable-changed-light")
    }

    @Test
    fun `after the term the same classes can be held once more, and the old ones stay`() {
        fill(breaks = emptyList())
        app.now = { LocalDate.of(2027, 8, 20).atTime(9, 0) }
        val screen = open()
        assertEquals("Berakhir 25 April 2027", screen.note(R.id.timetable_term))
        assertTrue(screen.findViewById<View>(R.id.timetable_over).isShown)
        assertEquals("Foto atau teks", screen.words(R.id.timetable_main))
        Pictures.save(screen, "timetable-over-light")

        val question = screen.askAboutTerm()
        assertEquals(listOf("Kuliahnya masih lanjut", "Semester baru, 7 kelas yang sama"), question.ways)
        Pictures.save(screen, "timetable-term-over-light")
        question.choose("Semester baru, 7 kelas yang sama")
        Pictures.save(screen, "timetable-next-term-light")
        val next = Term(LocalDate.of(2027, 8, 30), LocalDate.of(2027, 12, 19))
        screen.pick(next.firstDay, next.lastDay)
        waitUntil("the term is new") { agenda().timetable.term == next }
        waitUntil("it is shown") { screen.note(R.id.timetable_term) == "30 Agustus sampai 19 Desember 2027" }
        assertEquals(14, agenda().timetable.classes.size)
        assertEquals(7, screen.list.blocks().size)
    }

    private fun missed(): Int = agenda().events.count { it.state == State.MISSED }

    @Test
    fun `when the lectures go on after the last day, what was missed stays`() {
        Sample.fillMidterm(app)
        app.now = { LocalDate.of(2027, 4, 26).atTime(8, 0) }
        val screen = open()
        screen.askAboutTerm().choose("Kuliahnya masih lanjut")
        screen.pick(LocalDate.of(2027, 5, 9))
        waitUntil("it goes on") { screen.note(R.id.timetable_term) == "4 Januari sampai 9 Mei 2027" }
        assertEquals(3, missed())
        assertEquals(7, agenda().timetable.classes.size)
    }

    /** The calendar for a period forgets its first day at the first tap, and everything before the tapped one. */
    @Test
    fun `the days of a term that goes on are picked one at a time`() {
        Sample.fillMidterm(app)
        val controller = Robolectric.buildActivity(TimetableActivity::class.java).setup()
        waitUntil("the classes are shown") { controller.get().list.blocks().isNotEmpty() }
        val question = controller.get().askAboutTerm()
        assertEquals(listOf("Hari pertama kuliah", "Hari terakhir kuliah"), question.ways)
        Pictures.save(controller.get(), "timetable-term-light")
        question.choose("Hari terakhir kuliah")
        Pictures.save(controller.get(), "timetable-last-day-light")
        controller.recreate()
        val screen = controller.get()
        screen.pick(LocalDate.of(2027, 5, 9))
        waitUntil("it is longer") { screen.note(R.id.timetable_term) == "4 Januari sampai 9 Mei 2027" }

        screen.askAboutTerm().choose("Hari pertama kuliah")
        screen.pick(LocalDate.of(2026, 12, 28))
        val term = Term(LocalDate.of(2026, 12, 28), LocalDate.of(2027, 5, 9))
        waitUntil("it is longer at the other end too") { agenda().timetable.term == term }
        assertEquals(3, missed())
    }

    @Test
    fun `the question about the term survives turning the phone`() {
        Sample.fillMidterm(app)
        val controller = Robolectric.buildActivity(TimetableActivity::class.java).setup()
        waitUntil("the classes are shown") { controller.get().list.blocks().isNotEmpty() }
        controller.get().askAboutTerm()
        controller.recreate()
        controller.get().question().choose("Hari terakhir kuliah")
        controller.get().pick(LocalDate.of(2027, 5, 9))
        waitUntil("it is longer") { agenda().timetable.term?.lastDay == LocalDate.of(2027, 5, 9) }
    }

    @Test
    fun `after the term with large text`() {
        RuntimeEnvironment.setFontScale(2f)
        fill(breaks = emptyList())
        app.now = { LocalDate.of(2027, 8, 20).atTime(9, 0) }
        val screen = open()
        Pictures.save(screen, "timetable-over-large")
        screen.askAboutTerm()
        Pictures.save(screen, "timetable-term-over-large")
    }

    @Test
    @Config(qualifiers = "+night")
    fun `the question about a term that goes on in the dark`() {
        Sample.fillMidterm(app)
        val screen = open()
        screen.askAboutTerm()
        Pictures.save(screen, "timetable-term-dark")
    }

    @Test
    fun `in the first weeks both days of the term are picked at once`() {
        fill()
        val screen = open()
        screen.findViewById<View>(R.id.timetable_term).performClick()
        idle()
        Pictures.save(screen, "timetable-picker-light")
    }

    @Test
    fun `a tap on a class opens the form with it`() {
        fill()
        val screen = open()
        screen.block("Basis Data").performClick()
        val request = screen.answer { it.answer(it.form.copy(place = "Ruang 512")) }

        assertEquals("Basis Data", request.form.title)
        assertEquals(Weekly.ALWAYS, request.weekly)
        assertFalse(request.isNew)
        assertEquals(R.string.timetable_delete_class, request.delete)
        waitUntil("the class is changed") {
            agenda().timetable.classes.single { it.name == "Basis Data" }.place == "Ruang 512"
        }
    }

    @Test
    fun `the form still knows its class after a restart by the system`() {
        fill()
        val before = Robolectric.buildActivity(TimetableActivity::class.java).setup()
        waitUntil("the classes are shown") { before.get().list.blocks().isNotEmpty() }
        before.get().block("Statistika").performClick()
        val opened = shadowOf(before.get()).nextStartedActivityForResult
        val state = Bundle()
        before.pause().stop().saveInstanceState(state).destroy()

        val screen = Robolectric.buildActivity(TimetableActivity::class.java).setup(state).get()
        val request = FormContract.requestOf(opened.intent)
        val result = FormContract.resultOf(request.answer(request.form.copy(place = "Ruang 512")))
        screen.activityResultRegistry.dispatchResult(opened.requestCode, Activity.RESULT_OK, result)
        waitUntil("the class is changed") {
            agenda().timetable.classes.single { it.name == "Statistika" }.place == "Ruang 512"
        }
    }

    @Test
    fun `it says so when the class is gone by the time the form comes back`() {
        fill()
        val screen = open()
        screen.block("Statistika").performClick()
        // From a message, for example, that was shared while the form was open.
        val statistika = agenda().timetable.classes.single { it.name == "Statistika" }
        Sample.save(app) { agenda().deletingClass(statistika.id) }
        waitUntil("it is gone from the list") { screen.list.blocks().none { "Statistika" in it.contentDescription } }
        screen.answer { it.answer(it.form.copy(place = "Ruang 512")) }
        val message = com.google.android.material.R.id.snackbar_text
        waitUntil("it is told") {
            screen.findViewById<TextView>(message)?.text == screen.getString(R.string.changed_elsewhere)
        }
    }

    @Test
    fun `a class is deleted from the form`() {
        fill()
        val screen = open()
        screen.block("Statistika").performClick()
        screen.answer { it.answer(end = FormEnd.DELETE) }
        waitUntil("the class is gone") { agenda().timetable.classes.none { it.name == "Statistika" } }
        assertEquals(6, agenda().timetable.classes.size)
    }

    @Test
    fun `classes are added one after the other`() {
        app.now = { Sample.now }
        val screen = open()
        screen.tap("Tambah kelas")
        val filled = EventForm(
            kind = Kind.CLASS, title = "Basis Data", isWeekly = true, weekdays = setOf(DayOfWeek.MONDAY),
            start = LocalTime.of(13, 20), end = LocalTime.of(15, 0),
        )
        val first = screen.answer { it.answer(filled, FormEnd.SAVE_AND_MORE) }
        assertEquals(R.string.timetable_add, first.title)
        assertTrue(first.hasMore)

        waitUntil("the first one is shown") { screen.list.blocks().size == 1 }

        val second = screen.answer { it.answer(filled.copy(title = "PBO")) }
        assertEquals(R.string.timetable_add, second.title)
        assertEquals("“Basis Data” tersimpan", second.notice)
        assertEquals(100, second.minutes)
        assertEquals(Weekly.ALWAYS, second.weekly)
        waitUntil("both are saved") { agenda().timetable.classes.map { it.name } == listOf("Basis Data", "PBO") }
        waitUntil("both are shown") { screen.list.blocks().size == 2 }
        assertNull(shadowOf(screen).nextStartedActivityForResult)
    }

    @Test
    fun `a double tap opens one form, and after that one it opens again`() {
        fill()
        val controller = Robolectric.buildActivity(TimetableActivity::class.java).setup()
        val screen = controller.get()
        waitUntil("the classes are shown") { screen.list.blocks().isNotEmpty() }
        val add = screen.button("Tambah kelas")
        add.performClick()
        add.performClick()
        screen.block("Statistika").performClick()
        assertNotNull(shadowOf(screen).nextStartedActivityForResult)
        assertNull(shadowOf(screen).nextStartedActivityForResult)

        controller.pause().resume()
        add.performClick()
        assertNotNull(shadowOf(screen).nextStartedActivityForResult)
    }

    @Test
    fun `the menu for a picture or a text`() {
        app.now = { Sample.now }
        val screen = open()
        screen.tap("Foto atau teks")
        val entries = checkNotNull(shadowOf(app).latestPopupWindow.contentView.menuList())
        assertEquals(2, entries.count)
        drawMenu(screen, "menu-light")
        entries.performItemClick(entries.getChildAt(1), 1, entries.getItemIdAtPosition(1))
        val opened = shadowOf(screen).nextStartedActivity
        assertEquals(SheetActivity.paste(screen).action, opened.action)
    }

    @Test
    fun `on a phone without a picker for pictures it says so`() {
        app.now = { Sample.now }
        val screen = open()
        shadowOf(app).checkActivities(true)
        screen.tap("Foto atau teks")
        val entries = checkNotNull(shadowOf(app).latestPopupWindow.contentView.menuList())
        entries.performItemClick(entries.getChildAt(0), 0, entries.getItemIdAtPosition(0))
        waitForLine(screen.window.decorView, NO_APP)
        Pictures.save(screen, "timetable-no-picker-light")
        // The other way in is still open.
        entries.performItemClick(entries.getChildAt(1), 1, entries.getItemIdAtPosition(1))
        assertEquals(SheetActivity.paste(screen).action, shadowOf(screen).nextStartedActivity.action)
    }

    @Test
    @Config(qualifiers = "+night")
    fun `the menu in the dark`() {
        app.now = { Sample.now }
        val screen = open()
        screen.tap("Foto atau teks")
        drawMenu(screen, "menu-dark")
    }

    @Test
    fun `the menu with large text`() {
        RuntimeEnvironment.setFontScale(2f)
        app.now = { Sample.now }
        val screen = open()
        screen.tap("Foto atau teks")
        drawMenu(screen, "menu-large")
    }

    /** The menu is as round as a block, and what can be seen of it stays away from the edge of the screen. */
    @Test
    fun `the menu is round and has room around it`() {
        app.now = { Sample.now }
        val screen = open()
        screen.tap("Foto atau teks")
        val menu = shadowOf(app).latestPopupWindow
        val density = screen.resources.displayMetrics.density
        val ground = checkNotNull(menu.background)
        ground.setBounds(0, 0, 400, 300)
        val outline = Outline().also { ground.getOutline(it) }
        val seen = Rect().also { outline.getRect(it) }
        assertEquals(18 * density, outline.radius)
        val gap = (8 * density).toInt()
        assertEquals(Rect(gap, gap, 400 - gap, 300 - gap), seen)
        assertTrue(menu.elevation > 0)

        val row = checkNotNull(menu.contentView.menuList()).getChildAt(0)
        assertTrue(row.height >= 48 * density)
        val words = row.findViewById<TextView>(androidx.appcompat.R.id.title)
        assertTrue(Rect(0, 0, words.width, words.height).also {
            (row as ViewGroup).offsetDescendantRectToMyCoords(words, it)
        }.left >= 16 * density)
    }

    /** By itself, because the test does not put the window of a menu in its place on the screen. */
    private fun drawMenu(screen: TimetableActivity, name: String) {
        val menu = checkNotNull(shadowOf(app).latestPopupWindow.contentView.rootView)
        val edge = 20
        val picture = createBitmap(menu.width + 2 * edge, menu.height + 2 * edge)
        val canvas = Canvas(picture)
        canvas.drawColor(ContextCompat.getColor(screen, R.color.ground))
        canvas.translate(edge.toFloat(), edge.toFloat())
        menu.draw(canvas)
        File("build/pictures/$name.png").apply { parentFile?.mkdirs() }.outputStream()
            .use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertEquals("What is wrong on $name", emptyList<String>(), Flaws.on(menu))
    }

    private fun View.menuList(): ListView? = when (this) {
        is ListView -> this
        is ViewGroup -> (0 until childCount).firstNotNullOfOrNull { getChildAt(it).menuList() }
        else -> null
    }
}
