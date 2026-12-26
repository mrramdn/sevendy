package io.github.mrramdn.sevendy.course

import android.view.View
import android.widget.TextView
import androidx.core.view.children
import io.github.mrramdn.sevendy.Pictures
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.Sample
import io.github.mrramdn.sevendy.SevendyApp
import io.github.mrramdn.sevendy.core.Changes
import io.github.mrramdn.sevendy.core.EventForm
import io.github.mrramdn.sevendy.core.Kind
import io.github.mrramdn.sevendy.waitForLine
import io.github.mrramdn.sevendy.waitUntil
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The page of a course as it looks at different moments and on different phones. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "in-rID-w390dp-h848dp-xhdpi")
class CoursePicturesTest {

    private val app = RuntimeEnvironment.getApplication() as SevendyApp

    /** One picture of the top, and one of the end when that is further down. */
    private fun save(name: String, course: String = "Basis Data") {
        val screen = openCourse(course)
        Pictures.save(screen, "course-$name")
        if (!screen.list.canScrollVertically(1)) return
        screen.list.scrollToPosition(checkNotNull(screen.list.adapter).itemCount - 1)
        Pictures.save(screen, "course-$name-end")
    }

    private fun onlyTimetable() {
        Sample.fill(app)
        Sample.save(app) { Changes(removed = agenda().events.filter { it.id > 0 }) }
    }

    @Test
    fun `before the first class`() {
        onlyTimetable()
        save("start-light")
    }

    @Test
    fun `during the first class`() {
        onlyTimetable()
        save("first-light", "Statistika")
    }

    @Test
    fun `in the sixth week`() {
        Sample.fillMidterm(app)
        save("light")
    }

    @Test
    @Config(qualifiers = "+night")
    fun `in the sixth week in the dark`() {
        Sample.fillMidterm(app)
        save("dark")
    }

    @Test
    fun `after a tap`() = saveAfterTap("light")

    @Test
    @Config(qualifiers = "+night")
    fun `after a tap in the dark`() = saveAfterTap("dark")

    private fun saveAfterTap(name: String) {
        Sample.fillMidterm(app)
        val screen = openCourse("Basis Data")
        screen.square("18 Jan").performClick()
        waitForLine(screen.list, "Ditandai tidak masuk")
        Pictures.save(screen, "course-said-$name")
    }

    @Test
    fun `with cancelled classes`() {
        Sample.fillMidterm(app)
        save("cancelled-light", "IMK")
    }

    @Test
    fun `while a lecture goes on`() {
        Sample.fillMidterm(app)
        save("going-light", "Statistika")
    }

    @Test
    fun `with text twice as large`() {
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
    fun `on the smallest phone`() {
        Sample.fillMidterm(app)
        save("smallest")
    }

    @Test
    @Config(qualifiers = "w320dp-h568dp-xhdpi")
    fun `on the smallest phone with large text`() {
        RuntimeEnvironment.setFontScale(2f)
        Sample.fillMidterm(app)
        save("smallest-large")
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-xhdpi")
    fun `on a small phone`() {
        Sample.fillMidterm(app)
        save("small")
    }

    @Test
    @Config(qualifiers = "in-rID-w848dp-h390dp-land-xhdpi")
    fun `on a phone on its side`() {
        Sample.fillMidterm(app)
        save("land")
    }

    private fun longName() = Sample.save(app) {
        val name = "Interaksi Manusia dan Komputer Lanjut"
        val days = setOf(DayOfWeek.TUESDAY, DayOfWeek.THURSDAY)
        val form = EventForm(
            kind = Kind.CLASS, title = name, start = LocalTime.of(15, 20), end = LocalTime.of(17, 0),
            place = "Gedung Rektorat Lantai 3", isWeekly = true, weekdays = days,
        )
        agenda().adding(form, Sample.now.toLocalDate())
    }

    @Test
    fun `a long name and two classes a week`() {
        Sample.fillMidterm(app)
        longName()
        save("long-light", "Interaksi Manusia dan Komputer Lanjut")
    }

    @Test
    @Config(qualifiers = "w320dp-h568dp-xhdpi")
    fun `a long name on the smallest phone`() {
        Sample.fillMidterm(app)
        longName()
        save("long-smallest", "Interaksi Manusia dan Komputer Lanjut")
    }

    @Test
    fun `a class that changes halfway`() {
        Sample.fillMidterm(app)
        val session = session("Basis Data", LocalDate.of(2027, 2, 22))
        val friday = agenda().formFor(session).copy(
            isWeekly = true, weekdays = setOf(DayOfWeek.FRIDAY), date = LocalDate.of(2027, 2, 26), place = "Ruang 512",
        )
        Sample.save(app) { agenda().changing(session, friday) }
        save("halfway-light")
    }

    @Test
    fun `with large text today is in sight at once`() {
        RuntimeEnvironment.setFontScale(2f)
        Sample.fillMidterm(app)
        longName()
        val screen = openCourse("Interaksi Manusia dan Komputer Lanjut")
        waitUntil("today is in sight") { screen.isInSight("9 Feb") }
        Pictures.save(screen, "course-long-large")
        assertTrue(screen.findViewById<TextView>(R.id.top_title).text.isNotEmpty())
    }

    private fun CourseActivity.isInSight(date: String): Boolean {
        val square = list.children.filterIsInstance<SessionGrid>().singleOrNull()?.children
            ?.find { (it as TextView).text == date } ?: return false
        val top = (square.parent as View).top + square.top
        return top >= 0 && top + square.height <= list.height
    }

    private fun showsToday(vararg scales: Float) {
        Sample.fillMidterm(app)
        longName()
        for (scale in scales) {
            RuntimeEnvironment.setFontScale(scale)
            for ((course, day) in listOf("Basis Data" to "8 Feb", "Interaksi Manusia dan Komputer Lanjut" to "9 Feb")) {
                val screen = openCourse(course)
                waitUntil("today is in sight for $course at $scale") { screen.isInSight(day) }
            }
        }
    }

    @Test
    @Config(qualifiers = "in-rID-w848dp-h390dp-land-xhdpi")
    fun `today is in sight on a phone on its side as well`() = showsToday(1f, 1.3f, 1.5f, 2f)

    /** With larger text the heading above the squares fills what is left of this screen. */
    @Test
    @Config(qualifiers = "in-rID-w640dp-h360dp-land-xhdpi")
    fun `today is in sight on a small phone on its side`() = showsToday(1f, 1.3f)

    @Test
    @Config(qualifiers = "w320dp-h568dp-xhdpi")
    fun `today is in sight on the smallest phone`() = showsToday(1f, 1.5f, 1.75f, 2f)
}
