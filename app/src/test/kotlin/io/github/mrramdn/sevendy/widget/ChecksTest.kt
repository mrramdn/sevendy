package io.github.mrramdn.sevendy.widget

import android.app.AlarmManager
import android.appwidget.AppWidgetManager
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.os.bundleOf
import androidx.core.view.children
import androidx.core.view.isVisible
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.Sample
import io.github.mrramdn.sevendy.SevendyApp
import io.github.mrramdn.sevendy.core.Changes
import io.github.mrramdn.sevendy.core.Event
import io.github.mrramdn.sevendy.core.State
import io.github.mrramdn.sevendy.waitUntil
import io.github.mrramdn.sevendy.withoutRoom
import java.time.Duration
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock

/** Ticking off a task on the home screen, with the widgets as Android draws them. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "in-rID-w390dp-h848dp-xhdpi")
class ChecksTest {

    private val app = RuntimeEnvironment.getApplication() as SevendyApp
    private val manager = AppWidgetManager.getInstance(app)
    private var tasks = 0
    private var next = 0

    private val report: Event? get() = runBlocking { app.store.agenda() }.events.find { it.title == TITLE }

    @Before
    fun placeWidgets() {
        Sample.fillMidterm(app)
        tasks = place(TasksWidget::class.java, 340)
        next = place(NextWidget::class.java, 168)
        waitUntil("the tasks are drawn") { titles().size == 3 }
    }

    @After
    fun stop() = app.stopWork()

    private fun place(kind: Class<out SevendyWidget>, width: Int): Int {
        val id = shadowOf(manager).createWidget(kind, R.layout.widget_empty)
        val size = bundleOf(
            AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH to width,
            AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH to width,
            AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT to 200,
            AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT to 200,
        )
        manager.updateAppWidgetOptions(id, size)
        return id
    }

    private fun rows(): List<View> = shadowOf(manager).getViewFor(tasks)
        .findViewById<ViewGroup>(R.id.widget_tasks_rows)?.children.orEmpty().filter { it.isVisible }.toList()

    private fun titles(): List<String> = rows().map { it.words(R.id.widget_task_title) }

    /** The widget is drawn on another thread here, one row after the other. */
    private fun check(row: Int = 0): View {
        waitUntil("the rows are drawn") { rows().size == 3 }
        return rows()[row].findViewById(R.id.widget_task_check)
    }

    private fun waitForCheck(words: String) =
        waitUntil("the check says $words") { rows().size == 3 && check().contentDescription == "$words, $TITLE" }

    /** As long as somebody takes who looks at what the last tap did. */
    private fun pause() {
        settle()
        ShadowSystemClock.advanceBy(Duration.ofSeconds(2))
    }

    /** Lets all receivers finish that were called. */
    private fun settle() = repeat(40) {
        shadowOf(Looper.getMainLooper()).idle()
        Thread.sleep(5)
    }

    @Test
    fun `a tap ticks it off, and a second one takes it back`() {
        check().performClick()
        waitForCheck("Batalkan selesai")
        assertEquals(State.DONE, report?.state)

        pause()
        check().performClick()
        waitForCheck("Tandai selesai")
        assertEquals(State.ACTIVE, report?.state)
    }

    @Test
    fun `two quick taps tick it off once`() {
        val old = check()
        old.performClick()
        old.performClick()
        waitForCheck("Batalkan selesai")
        settle()
        assertEquals(State.DONE, report?.state)
        waitForCheck("Batalkan selesai")
        // The second one can also come when the widget has been drawn again already.
        check().performClick()
        settle()
        assertEquals(State.DONE, report?.state)
        waitForCheck("Batalkan selesai")
    }

    @Test
    fun `it is gone at the next drawing after a minute`() {
        check().performClick()
        waitForCheck("Batalkan selesai")
        app.now = { Sample.midterm.plusSeconds(61) }
        runBlocking { app.widgets.redraw() }
        waitUntil("only the other two are left") { titles() == listOf("Tugas 3 Statistika", "Makalah PBO") }
    }

    @Test
    fun `an entry that is gone in the meantime does no harm`() {
        val old = check()
        val gone = checkNotNull(report)
        Sample.save(app) { app.store.agenda().deleting(gone) }
        old.performClick()
        settle()
        assertEquals(null, report)
        waitUntil("the other two are there") { titles() == listOf("Tugas 3 Statistika", "Makalah PBO") }
    }

    /** What a tap on the check of [TITLE] does. This one is over when it returns. */
    private fun tap(isDone: Boolean) = runBlocking {
        app.widgets.check(checkNotNull(report).id, isDone)
        app.widgets.redraw()
    }

    @Test
    fun `it stays open when nothing can be written`() {
        app.withoutRoom { tap(isDone = true) }
        assertEquals(State.ACTIVE, report?.state)
        waitForCheck("Tandai selesai")
    }

    @Test
    fun `it stays ticked off and in sight when taking it back cannot be written`() {
        tap(isDone = true)
        waitForCheck("Batalkan selesai")
        // Longer than a minute, and nothing has drawn the widget again since.
        app.now = { Sample.midterm.plusMinutes(5) }
        pause()
        app.withoutRoom { tap(isDone = false) }
        assertEquals(State.DONE, report?.state)
        waitForCheck("Batalkan selesai")

        tap(isDone = false)
        assertEquals(State.ACTIVE, report?.state)
        waitForCheck("Tandai selesai")
    }

    @Test
    fun `two tasks can be ticked off right after each other`() {
        val checks = listOf(check(row = 0), check(row = 1))
        checks.forEach { it.performClick() }
        waitUntil("both are done") {
            val tasks = runBlocking { app.store.agenda() }.events.filter { it.title in FIRST_TWO }
            tasks.size == 2 && tasks.all { it.state == State.DONE }
        }
        waitForCheck("Batalkan selesai")
    }

    @Test
    fun `what is ticked off in the app leaves the widget at once`() {
        Sample.save(app) { app.store.agenda().finishing(checkNotNull(report)) }
        waitUntil("it is gone from the widget") { titles() == listOf("Tugas 3 Statistika", "Makalah PBO") }
    }

    @Test
    fun `one write draws all kinds again, and an alarm waits for the end of the class`() {
        fun first() = shadowOf(manager).getViewFor(next).findViewById<TextView>(R.id.widget_first_title)?.text
        waitUntil("the class is there") { first() == "Statistika" }
        val today = Sample.midterm.toLocalDate()
        val alarm = { shadowOf(app.getSystemService(AlarmManager::class.java)).scheduledAlarms }
        val ends = today.atTime(11, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        assertTrue("at eleven", alarm().any { it.triggerAtMs == ends })

        val lecture = runBlocking { app.store.agenda() }.events.first { it.title == "Statistika" && it.date == today }
        Sample.save(app) { app.store.agenda().cancelling(lecture) }
        waitUntil("the next one is there") { first() == "Basis Data" }
        Sample.save(app) { Changes(removed = app.store.agenda().events.filter { it.id > 0 }) }
        waitUntil("no tasks are left") { titles().isEmpty() }
    }

    @Test
    fun `when the class is over the alarm draws the next one`() {
        fun first() = shadowOf(manager).getViewFor(next).findViewById<TextView>(R.id.widget_first_title)?.text
        waitUntil("the class is there") { first() == "Statistika" }
        settle()
        val end = Sample.midterm.toLocalDate().atTime(11, 0)
        app.now = { end }
        val millis = end.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val alarms = shadowOf(app.getSystemService(AlarmManager::class.java))
        alarms.fireAlarm(alarms.scheduledAlarms.first { it.triggerAtMs == millis })
        waitUntil("the next one is there") { first() == "Basis Data" }
    }

    @Test
    fun `a home screen that says nothing about the size, or zero, gets the usual one`() {
        for (kind in WidgetKind.entries) {
            val id = shadowOf(manager).createWidget(kind.provider, R.layout.widget_empty)
            manager.updateAppWidgetOptions(id, bundleOf(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH to 0))
            runBlocking { app.widgets.redraw() }
            waitUntil("$kind is drawn") { shadowOf(manager).getViewFor(id).texts().isNotEmpty() }
        }
    }

    private companion object {
        const val TITLE = "Laporan praktikum"
        val FIRST_TWO = listOf(TITLE, "Tugas 3 Statistika")
    }
}
