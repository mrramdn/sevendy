package io.github.mrramdn.sevendy.widget

import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.view.isVisible
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.Sample
import io.github.mrramdn.sevendy.SevendyApp
import io.github.mrramdn.sevendy.core.Changed
import io.github.mrramdn.sevendy.core.Changes
import io.github.mrramdn.sevendy.core.Event
import io.github.mrramdn.sevendy.core.Kind
import io.github.mrramdn.sevendy.core.State
import io.github.mrramdn.sevendy.remind.Notifications
import java.time.LocalDateTime
import java.time.LocalTime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** "Berikutnya". */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "in-rID-w390dp-h848dp-xhdpi")
class NextWidgetTest {

    private val app = RuntimeEnvironment.getApplication() as SevendyApp

    private fun widget(width: Int, height: Int, now: LocalDateTime = Sample.midterm): View {
        val agenda = runBlocking { app.store.agenda() }
        val size = WidgetSize(width, height, app.resources.configuration.fontScale)
        return NextViews(app, agenda, now).of(size).apply(app, FrameLayout(app)).laidOut(width, height)
    }

    private fun drawAll(theme: String) {
        Sample.fillMidterm(app)
        widget(168, 180).save("widget-next-$theme")
        widget(130, 110).save("widget-next-smallest-$theme")
        widget(269, 117).save("widget-next-wide-$theme")
        widget(340, 380).save("widget-next-largest-$theme")
        val evening = Sample.midterm.withHour(19)
        widget(168, 180, evening).save("widget-next-evening-$theme")
    }

    /** What is known of the class of [course] on this day changes. */
    private fun change(course: String, change: Event.() -> Event) = Sample.save(app) {
        val session = app.store.agenda().events.first { it.title == course && it.date == Sample.midterm.toLocalDate() }
        Changes(changed = listOf(Changed(session, session.change())))
    }

    @Test
    fun `it says where to be now and after that`() {
        drawAll("light")
        val widget = widget(168, 180)
        assertEquals("Sen 8 Feb, 09.20", widget.words(R.id.widget_first_moment))
        assertEquals("Statistika", widget.words(R.id.widget_first_title))
        assertEquals("Ruang 305", widget.words(R.id.widget_first_place))
        assertEquals("Basis Data", widget.words(R.id.widget_second_title))
        assertEquals("13.20, Ruang 401", widget.words(R.id.widget_second_details))
        val evening = widget(200, 180, Sample.midterm.withHour(12))
        assertEquals("Sel 9 Feb, 07.20, Ruang 512", evening.words(R.id.widget_second_details))
    }

    @Test
    @Config(qualifiers = "+night")
    fun `in the dark`() = drawAll("dark")

    @Test
    fun `with large text`() {
        RuntimeEnvironment.setFontScale(2f)
        drawAll("large")
    }

    /** Before Android 12 the app picks the colours and the corners itself. */
    @Test
    @Config(sdk = [30], qualifiers = "+night")
    fun `on an older phone in the dark`() = drawAll("old-dark")

    @Test
    fun `each block opens its own entry`() {
        Sample.fillMidterm(app)
        val widget = widget(168, 180)
        val opened = listOf(R.id.widget_first, R.id.widget_second).map { id ->
            widget.findViewById<View>(id).performClick()
            shadowOf(app).nextStartedActivity.getLongExtra(Notifications.EXTRA_EVENT_ID, 0)
        }
        val agenda = runBlocking { app.store.agenda() }
        val expected = agenda.events.filter { it.date == Sample.midterm.toLocalDate() }.take(2).map { it.id }
        assertEquals(expected, opened)
        assertEquals(
            "Senin 8 Februari, Statistika, 09.20 sampai 11.00, Ruang 305",
            widget.findViewById<View>(R.id.widget_first).contentDescription,
        )
        widget.performClick()
        assertFalse(shadowOf(app).nextStartedActivity.hasExtra(Notifications.EXTRA_EVENT_ID))
    }

    @Test
    fun `no line is cut off, whatever the size`() {
        Sample.fillMidterm(app)
        change("Statistika") { copy(title = "Pemrograman Berorientasi Objek", place = "Gedung Yayasan lantai 3") }
        change("Basis Data") { copy(title = "Rekayasa Perangkat Lunak Lanjut", place = "Laboratorium Komputer 2") }
        for (scale in listOf(1f, 1.3f, 1.5f, 2f)) {
            RuntimeEnvironment.setFontScale(scale)
            for (width in listOf(110, 130, 168, 200, 269, 340)) for (height in 60..380 step 8) {
                val widget = widget(width, height)
                widget.assertNothingIsCut("$width x $height at $scale")
                val second = widget.findViewById<View>(R.id.widget_second)
                val touch = app.resources.getDimensionPixelSize(R.dimen.touch)
                val isEasyToHit = !second.isVisible || second.height >= touch
                assertTrue("the second block is easy to hit, $width x $height at $scale", isEasyToHit)
            }
        }
    }

    @Test
    fun `a long name gets a second line and then smaller letters, but is never broken in a word`() {
        Sample.fillMidterm(app)
        change("Statistika") { copy(title = "Pemrograman Berorientasi Objek") }
        for (scale in listOf(1f, 1.3f, 2f)) {
            RuntimeEnvironment.setFontScale(scale)
            val widget = widget(168, 190)
            widget.save("widget-next-long-$scale")
            val title = widget.findViewById<TextView>(R.id.widget_first_title)
            assertEquals("whole at $scale", 0, title.layout.getEllipsisCount(title.lineCount - 1))
            for (line in 0 until title.lineCount - 1) {
                val end = title.layout.getLineEnd(line)
                assertTrue("a word is broken at $scale", title.text[end - 1] in " \u00A0")
            }
        }
    }

    @Test
    fun `a moved class is strong, and one that is cancelled is not there`() {
        Sample.fillMidterm(app)
        change("Statistika") { copy(state = State.CANCELLED) }
        change("Basis Data") { copy(place = "Lab 3B") }
        val widget = widget(168, 180)
        assertEquals("Basis Data", widget.words(R.id.widget_first_title))
        widget.save("widget-next-changed-light")
    }

    @Test
    fun `with one entry it is one block, and with none it says so`() {
        val meeting = Event(title = "Rapat himpunan", date = Sample.midterm.toLocalDate(), start = LocalTime.of(19, 0))
        Sample.save(app) { Changes(added = listOf(meeting)) }
        val widget = widget(168, 180)
        assertFalse(widget.findViewById<View>(R.id.widget_second).isVisible)
        assertFalse("no place", widget.findViewById<View>(R.id.widget_first_place).isVisible)
        widget.save("widget-next-one-light")

        val tomorrow = Sample.midterm.plusDays(1)
        assertEquals("Tidak ada jadwal", widget(168, 180, tomorrow).words(R.id.widget_next_nothing))
        widget(168, 180, tomorrow).save("widget-next-empty-light")
    }

    @Test
    fun `a deadline only comes when there is nothing else`() {
        val report = Event(
            title = "Laporan praktikum", kind = Kind.DEADLINE, date = Sample.midterm.toLocalDate(),
            start = LocalTime.of(23, 59), course = "Jaringan Komputer",
        )
        Sample.save(app) { Changes(added = listOf(report)) }
        val widget = widget(168, 180)
        assertEquals("Sen 8 Feb, batas 23.59", widget.words(R.id.widget_first_moment))
        assertEquals("Jaringan Komputer", widget.words(R.id.widget_first_place))
        widget.save("widget-next-deadline-light")
    }
}
