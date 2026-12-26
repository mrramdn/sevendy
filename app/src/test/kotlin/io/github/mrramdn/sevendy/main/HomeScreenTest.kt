package io.github.mrramdn.sevendy.main

import android.appwidget.AppWidgetManager
import android.os.Looper
import android.view.View
import android.widget.TextView
import androidx.core.view.children
import androidx.recyclerview.widget.RecyclerView
import io.github.mrramdn.sevendy.Pictures
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.Sample
import io.github.mrramdn.sevendy.SevendyApp
import io.github.mrramdn.sevendy.core.Changes
import io.github.mrramdn.sevendy.core.Event
import io.github.mrramdn.sevendy.core.Kind
import io.github.mrramdn.sevendy.waitUntil
import io.github.mrramdn.sevendy.widget.NextWidget
import io.github.mrramdn.sevendy.widget.WidgetActivity
import io.github.mrramdn.sevendy.widget.stopWork
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** "Beranda" on the days that look different from each other. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "in-rID-w390dp-h848dp-xhdpi")
class HomeScreenTest {

    private val app = RuntimeEnvironment.getApplication() as SevendyApp

    /** One picture of the top, and one of the end. */
    private fun save(name: String) {
        val activity = openAt(Place.HOME)
        val list = activity.list()
        Pictures.save(activity, "home-$name")
        list.scrollToPosition(checkNotNull(list.adapter).itemCount - 1)
        Pictures.save(activity, "home-end-$name")
    }

    /** In the sixth week, on Monday at [hour]. */
    private fun midtermAt(hour: Int, minute: Int): LocalDateTime {
        Sample.fillMidterm(app)
        val now = Sample.midterm.toLocalDate().atTime(hour, minute)
        app.now = { now }
        return now
    }

    @Test
    fun `during a class`() {
        Sample.fillMidterm(app)
        save("light")
    }

    @Test
    @Config(qualifiers = "+night")
    fun `during a class in the dark`() {
        Sample.fillMidterm(app)
        save("dark")
    }

    @Test
    fun `with large text`() {
        RuntimeEnvironment.setFontScale(2f)
        Sample.fillMidterm(app)
        save("large")
    }

    @Test
    fun `with larger text`() {
        RuntimeEnvironment.setFontScale(1.3f)
        Sample.fillMidterm(app)
        save("larger")
    }

    @Test
    @Config(qualifiers = "w320dp-h568dp-xhdpi")
    fun `on the smallest phone with large text`() {
        RuntimeEnvironment.setFontScale(2f)
        Sample.fillMidterm(app)
        save("smallest-large")
    }

    @Test
    @Config(qualifiers = "in-rID-w848dp-h390dp-land-xhdpi")
    fun `on a phone on its side`() {
        Sample.fillMidterm(app)
        save("land")
    }

    @Test
    fun `between two classes`() {
        midtermAt(12, 32)
        save("noon-light")
    }

    @Test
    @Config(qualifiers = "+night")
    fun `in the evening`() {
        midtermAt(19, 5)
        save("evening-dark")
    }

    @Test
    fun `with only a timetable`() {
        Sample.fill(app)
        Sample.save(app) { app.store.agenda().run { Changes(removed = events.filter { it.id > 0 }) } }
        save("first-light")
    }

    @Test
    fun `with only one task`() {
        app.now = { Sample.now }
        val report = Event(
            title = "Laporan praktikum", kind = Kind.DEADLINE, date = Sample.now.toLocalDate(),
            start = LocalTime.of(23, 59), course = "Jaringan Komputer",
        )
        Sample.save(app) { Changes(added = listOf(report)) }
        save("one-task-light")
    }

    @Test
    fun `in the week of the exams`() {
        app.now = { LocalDateTime.of(2027, 3, 1, 8, 30) }
        val courses = listOf("Statistika", "Basis Data", "Jaringan Komputer", "Mobile Programming", "PBO", "IMK")
        val exams = courses.mapIndexed { index, course ->
            Event(
                title = "UTS $course", kind = Kind.EXAM, date = LocalDate.of(2027, 3, 1 + index),
                start = LocalTime.of(8, 0), end = LocalTime.of(9, 40), place = "Aula", course = course,
                bring = if (index == 0) listOf("kalkulator") else emptyList(),
            )
        }
        Sample.save(app) { Changes(added = exams) }
        save("exams-light")
    }

    /** The first block is higher than what is left for the list here. */
    @Test
    @Config(qualifiers = "w320dp-h568dp-xhdpi")
    fun `a tap on the open place goes to the beginning, and does nothing when it is there`() {
        RuntimeEnvironment.setFontScale(2f)
        Sample.fillMidterm(app)
        val activity = openAt(Place.HOME)
        val list = activity.list()
        fun tapAgain() {
            activity.findViewById<View>(R.id.place_home).performClick()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
        }
        tapAgain()
        assertEquals(0, list.computeVerticalScrollOffset())
        list.scrollBy(0, 3_000)
        assertTrue(list.computeVerticalScrollOffset() > 0)
        tapAgain()
        assertEquals(0, list.computeVerticalScrollOffset())
    }

    @Test
    fun `the widgets are offered until one is there or the page was opened`() {
        Sample.fillMidterm(app)
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val list = controller.get().list()
        waitUntil("they are offered") { list.hasOffer() }
        list.children.last().performClick()
        assertEquals(WidgetActivity::class.java.name, shadowOf(app).nextStartedActivity.component?.className)

        shadowOf(AppWidgetManager.getInstance(app)).createWidget(NextWidget::class.java, R.layout.widget_empty)
        controller.pause().resume()
        waitUntil("one is there") { !list.hasOffer() }
        app.stopWork()
    }

    /** As its last row. */
    private fun RecyclerView.hasOffer(): Boolean {
        scrollToPosition(checkNotNull(adapter).itemCount - 1)
        shadowOf(Looper.getMainLooper()).idle()
        val title = children.lastOrNull()?.findViewById<TextView>(R.id.open_title)
        return title?.text == "Lihat jadwal dari layar utama"
    }

    @Test
    fun `tasks and notes`() {
        Sample.fillMidterm(app)
        val activity = openAt(Place.TASKS)
        activity.list()
        Pictures.save(activity, "tasks-light")
        activity.tap(Place.NOTES)
        activity.list()
        Pictures.save(activity, "notes-light")
    }
}
