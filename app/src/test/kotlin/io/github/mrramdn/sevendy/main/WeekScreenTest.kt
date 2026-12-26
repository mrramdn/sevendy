package io.github.mrramdn.sevendy.main

import android.graphics.Canvas
import android.os.Looper
import android.text.StaticLayout
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.graphics.createBitmap
import androidx.core.view.ViewCompat
import androidx.core.view.children
import androidx.core.view.descendants
import androidx.core.widget.NestedScrollView
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import io.github.mrramdn.sevendy.Pictures
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.Sample
import io.github.mrramdn.sevendy.SevendyApp
import io.github.mrramdn.sevendy.core.Changes
import io.github.mrramdn.sevendy.core.Event
import io.github.mrramdn.sevendy.core.Kind
import io.github.mrramdn.sevendy.details.DetailsSheet
import io.github.mrramdn.sevendy.waitUntil
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.abs
import kotlinx.coroutines.flow.first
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

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "in-rID-w390dp-h848dp-xhdpi")
class WeekScreenTest {

    private val app = RuntimeEnvironment.getApplication() as SevendyApp

    private fun open(): MainActivity = openWeek(start())

    private fun start(): MainActivity = openAt(Place.AGENDA)

    /** With the bars of the phone there before the week is, as on a real one. */
    private fun openBetweenBars(name: String): MainActivity {
        val activity = start()
        Pictures.save(activity, name)
        // Robolectric takes the bars away again as soon as a fragment comes.
        ViewCompat.setOnApplyWindowInsetsListener(activity.findViewById(R.id.screen), null)
        openWeek(activity)
        Pictures.save(activity, name)
        return activity
    }

    private fun openWeek(activity: MainActivity): MainActivity {
        activity.findViewById<View>(R.id.range_week).performClick()
        waitUntil("the week is shown") { activity.page()?.blocks().orEmpty().isNotEmpty() }
        return activity
    }

    private val MainActivity.pager: ViewPager2?
        get() = findViewById<ViewGroup>(R.id.content).descendants.filterIsInstance<ViewPager2>().firstOrNull()

    private fun MainActivity.page(): WeekPage? {
        val pager = pager ?: return null
        val list = pager.getChildAt(0) as RecyclerView
        return list.findViewHolderForAdapterPosition(pager.currentItem)?.itemView as? WeekPage
    }

    private fun WeekPage.blocks(): List<WeekBlockView> = descendants.filterIsInstance<WeekBlockView>().toList()
    private fun WeekPage.spoken(): List<String> = blocks().map { it.contentDescription.toString() }

    /** A week in which everything goes wrong at once. */
    private fun fillFullWeek() {
        Sample.fill(app)
        fun event(
            title: String, day: Int, start: String?, end: String? = null, kind: Kind = Kind.OTHER, place: String = "",
        ) = Event(
            title = title, kind = kind, date = LocalDate.of(2027, 1, day), start = start?.let { LocalTime.parse(it) },
            end = end?.let { LocalTime.parse(it) }, place = place,
        )
        val more = listOf(
            event("Lari pagi", 9, "05:30", "06:30", place = "GOR Pamulang"),
            event("Rapat himpunan", 6, "13:30", "15:30", Kind.MEETING, "Sekretariat"),
            event("Konsultasi", 6, "14:00", "14:30", place = "Ruang dosen"),
            event("Esai kewarganegaraan", 6, "20:00", kind = Kind.DEADLINE),
            event("Kumpul panitia", 7, null, place = "Aula"),
            event("Kuis PBO", 7, "09:00", "10:00", Kind.EXAM, "Ruang 420").copy(movedFrom = LocalDate.of(2027, 1, 5)),
        )
        Sample.save(app) { Changes(added = more) }
        Sample.save(app) {
            val agenda = app.store.agenda()
            agenda.cancelling(agenda.events.first { it.title == "IMK" })
        }
    }

    @Test
    fun `the week`() {
        Sample.fill(app)
        Pictures.save(open(), "week-light")
    }

    @Test
    @Config(qualifiers = "+night")
    fun `the week in the dark`() {
        Sample.fill(app)
        Pictures.save(open(), "week-dark")
    }

    @Test
    fun `the week with large text`() {
        RuntimeEnvironment.setFontScale(2f)
        Sample.fill(app)
        Pictures.save(open(), "week-large")
    }

    @Test
    @Config(qualifiers = "in-rID-w360dp-h640dp-xhdpi")
    fun `the week on a small phone opens at the present time`() {
        fillFullWeek()
        app.now = { Sample.now.withHour(16) }
        val activity = openBetweenBars("week-small")
        assertTrue(checkNotNull(activity.page()).isNowInSight(16 * 60 + 32))
    }

    private fun WeekPage.isNowInSight(minute: Int): Boolean {
        val scroll: NestedScrollView = findViewById(R.id.week_scroll)
        val grid: WeekGrid = findViewById(R.id.week_grid)
        val line = grid.top + grid.heightOf(minute) - scroll.scrollY
        return line > 0 && line < scroll.height
    }

    @Test
    @Config(qualifiers = "in-rID-w360dp-h640dp-xhdpi")
    fun `on a small phone with a Saturday the number of a room fits in the one line that is left`() {
        fillFullWeek()
        val block = checkNotNull(open().page()).blocks().first { "Kelas pengganti" in it.contentDescription }
        val place = WeekBlockView::class.java.getDeclaredField("place").apply { isAccessible = true }
        val written = place.get(block) as StaticLayout
        assertEquals("Ruang 401", written.text.toString())
        assertEquals(listOf(1, 0), listOf(written.lineCount, written.getEllipsisCount(0)))
    }

    @Test
    fun `with large text the words stand in the middle of their pill`() {
        RuntimeEnvironment.setFontScale(2f)
        Sample.fill(app)
        val pill = checkNotNull(open().page()).blocks().first { "Tugas 3" in it.contentDescription }
        val picture = createBitmap(pill.width, pill.height).also { pill.draw(Canvas(it)) }
        val ground = picture.getPixel(pill.width / 2, 1)
        val rows = (1 until pill.height - 1).filter { y ->
            (pill.width / 4 until pill.width * 3 / 4).any { x -> picture.getPixel(x, y) != ground }
        }
        val above = rows.first()
        val below = pill.height - 1 - rows.last()
        assertTrue("$above px above the words and $below px below", abs(above - below) <= 6)
    }

    @Test
    fun `the hours begin with a whole one`() {
        fillFullWeek()
        val page = checkNotNull(open().page())
        val scroll: NestedScrollView = page.findViewById(R.id.week_scroll)

        // The week begins at 5, but from 6 on the present time stands in the middle.
        val grid: WeekGrid = page.findViewById(R.id.week_grid)
        assertEquals(grid.top + grid.heightOf(6 * 60).toInt(), scroll.scrollY)
    }

    @Test
    fun `two entries at the same time`() {
        Sample.fill(app)
        val meeting = Event(
            title = "Rapat himpunan", kind = Kind.MEETING, date = LocalDate.of(2027, 1, 6),
            start = LocalTime.of(13, 30), end = LocalTime.of(15, 30), place = "Sekretariat",
        )
        val talk = meeting.copy(title = "Bimbingan", start = LocalTime.of(10, 0), end = LocalTime.of(11, 0))
        Sample.save(app) { Changes(added = listOf(meeting, talk)) }
        Pictures.save(open(), "week-clash-light")
    }

    @Test
    @Config(qualifiers = "in-rID-w915dp-h412dp-land-xhdpi")
    fun `the week on a phone that lies on its side has room for the hours`() {
        Sample.fill(app)
        val activity = openBetweenBars("week-side")
        assertTrue(checkNotNull(activity.page()).isNowInSight(10 * 60 + 32))
    }

    @Test
    fun `a week with only deadlines above the hours`() {
        Sample.fill(app)
        Sample.save(app) {
            Changes(removed = app.store.agenda().events.filter { it.title == "Kuis Mobile Programming" })
        }
        val activity = open()
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.week_deadlines).visibility)
        Pictures.save(activity, "week-deadlines-light")
    }

    @Test
    fun `a full week`() {
        fillFullWeek()
        Pictures.save(open(), "week-full-light")
    }

    @Test
    @Config(qualifiers = "+night")
    fun `a full week in the dark`() {
        fillFullWeek()
        Pictures.save(open(), "week-full-dark")
    }

    @Test
    fun `day by day for a screen reader`() {
        Sample.fill(app)
        val page = checkNotNull(open().page())
        val read = ArrayList<View>()
        page.findViewById<WeekGrid>(R.id.week_grid).addChildrenForAccessibility(read)

        assertEquals("Senin, Statistika, 09.20 sampai 11.00, Ruang 305", read[0].contentDescription)
        assertEquals("Senin, Basis Data, 13.20 sampai 15.00, Ruang 401", read[1].contentDescription)
        assertTrue(read[2].contentDescription.startsWith("Selasa, Jaringan Komputer"))
        val days = page.findViewById<ViewGroup>(R.id.week_days)
        val monday = days.getChildAt(0) as ViewGroup
        assertEquals("Senin 4 Januari, hari ini", monday.contentDescription)
        // Or "Sen" and "4" would be read once more after it.
        assertTrue(monday.children.none { it.isImportantForAccessibility })
    }

    @Test
    fun `the pager follows the arrows, and the title follows the pager`() {
        Sample.fill(app)
        val activity = open()
        val title: TextView = activity.findViewById(R.id.title)
        assertEquals("4–8 Jan", title.text)

        activity.findViewById<View>(R.id.next).performClick()
        waitUntil("the next week is shown") { activity.page()?.spoken().orEmpty().any { "Kuis Mobile" in it } }
        // There is something on Saturday in that week.
        assertEquals("11–16 Jan", title.text)
        Pictures.save(activity, "week-next-light")

        checkNotNull(activity.pager).setCurrentItem(weekPageOf(LocalDate.of(2027, 1, 18)), false)
        waitUntil("the title is that of the third week") { title.text == "18–22 Jan" }

        activity.findViewById<View>(R.id.back_to_now).performClick()
        waitUntil("this week is shown again") { title.text == "4–8 Jan" }
        assertEquals(weekPageOf(Sample.now.toLocalDate()), activity.pager?.currentItem)
    }

    @Test
    fun `a swipe goes to the next week, once`() {
        Sample.fill(app)
        val activity = open()
        val pager = checkNotNull(activity.pager)
        pager.beginFakeDrag()
        pager.fakeDragBy(-pager.width * 0.7f)
        pager.endFakeDrag()

        waitUntil("the next week is shown") { activity.findViewById<TextView>(R.id.title).text == "11–16 Jan" }
        waitUntil("the page has settled") { pager.scrollState == ViewPager2.SCROLL_STATE_IDLE }
        assertEquals(weekPageOf(LocalDate.of(2027, 1, 11)), pager.currentItem)
    }

    @Test
    fun `another week stays when the phone is turned`() {
        Sample.fill(app)
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        controller.get().tap(Place.AGENDA)
        controller.get().findViewById<View>(R.id.range_week).performClick()
        controller.get().findViewById<View>(R.id.next).performClick()

        val turned = controller.recreate().get()
        waitUntil("the week is there again") { turned.page()?.spoken().orEmpty().any { "Kuis Mobile" in it } }
        assertEquals("11–16 Jan", turned.findViewById<TextView>(R.id.title).text)
    }

    @Test
    fun `a tap on a block opens its details`() {
        Sample.fill(app)
        val activity = open()
        checkNotNull(activity.page()).blocks().first { "Ujian praktikum" in it.contentDescription }.performClick()

        waitUntil("the details are open") {
            activity.supportFragmentManager.findFragmentByTag(DetailsSheet.TAG) != null
        }
    }

    /** Saturday, with nothing in the agenda for this weekend. */
    private val saturday = LocalDate.of(2027, 1, 9)

    private fun openOnSaturday(): MainActivity {
        Sample.fill(app)
        app.now = { saturday.atTime(10, 32) }
        return open()
    }

    private val MainActivity.week: String get() = findViewById<TextView>(R.id.title).text.toString()
    private val MainActivity.back: TextView get() = findViewById(R.id.back_to_now)

    private fun MainActivity.waitForWeek(words: String) {
        waitUntil("the title is $words") { week == words }
        waitUntil("the page has settled") { pager?.scrollState == ViewPager2.SCROLL_STATE_IDLE }
        val monday = checkNotNull(pager).currentItem.let { mondayOf(it) }
        assertTrue("$monday for $words", words.startsWith("${monday.dayOfMonth}"))
    }

    private fun MainActivity.tap(id: Int) = findViewById<View>(id).performClick()

    @Test
    fun `on a free weekend the week begins with the coming one`() {
        val activity = openOnSaturday()
        activity.waitForWeek("11–16 Jan")
        assertFalse(activity.back.isShown)
        Pictures.save(activity, "week-weekend-light")
        val names = checkNotNull(activity.page()).findViewById<ViewGroup>(R.id.week_days)
        assertEquals("Senin 11 Januari", names.getChildAt(0).contentDescription)

        activity.tap(R.id.previous)
        activity.waitForWeek("4–8 Jan")
        assertEquals("Ke minggu depan", activity.back.text)
        assertTrue(activity.back.isShown)
        Pictures.save(activity, "week-weekend-before-light")
        activity.tap(R.id.next)
        activity.waitForWeek("11–16 Jan")
        assertFalse(activity.back.isShown)

        // The picked day is still today, so the month is that of today with today in it.
        val model = ViewModelProvider(activity)[MainViewModel::class.java]
        assertEquals(saturday, runBlocking { model.shown.first() }.day)
    }

    @Test
    fun `the button and a swipe lead to the same week on a free weekend`() {
        val activity = openOnSaturday()
        activity.tap(R.id.next)
        activity.waitForWeek("18–22 Jan")
        activity.back.performClick()
        activity.waitForWeek("11–16 Jan")

        val pager = checkNotNull(activity.pager)
        for ((way, week) in listOf(1 to "4–8 Jan", -1 to "11–16 Jan", -1 to "18–22 Jan")) {
            pager.beginFakeDrag()
            pager.fakeDragBy(way * pager.width * 0.7f)
            pager.endFakeDrag()
            activity.waitForWeek(week)
            assertEquals(week != "11–16 Jan", activity.back.isShown)
        }
    }

    @Test
    @Config(qualifiers = "in-rID-w915dp-h412dp-land-xhdpi")
    fun `a free weekend on a phone that lies on its side`() {
        val activity = openOnSaturday()
        activity.waitForWeek("11–16 Jan")
        activity.tap(R.id.previous)
        activity.waitForWeek("4–8 Jan")
        assertEquals("Ke minggu depan", activity.back.text)
        Pictures.save(activity, "week-weekend-side")
    }

    @Test
    fun `something for this weekend brings this week back, and it goes again with it`() {
        val activity = openOnSaturday()
        activity.waitForWeek("11–16 Jan")
        // The entry of the day after gives this Saturday a column as well.
        val essay = Event(
            title = "Esai", kind = Kind.DEADLINE, date = saturday.plusDays(1), start = LocalTime.of(20, 0),
        )
        val written = Sample.save(app) { Changes(added = listOf(essay)) }.events.single()
        activity.waitForWeek("4–10 Jan")
        assertFalse(activity.back.isShown)
        val names = checkNotNull(activity.page()).findViewById<ViewGroup>(R.id.week_days)
        assertEquals("Sabtu 9 Januari, hari ini", names.getChildAt(5).contentDescription)

        ViewModelProvider(activity)[MainViewModel::class.java].finish(written)
        waitUntil("it is done") { activity.page()?.spoken().orEmpty().any { "Esai" in it && "selesai" in it } }
        activity.waitForWeek("4–10 Jan")
        activity.tap(R.id.next)
        activity.waitForWeek("11–16 Jan")
        assertEquals("Kembali ke minggu ini", activity.back.text)
        activity.back.performClick()
        activity.waitForWeek("4–10 Jan")

        Sample.save(app) { Changes(removed = app.store.agenda().events.filter { it.title == "Esai" }) }
        activity.waitForWeek("11–16 Jan")
    }

    @Test
    fun `an app that stays open over the weekend has the right week on Monday`() {
        val activity = openOnSaturday()
        activity.waitForWeek("11–16 Jan")
        app.now = { saturday.plusDays(2).atTime(7, 0) }
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(1))
        activity.waitForWeek("11–16 Jan")
        assertFalse(activity.back.isShown)
        activity.tap(R.id.next)
        activity.waitForWeek("18–22 Jan")
        assertEquals("Kembali ke minggu ini", activity.back.text)
    }
}
