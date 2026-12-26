package io.github.mrramdn.sevendy.main

import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.view.descendants
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import io.github.mrramdn.sevendy.Pictures
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.Sample
import io.github.mrramdn.sevendy.SevendyApp
import io.github.mrramdn.sevendy.core.Changes
import io.github.mrramdn.sevendy.core.Event
import io.github.mrramdn.sevendy.core.Kind
import io.github.mrramdn.sevendy.ui.BlockView
import io.github.mrramdn.sevendy.waitUntil
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "in-rID-w390dp-h848dp-xhdpi")
class MonthScreenTest {

    private val app = RuntimeEnvironment.getApplication() as SevendyApp

    private fun open(): MainActivity {
        val activity = openAt(Place.AGENDA)
        activity.findViewById<View>(R.id.range_month).performClick()
        waitUntil("the month is shown") { activity.blocks().isNotEmpty() }
        return activity
    }

    private val MainActivity.pager: ViewPager2?
        get() = findViewById<ViewGroup>(R.id.content).descendants.filterIsInstance<ViewPager2>().firstOrNull()

    private fun MainActivity.page(): ViewGroup? = pager?.let { pager ->
        val list = pager.getChildAt(0) as RecyclerView
        list.findViewHolderForAdapterPosition(pager.currentItem)?.itemView as? ViewGroup
    }

    private fun MainActivity.cell(day: String): MonthCell = checkNotNull(page()).descendants
        .filterIsInstance<MonthCell>().first { it.contentDescription?.startsWith(day) == true }

    private fun MainActivity.blockViews(): List<BlockView> =
        page()?.descendants.orEmpty().filterIsInstance<BlockView>().toList()

    private fun MainActivity.blocks(): List<String> = blockViews().map { it.contentDescription.toString() }

    private fun Sequence<View>?.orEmpty(): Sequence<View> = this ?: emptySequence()

    private fun pick(activity: MainActivity, day: String, block: String) {
        activity.cell(day).performClick()
        waitUntil("$day is picked") { activity.blocks().any { it.startsWith(block) } }
    }

    private fun fillFullMonth() {
        Sample.fill(app)
        fun event(title: String, kind: Kind, day: Int, course: String = "") = Event(
            title = title, kind = kind, date = LocalDate.of(2027, 1, day), start = LocalTime.of(10, 0), course = course,
        )
        val more = listOf(
            event("Kuis Basis Data", Kind.EXAM, 19, "Basis Data"),
            event("Tugas PBO", Kind.DEADLINE, 19, "PBO"),
            event("UAS PBO", Kind.EXAM, 27, "PBO"),
            event("UAS IMK", Kind.EXAM, 27, "IMK"),
            event("Rapat kelas", Kind.MEETING, 27),
            event("Futsal", Kind.OTHER, 2),
        )
        Sample.save(app) { Changes(added = more) }
        Sample.save(app) {
            val agenda = app.store.agenda()
            agenda.cancelling(agenda.events.first { it.title == "IMK" && it.date.dayOfMonth == 21 })
        }
    }

    @Test
    @Config(qualifiers = "in-rID-w848dp-h390dp-land-xhdpi")
    fun `the month on a phone on its side`() {
        Sample.fill(app)
        Pictures.save(open(), "month-land")
    }

    @Test
    fun `the month`() {
        Sample.fill(app)
        val activity = open()
        pick(activity, "Senin 11", "Kuis Mobile")
        Pictures.save(activity, "month-light")
    }

    @Test
    @Config(qualifiers = "+night")
    fun `the month in the dark`() {
        fillFullMonth()
        val activity = open()
        pick(activity, "Senin 11", "Kuis Mobile")
        Pictures.save(activity, "month-dark")
    }

    @Test
    fun `a full month`() {
        fillFullMonth()
        val activity = open()
        pick(activity, "Kamis 21", "IMK")
        Pictures.save(activity, "month-full-light")
    }

    @Test
    fun `the month with large text`() {
        RuntimeEnvironment.setFontScale(2f)
        fillFullMonth()
        val activity = open()
        Pictures.save(activity, "month-large")
        activity.cell("Senin 11").performClick()
        // The calendar fills the page, and without scrolling the tap would seem to do nothing.
        waitUntil("the picked day is in sight") {
            activity.blockViews().any { it.contentDescription.startsWith("Statistika") && it.isInSight() }
        }
        Pictures.save(activity, "month-large-picked")

        activity.findViewById<View>(R.id.next).performClick()
        waitUntil("it is February") { activity.blocks().any { it.startsWith("UAS") } }
        (activity.page() as RecyclerView).scrollBy(0, 400)
        Pictures.save(activity, "month-february-large")
        val number: View = checkNotNull(activity.page()).findViewById(R.id.day_number)
        val month: View = checkNotNull(activity.page()).findViewById(R.id.day_month)
        assertEquals((number.top + number.bottom) / 2f, (month.top + month.bottom) / 2f, 1f)
    }

    private fun View.isInSight(): Boolean {
        val seen = Rect()
        return getLocalVisibleRect(seen) && seen.height() == height
    }

    @Test
    @Config(qualifiers = "in-rID-w360dp-h640dp-xhdpi")
    fun `another month begins at the top`() {
        fillFullMonth()
        val activity = open()
        val pager = checkNotNull(activity.pager)
        val first = pager.currentItem
        (activity.page() as RecyclerView).scrollBy(0, 10_000)

        // Far enough for the page of January to be used again.
        for (page in first + 1..first + 8) {
            pager.setCurrentItem(page, false)
            waitUntil("page $page is shown") { activity.page()?.descendants.orEmpty().any { it is MonthCell } }
            assertEquals("page $page", 0, (activity.page() as RecyclerView).computeVerticalScrollOffset())
        }
    }

    @Test
    @Config(qualifiers = "in-rID-w360dp-h640dp-xhdpi")
    fun `the month on a small phone scrolls as one`() {
        fillFullMonth()
        val activity = open()
        Pictures.save(activity, "month-small")
        (activity.page() as RecyclerView).scrollBy(0, 10_000)
        Pictures.save(activity, "month-small-end")
    }

    @Test
    fun `a day says what is on it and whether it is picked`() {
        fillFullMonth()
        val activity = open()

        assertEquals("Senin 4 Januari, hari ini, 2 kelas", activity.cell("Senin 4").contentDescription)
        assertTrue(activity.cell("Senin 4").isSelected)
        assertEquals("Senin 11 Januari, 2 kelas, Kuis Mobile Programming", activity.cell("Senin 11").contentDescription)
        assertFalse(activity.cell("Senin 11").isSelected)
        assertEquals("Kamis 21 Januari, IMK batal", activity.cell("Kamis 21").contentDescription)
        assertEquals(
            "Jumat 8 Januari, 1 kelas, Ujian praktikum Jarkom, Kuis Mobile Programming pindah",
            activity.cell("Jumat 8").contentDescription,
        )

        pick(activity, "Senin 11", "Kuis Mobile")
        assertTrue(activity.cell("Senin 11").isSelected)
        assertFalse(activity.cell("Senin 4").isSelected)
    }

    @Test
    fun `a deadline that nobody ticked off says that it is late`() {
        fillFullMonth()
        app.now = { LocalDate.of(2027, 1, 22).atTime(9, 0) }
        val spoken = open().cell("Selasa 19").contentDescription
        assertTrue("$spoken", "Tugas PBO sudah lewat batas" in spoken)
        assertFalse("$spoken", "Kuis Basis Data sudah" in spoken)
    }

    @Test
    fun `paging picks today in this month and the first day in another`() {
        Sample.fill(app)
        val activity = open()
        val title: TextView = activity.findViewById(R.id.title)
        pick(activity, "Senin 11", "Kuis Mobile")

        val pager = checkNotNull(activity.pager)
        pager.setCurrentItem(pager.currentItem + 1, false)
        waitUntil("it is February") { title.text == "Februari" }
        waitUntil("the first of February is picked") { activity.cell("Senin 1 Februari").isSelected }
        Pictures.save(activity, "month-february-light")

        pager.setCurrentItem(pager.currentItem - 1, false)
        waitUntil("it is January") { title.text == "Januari" }
        waitUntil("today is picked") { activity.cell("Senin 4 Januari").isSelected }
    }

    @Test
    fun `a tap on a day of the month before goes there`() {
        Sample.fill(app)
        val activity = open()
        activity.cell("Rabu 30 Desember").performClick()

        waitUntil("it is December") { activity.findViewById<TextView>(R.id.title).text == "Desember 2026" }
        waitUntil("that day is picked") { activity.cell("Rabu 30 Desember").isSelected }
        assertEquals(monthPageOf(LocalDate.of(2026, 12, 1)), activity.pager?.currentItem)
    }
}
