package io.github.mrramdn.sevendy.widget

import android.appwidget.AppWidgetManager
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.view.isVisible
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.Sample
import io.github.mrramdn.sevendy.SevendyApp
import io.github.mrramdn.sevendy.core.Changes
import io.github.mrramdn.sevendy.core.Event
import io.github.mrramdn.sevendy.core.upNext
import io.github.mrramdn.sevendy.remind.Notifications
import io.github.mrramdn.sevendy.waitUntil
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.runBlocking
import org.junit.After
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

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "in-rID-w390dp-h848dp-xhdpi")
class AgendaWidgetTest {

    private val app = RuntimeEnvironment.getApplication() as SevendyApp

    @After
    fun stop() = app.stopWork()

    /** The widget as the home screen makes it. */
    private fun widget(width: Int, height: Int): View {
        val agenda = runBlocking { app.store.agenda() }
        val size = WidgetSize(width, height, app.resources.configuration.fontScale)
        val views = AgendaViews(app, agenda, Sample.now).of(size)
        return views.apply(app, FrameLayout(app)).laidOut(width, height)
    }

    private fun View.rows(): List<View> {
        val rows = findViewById<ViewGroup>(R.id.widget_rows)
        return List(rows.childCount) { rows.getChildAt(it) }.filter { it.isVisible }
    }

    private fun drawAll(theme: String) {
        Sample.fill(app)
        widget(280, 110).save("widget-2-$theme")
        widget(330, 200).save("widget-3-$theme")
        widget(330, 330).save("widget-5-$theme")
        widget(190, 200).save("widget-narrow-$theme")
    }

    @Test
    fun `the widget`() = drawAll("light")

    @Test
    @Config(qualifiers = "+night")
    fun `the widget in the dark`() = drawAll("dark")

    @Test
    @Config(qualifiers = "+night")
    fun `the narrow widget with large text in the dark`() {
        RuntimeEnvironment.setFontScale(2f)
        Sample.fill(app)
        widget(190, 200).save("widget-narrow-large-dark")
    }

    @Test
    fun `the widget with large text`() {
        RuntimeEnvironment.setFontScale(2f)
        drawAll("large")
    }

    @Test
    fun `a narrow row with room left over shows the whole title and room`() {
        RuntimeEnvironment.setFontScale(2f)
        Sample.fill(app)
        val row = widget(190, 200).rows().single()
        assertEquals("Ruang 305", row.shown(R.id.widget_details))
        assertEquals("Statistika", row.shown(R.id.widget_title))
        assertEquals("the word is not broken", 1, row.findViewById<TextView>(R.id.widget_title).lineCount)
    }

    @Test
    fun `a second line never takes the room of another one`() {
        val talk = Event(
            title = "Kelas pengganti Pemrograman Berorientasi Objek", date = LocalDate.of(2027, 1, 5),
            start = LocalTime.of(9, 0), end = LocalTime.of(11, 0), place = "Gedung Yayasan lantai 3, ruang rapat",
        )
        Sample.save(app) { Changes(added = listOf(talk)) }
        widget(190, 140).save("widget-narrow-long-light")
        val withTwoLines = listOf(1f, 1.3f, 1.5f, 2f).map { scale ->
            RuntimeEnvironment.setFontScale(scale)
            (110..300 step 2).count { height ->
                val texts = listOf(R.id.widget_hour, R.id.widget_title, R.id.widget_details)
                    .map { widget(190, height).findViewById<TextView>(it) }
                val isLarger = texts.any { it.lineCount > 1 }
                if (isLarger) assertTrue("$scale at $height", texts.all { it.layout.height <= it.height })
                isLarger
            }
        }
        assertTrue(withTwoLines.toString(), withTwoLines.all { it > 0 })
    }

    @Test
    fun `no line is cut off at the bottom, whatever the height`() {
        Sample.fill(app)
        val ids = listOf(R.id.widget_hour, R.id.widget_end, R.id.widget_title, R.id.widget_details)
        for (scale in listOf(1f, 1.3f, 1.5f, 2f)) {
            RuntimeEnvironment.setFontScale(scale)
            for (width in listOf(190, 280)) for (height in 110..330 step 4) {
                val texts = widget(width, height).rows().flatMap { row -> ids.map { row.findViewById<TextView>(it) } }
                for (text in texts.filter { it.isVisible }) {
                    assertTrue("$width x $height at $scale: ${text.text}", text.layout.height <= text.height)
                }
            }
        }
    }

    /** What can be read of it: the words up to the ellipsis, if there is one. */
    private fun View.shown(id: Int): String {
        val text = findViewById<TextView>(id)
        val last = text.layout.lineCount - 1
        val cut = text.layout.getEllipsisCount(last)
        return text.text.toString().dropLast(cut)
    }

    /** Before Android 12 the app picks the colours itself. */
    @Test
    @Config(sdk = [30], qualifiers = "+night")
    fun `the widget on an older phone in the dark`() = drawAll("old-dark")

    @Test
    fun `each row has its own entry`() {
        Sample.fill(app)
        val rows = widget(330, 200).rows()
        assertEquals(listOf("Statistika", "Basis Data", "Jaringan Komputer"), rows.map { it.words(R.id.widget_title) })
        assertEquals(listOf("Sen", "Sen", "Sel"), rows.map { it.words(R.id.widget_day_name) })
        assertFalse("the same day", rows[1].findViewById<View>(R.id.widget_day).isVisible)
        assertEquals("Senin 4 Januari, Statistika, 09.20 sampai 11.00, Ruang 305", rows[0].contentDescription)

        val ids = rows.map { row ->
            row.performClick()
            shadowOf(app).nextStartedActivity.getLongExtra(Notifications.EXTRA_EVENT_ID, 0)
        }
        assertEquals(runBlocking { upNext(app.store.agenda(), Sample.now, 3) }.map { it.event.id }, ids)
    }

    @Test
    fun `a day in another month says which one`() {
        val exam = Event(title = "UAS Statistika", date = LocalDate.of(2027, 2, 1), start = LocalTime.of(8, 0))
        Sample.save(app) { Changes(added = listOf(exam)) }
        val widget = widget(280, 110)
        assertEquals("1 Feb", widget.words(R.id.widget_day_number))
        widget.save("widget-month-light")
    }

    @Test
    fun `without entries it says what to do`() {
        val empty = widget(280, 110)
        assertEquals("Buka Sevendy untuk mengisi jadwal", empty.words(R.id.widget_nothing))
        empty.save("widget-empty-light")

        Sample.save(app) { Changes(added = listOf(Event(title = "Kuis", date = LocalDate.of(2027, 1, 2)))) }
        assertEquals("Tidak ada jadwal", widget(280, 110).words(R.id.widget_nothing))
    }

    @Test
    fun `it follows what is written`() {
        app.now = { Sample.now }
        val manager = AppWidgetManager.getInstance(app)
        val id = shadowOf(manager).createWidget(AgendaWidget::class.java, R.layout.widget_agenda)
        val size = Bundle()
        for (side in listOf(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH)) {
            size.putInt(side, 280)
        }
        manager.updateAppWidgetOptions(id, size)

        val meeting = Event(title = "Rapat himpunan", date = LocalDate.of(2027, 1, 5), start = LocalTime.of(19, 0))
        Sample.save(app) { Changes(added = listOf(meeting)) }
        waitUntil("the widget shows it") {
            val shown = shadowOf(manager).getViewFor(id).findViewById<TextView>(R.id.widget_title)
            shown?.text == "Rapat himpunan"
        }
    }

    @Test
    fun `an entry without an hour leaves no empty line`() {
        val fair = Event(title = "Pameran karya", date = LocalDate.of(2027, 1, 5), place = "Aula")
        Sample.save(app) { Changes(added = listOf(fair)) }
        val narrow = widget(190, 110)
        assertFalse(narrow.findViewById<View>(R.id.widget_hour).isVisible)
        assertEquals("Pameran karya", narrow.shown(R.id.widget_title))
        narrow.save("widget-no-hour-narrow-light")
        widget(280, 110).save("widget-no-hour-light")
    }

    @Test
    fun `a home screen that never tells the size gets the first one`() {
        Sample.fill(app)
        val manager = AppWidgetManager.getInstance(app)
        val id = shadowOf(manager).createWidget(AgendaWidget::class.java, R.layout.widget_agenda)
        runBlocking { app.widgets.redraw() }
        val shown = shadowOf(manager).getViewFor(id)
        assertEquals("11.00", shown.words(R.id.widget_end))
        assertEquals("Ruang 305", shown.words(R.id.widget_details))
    }
}
