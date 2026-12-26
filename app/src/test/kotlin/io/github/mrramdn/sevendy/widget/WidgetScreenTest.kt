package io.github.mrramdn.sevendy.widget

import android.appwidget.AppWidgetManager
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.view.children
import androidx.core.view.descendants
import androidx.core.view.isVisible
import androidx.core.widget.NestedScrollView
import io.github.mrramdn.sevendy.Pictures
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.Sample
import io.github.mrramdn.sevendy.SevendyApp
import io.github.mrramdn.sevendy.core.Changes
import io.github.mrramdn.sevendy.core.Kind
import io.github.mrramdn.sevendy.waitUntil
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowBuild

private const val EXAMPLE = "Gambar ini contoh, punyamu masih kosong"

/** The page "Widget". */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "in-rID-w390dp-h848dp-xhdpi")
class WidgetScreenTest {

    private val app = RuntimeEnvironment.getApplication() as SevendyApp
    private val phone = shadowOf(AppWidgetManager.getInstance(app))

    /** How often the page asked a home screen that says yes, and then does nothing. */
    private var asked = 0

    @After
    fun stop() = app.stopWork()

    private fun silenceHomeScreen() {
        app.widgets.ask = { _, _ -> ++asked > 0 }
    }

    private fun launch(): ActivityController<WidgetActivity> {
        val controller = Robolectric.buildActivity(WidgetActivity::class.java).setup()
        waitUntil("the pictures are there") {
            WidgetKind.entries.all { controller.get().part(it, R.id.widget_offer_picture).isDrawn() }
        }
        return controller
    }

    private fun open(): WidgetActivity {
        phone.setRequestPinAppWidgetSupported(true)
        return launch().get()
    }

    private fun View.isDrawn() = (this as ViewGroup).children.any { it.width > 0 }

    private fun WidgetActivity.part(kind: WidgetKind, id: Int): View =
        findViewById<ViewGroup>(R.id.widget_offers).getChildAt(kind.ordinal).findViewById(id)

    private fun WidgetActivity.note(kind: WidgetKind): String =
        (part(kind, R.id.widget_offer_note) as TextView).text.toString()

    private fun WidgetActivity.place(kind: WidgetKind) = part(kind, R.id.widget_offer_button).performClick()

    private fun letPass(seconds: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(seconds))

    /** One picture of the top, and one of the end. */
    private fun WidgetActivity.save(name: String) {
        Pictures.save(this, "widget-page-$name")
        val scroll = findViewById<ViewGroup>(R.id.widget_screen).children.first { it is NestedScrollView }
        scroll.scrollTo(0, 100_000)
        Pictures.save(this, "widget-page-end-$name")
    }

    @Test
    fun `with what the user has`() {
        Sample.fillMidterm(app)
        val screen = open()
        screen.save("light")
        val next = screen.part(WidgetKind.NEXT, R.id.widget_offer_picture)
        assertEquals("Statistika", next.words(R.id.widget_first_title))
        val button = screen.part(WidgetKind.NEXT, R.id.widget_offer_button)
        assertEquals("Pasang widget Berikutnya", button.contentDescription)
        assertTrue("Beranda does not offer it any more", app.choices.knowsWidgets)
    }

    @Test
    @Config(qualifiers = "+night")
    fun `in the dark`() {
        Sample.fillMidterm(app)
        open().save("dark")
    }

    @Test
    fun `with large text`() {
        RuntimeEnvironment.setFontScale(2f)
        Sample.fillMidterm(app)
        open().save("large")
    }

    @Test
    @Config(qualifiers = "w320dp-h568dp-xhdpi")
    fun `on the smallest phone`() {
        Sample.fillMidterm(app)
        open().save("smallest")
    }

    @Test
    @Config(qualifiers = "in-rID-w848dp-h390dp-land-xhdpi")
    fun `on a phone on its side`() {
        Sample.fillMidterm(app)
        open().save("land")
    }

    @Test
    fun `it stays where it was scrolled to when the phone is turned`() {
        Sample.fillMidterm(app)
        phone.setRequestPinAppWidgetSupported(true)
        val controller = launch()
        fun scroll() = controller.get().findViewById<ViewGroup>(R.id.widget_screen).children
            .first { it is NestedScrollView }
        scroll().scrollTo(0, 200)
        controller.recreate()
        assertEquals(200, scroll().scrollY)
    }

    @Test
    fun `without anything it shows an example`() {
        app.now = { Sample.now }
        val screen = open()
        screen.save("empty-light")
        fun words(kind: WidgetKind, id: Int) = screen.part(kind, R.id.widget_offer_picture).words(id)
        assertEquals("Basis Data", words(WidgetKind.NEXT, R.id.widget_first_title))
        assertEquals("Laporan praktikum", words(WidgetKind.TASKS, R.id.widget_task_title))
        assertEquals(setOf(EXAMPLE), WidgetKind.entries.map { screen.note(it) }.toSet())
    }

    @Test
    fun `only the picture that is an example says so, also when that widget is there`() {
        Sample.fillMidterm(app)
        Sample.save(app) {
            Changes(removed = app.store.agenda().events.filter { it.id > 0 && it.kind == Kind.DEADLINE })
        }
        val screen = open()
        assertEquals("Beberapa hari ke depan", screen.note(WidgetKind.AGENDA))
        assertEquals(EXAMPLE, screen.note(WidgetKind.TASKS))
        screen.place(WidgetKind.TASKS)
        waitUntil("it says both") { screen.note(WidgetKind.TASKS) == "Sudah di layar utama. $EXAMPLE" }
        screen.save("example-light")
    }

    @Test
    fun `a picture does nothing when it is tapped`() {
        Sample.fillMidterm(app)
        val screen = open()
        val parts = WidgetKind.entries.map { screen.part(it, R.id.widget_offer_picture) as ViewGroup }
            .flatMap { it.descendants.toList() }
        assertFalse(parts.any { it.isClickable || it.isFocusable || it.hasOnClickListeners() })
    }

    @Test
    fun `it says that a widget is there only when Android does`() {
        Sample.fillMidterm(app)
        val screen = open()
        assertEquals("Beberapa hari ke depan", screen.note(WidgetKind.AGENDA))
        // This home screen takes it at once.
        screen.place(WidgetKind.AGENDA)
        waitUntil("it says so") { screen.note(WidgetKind.AGENDA) == "Sudah di layar utama" }
        assertEquals("Bisa langsung dicentang", screen.note(WidgetKind.TASKS))
        Pictures.save(screen, "widget-page-placed-light")
    }

    @Test
    fun `nothing is said when the home screen does nothing, and coming back finds what was put there by hand`() {
        Sample.fillMidterm(app)
        silenceHomeScreen()
        phone.setRequestPinAppWidgetSupported(true)
        val controller = launch()
        val screen = controller.get()
        screen.place(WidgetKind.TASKS)
        letPass(seconds = 10)
        assertEquals(1, asked)
        assertEquals("Bisa langsung dicentang", screen.note(WidgetKind.TASKS))
        assertFalse("no Xiaomi", screen.part(WidgetKind.TASKS, R.id.widget_offer_blocked).isVisible)

        controller.pause()
        phone.createWidget(TasksWidget::class.java, R.layout.widget_empty)
        controller.resume()
        waitUntil("it says so") { screen.note(WidgetKind.TASKS) == "Sudah di layar utama" }
    }

    @Test
    fun `two quick taps ask once`() {
        silenceHomeScreen()
        val screen = open()
        repeat(2) { screen.place(WidgetKind.NEXT) }
        assertEquals(1, asked)
        letPass(seconds = 2)
        screen.place(WidgetKind.NEXT)
        assertEquals(2, asked)
    }

    @Test
    fun `on a Xiaomi that stays silent it says what to allow`() {
        ShadowBuild.setManufacturer("Xiaomi")
        silenceHomeScreen()
        Sample.fillMidterm(app)
        phone.setRequestPinAppWidgetSupported(true)
        val controller = launch()
        val screen = controller.get()
        val hint = screen.part(WidgetKind.TASKS, R.id.widget_offer_blocked)
        screen.place(WidgetKind.TASKS)
        letPass(seconds = 2)
        assertFalse("not before it is sure", hint.isVisible)
        letPass(seconds = 3)
        assertTrue(hint.isVisible)
        assertFalse(screen.part(WidgetKind.NEXT, R.id.widget_offer_blocked).isVisible)
        screen.save("xiaomi-light")

        controller.recreate()
        val turned = controller.get()
        waitUntil("it is still there") { turned.part(WidgetKind.TASKS, R.id.widget_offer_blocked).isVisible }
        turned.part(WidgetKind.TASKS, R.id.widget_offer_settings).performClick()
        val page = shadowOf(app).nextStartedActivity
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, page.action)

        controller.pause()
        phone.createWidget(TasksWidget::class.java, R.layout.widget_empty)
        controller.resume()
        waitUntil("it is gone") { !turned.part(WidgetKind.TASKS, R.id.widget_offer_blocked).isVisible }
    }

    @Test
    fun `a Xiaomi that asks the user gets no advice`() {
        ShadowBuild.setManufacturer("Xiaomi")
        silenceHomeScreen()
        phone.setRequestPinAppWidgetSupported(true)
        val controller = launch()
        val screen = controller.get()
        screen.place(WidgetKind.NEXT)
        // The question of the home screen comes over the page.
        controller.pause()
        letPass(seconds = 6)
        controller.resume()
        assertFalse(screen.part(WidgetKind.NEXT, R.id.widget_offer_blocked).isVisible)
    }

    @Test
    fun `where the home screen takes no widgets there are no buttons`() {
        Sample.fillMidterm(app)
        phone.setRequestPinAppWidgetSupported(false)
        val screen = launch().get()
        assertFalse(WidgetKind.entries.any { screen.part(it, R.id.widget_offer_button).isVisible })
        assertEquals(
            "Untuk memasangnya, tekan lama layar utama, pilih Widget, lalu Sevendy.", screen.words(R.id.widget_by_hand),
        )
        screen.save("by-hand-light")
    }

    private fun WidgetActivity.words(id: Int): String = findViewById<TextView>(id).text.toString()
}
