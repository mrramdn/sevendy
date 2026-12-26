package io.github.mrramdn.sevendy.widget

import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.view.children
import androidx.core.view.isVisible
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.Sample
import io.github.mrramdn.sevendy.SevendyApp
import io.github.mrramdn.sevendy.core.Changes
import io.github.mrramdn.sevendy.core.Event
import io.github.mrramdn.sevendy.core.Kind
import io.github.mrramdn.sevendy.core.Priority
import io.github.mrramdn.sevendy.core.State
import io.github.mrramdn.sevendy.main.MainActivity
import io.github.mrramdn.sevendy.main.Place
import io.github.mrramdn.sevendy.remind.Notifications
import io.github.mrramdn.sevendy.waitUntil
import java.time.LocalDateTime
import java.time.LocalTime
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

/** "Tugas", how it looks. What its checks do is in ChecksTest. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "in-rID-w390dp-h848dp-xhdpi")
class TasksWidgetTest {

    private val app = RuntimeEnvironment.getApplication() as SevendyApp

    private fun widget(
        width: Int, height: Int, now: LocalDateTime = Sample.midterm, ticked: Set<Long> = emptySet(),
    ): View {
        val agenda = runBlocking { app.store.agenda() }
        val size = WidgetSize(width, height, app.resources.configuration.fontScale)
        return TaskViews(app, agenda, now, ticked).of(size).apply(app, FrameLayout(app)).laidOut(width, height)
    }

    private fun View.rows(): List<View> =
        findViewById<ViewGroup>(R.id.widget_tasks_rows).children.filter { it.isVisible }.toList()

    private fun View.titles(): List<String> = rows().map { it.words(R.id.widget_task_title) }

    private fun task(title: String, day: Long, course: String = "") = Event(
        title = title, kind = Kind.DEADLINE, date = Sample.midterm.toLocalDate().plusDays(day),
        start = LocalTime.of(23, 59), course = course,
    )

    private fun add(vararg tasks: Event) = Sample.save(app) { Changes(added = tasks.toList()) }

    /** More than fit, and two that are late. */
    private fun addMany() = add(
        task("Resume bab 4", -3, "IMK"), task("Poster", -1),
        task("Pemrograman Berorientasi Objek: tugas akhir bagian pertama", 5, "PBO"),
        task("Resume bab 5", 6, "IMK"), task("Proposal", 8),
    )

    private fun drawAll(theme: String) {
        Sample.fillMidterm(app)
        widget(340, 180).save("widget-tasks-$theme")
        widget(180, 110).save("widget-tasks-smallest-$theme")
        widget(276, 110).save("widget-tasks-low-$theme")
        addMany()
        widget(340, 180).save("widget-tasks-many-$theme")
        widget(340, 380).save("widget-tasks-largest-$theme")
    }

    @Test
    fun `it shows what is still to be done`() {
        drawAll("light")
        val widget = widget(340, 380)
        val titles = listOf("Laporan praktikum", "Tugas 3 Statistika")
        assertEquals(titles, widget.titles().take(2))
        assertEquals("dan 3 lagi", widget.words(R.id.widget_tasks_more))
        val first = widget.rows().first()
        assertEquals("Rab" to "10 Feb", first.run { words(R.id.widget_task_day_name) to words(R.id.widget_task_date) })
        assertEquals("Batas 23.59, prioritas tinggi", first.words(R.id.widget_task_details))
        assertEquals(
            "Laporan praktikum, Rabu 10 Februari, Batas 23.59, Jaringan Komputer, Prioritas tinggi",
            first.findViewById<View>(R.id.widget_task_open).contentDescription,
        )
        assertEquals(
            "Tandai selesai, Laporan praktikum",
            first.findViewById<View>(R.id.widget_task_check).contentDescription,
        )
    }

    @Test
    @Config(qualifiers = "+night")
    fun `in the dark`() = drawAll("dark")

    @Test
    fun `with large text`() {
        RuntimeEnvironment.setFontScale(2f)
        drawAll("large")
    }

    @Test
    fun `with larger text`() {
        RuntimeEnvironment.setFontScale(1.3f)
        drawAll("larger")
    }

    /** Before Android 12 the app picks the colours and the corners itself. */
    @Test
    @Config(sdk = [30], qualifiers = "+night")
    fun `on an older phone in the dark`() = drawAll("old-dark")

    @Test
    fun `no row is cut in half, and every check is easy to hit`() {
        Sample.fillMidterm(app)
        addMany()
        for (scale in listOf(1f, 1.3f, 1.5f, 2f)) {
            RuntimeEnvironment.setFontScale(scale)
            for (width in listOf(180, 230, 276, 340)) for (height in 110..400 step 6) {
                val what = "$width x $height at $scale"
                val widget = widget(width, height)
                widget.assertNothingIsCut(what)
                assertTrue(what, widget.rows().size in 1..5)
                for (row in widget.rows()) {
                    val check = row.findViewById<View>(R.id.widget_task_check)
                    val density = app.resources.displayMetrics.density
                    assertTrue(what, check.width >= 48 * density && row.height >= 48 * density)
                    val (title, details) = listOf(R.id.widget_task_title, R.id.widget_task_details)
                        .map { row.findViewById<TextView>(it).textSize }
                    assertTrue("the title is the largest, $what", title > details)
                }
            }
        }
    }

    @Test
    fun `however low it is, it says that there are more`() {
        Sample.fillMidterm(app)
        addMany()
        for (scale in listOf(1f, 1.3f, 1.5f, 2f)) {
            RuntimeEnvironment.setFontScale(scale)
            for (width in listOf(180, 250, 340)) for (height in 110..200 step 10) {
                val widget = widget(width, height)
                val left = 8 - widget.rows().size
                val seen = widget.texts().map { it.text.toString() }
                val what = "$width x $height at $scale: $seen"
                assertTrue(what, seen.any { "dan $left lagi" in it || "+$left" in it })
                // The title may end with "…", but not what says how many there are.
                val others = widget.texts().filter { it.id != R.id.widget_task_title }
                assertTrue(what, others.none { it.layout.getEllipsisCount(it.lineCount - 1) > 0 })
            }
        }
        RuntimeEnvironment.setFontScale(1.5f)
        val low = widget(276, 110)
        low.save("widget-tasks-only-row-larger")
        val spoken = low.rows().single().findViewById<View>(R.id.widget_task_open).contentDescription
        assertTrue("$spoken", spoken.endsWith("dan 7 lagi"))
    }

    @Test
    fun `two tasks with one title say for which course they are`() {
        Sample.fillMidterm(app)
        add(task("Laporan praktikum", 2, "Basis Data").copy(priority = Priority.HIGH))
        val widget = widget(340, 180)
        val details = widget.rows().map { it.words(R.id.widget_task_details) }
        assertEquals(setOf("Batas 23.59, Jaringan Komputer", "Batas 23.59, Basis Data"), details.take(2).toSet())
        widget.save("widget-tasks-namesakes-light")
    }

    @Test
    fun `what is late comes last and says so`() {
        add(task("Resume bab 4", -3, "IMK"), task("Laporan", 2))
        val widget = widget(340, 180)
        assertEquals(listOf("Laporan", "Resume bab 4"), widget.titles())
        assertEquals("Lewat batas 23.59, IMK", widget.rows()[1].words(R.id.widget_task_details))
        assertFalse("all of them are there", widget.findViewById<View>(R.id.widget_tasks_more).isVisible)
        widget.save("widget-tasks-late-light")
        val narrow = widget(180, 180)
        assertEquals("Lewat 5 Feb", narrow.rows()[1].words(R.id.widget_task_details))
        narrow.save("widget-tasks-late-narrow-light")
    }

    @Test
    fun `one that was ticked off just now is grey and can be taken back`() {
        Sample.fillMidterm(app)
        val report = runBlocking { app.store.agenda() }.events.first { it.title == "Laporan praktikum" }
        Sample.save(app) { app.store.agenda().finishing(report) }
        val widget = widget(340, 180, ticked = setOf(report.id))
        assertEquals("Laporan praktikum", widget.titles().first())
        val check = widget.rows().first().findViewById<View>(R.id.widget_task_check)
        assertEquals("Batalkan selesai, Laporan praktikum", check.contentDescription)
        widget.save("widget-tasks-ticked-light")
        assertEquals(listOf("Tugas 3 Statistika", "Makalah PBO"), widget(340, 180).titles())
    }

    @Test
    fun `without tasks it says so`() {
        Sample.save(app) { Changes(added = listOf(task("Resume", -5).copy(state = State.DONE))) }
        val empty = widget(340, 180)
        assertEquals("Tidak ada tugas", empty.words(R.id.widget_tasks_nothing))
        assertTrue(empty.findViewById<View>(R.id.widget_tasks_nothing).isVisible)
        empty.save("widget-tasks-empty-light")
    }

    @Test
    fun `a tap on a row opens the entry, and one below them the place`() {
        Sample.fillMidterm(app)
        app.now = { Sample.midterm }
        val widget = widget(340, 180)
        widget.rows()[1].findViewById<View>(R.id.widget_task_open).performClick()
        val id = shadowOf(app).nextStartedActivity.getLongExtra(Notifications.EXTRA_EVENT_ID, 0)
        val expected = runBlocking { app.store.agenda() }.events.first { it.title == "Tugas 3 Statistika" }.id
        assertEquals(expected, id)

        widget.performClick()
        val main = Robolectric.buildActivity(MainActivity::class.java, shadowOf(app).nextStartedActivity).setup().get()
        waitUntil("the tasks are open") { main.findViewById<View>(Place.TASKS.button).isSelected }
        assertEquals("Tugas", main.findViewById<TextView>(R.id.title).text)
    }
}
