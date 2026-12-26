package io.github.mrramdn.sevendy.form

import android.graphics.Rect
import android.view.View
import io.github.mrramdn.sevendy.Pictures
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.Sample
import io.github.mrramdn.sevendy.SevendyApp
import io.github.mrramdn.sevendy.core.EventForm
import io.github.mrramdn.sevendy.core.Kind
import io.github.mrramdn.sevendy.core.Priority
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

/** Draws the form in its states, to look at them on the laptop. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "in-rID-w390dp-h848dp-xhdpi")
class FormPicturesTest {

    /** At the same hour as "Rapat himpunan", so that the remark about a clash is in the picture. */
    private val groupWork = FormRequest(meeting.copy(title = "Kumpul kelompok IMK"))

    private val savedExam = FormRequest(
        exam, R.string.edit_exam, Weekly.NEVER, isNew = false, delete = R.string.delete_exam,
    )

    private val paper = FormRequest(
        EventForm(
            kind = Kind.DEADLINE, course = "PBO", title = "Makalah PBO", date = LocalDate.of(2027, 1, 15),
            start = LocalTime.of(17, 0), priority = Priority.HIGH,
        ),
        hasMore = true,
    )

    @Before
    fun fill() = Sample.fill(RuntimeEnvironment.getApplication() as SevendyApp)

    @Test
    fun `the empty form`() = Pictures.save(open(FormRequest(EventForm(), hasMore = true)), "form-empty-light")

    @Test
    @Config(qualifiers = "w360dp-h640dp-xhdpi")
    fun `the empty form on a small phone`() =
        Pictures.save(open(FormRequest(EventForm(), hasMore = true)), "form-empty-small")

    @Test
    fun `an event`() = Pictures.save(open(groupWork), "form-event-light")

    @Test
    @Config(qualifiers = "+night")
    fun `an event in the dark`() = Pictures.save(open(groupWork), "form-event-dark")

    @Test
    @Config(qualifiers = "in-rID-w848dp-h390dp-land-xhdpi")
    fun `an event on a phone on its side`() = Pictures.save(open(groupWork), "form-event-land")

    @Test
    fun `a class on two days`() = Pictures.save(open(newClass.copy(form = twoClasses)), "form-class-light")

    @Test
    @Config(qualifiers = "+night")
    fun `a class on two days in the dark`() =
        Pictures.save(open(newClass.copy(form = twoClasses)), "form-class-dark")

    /** A line of a timetable, as the sheet of a message opens it. */
    private val foundClass = FormRequest(
        twoClasses.copy(weekdays = setOf(DayOfWeek.MONDAY)), R.string.edit_class, isNew = false,
        save = R.string.sheet_apply, delete = R.string.sheet_leave_out,
    )

    @Test
    fun `a class from a message, and the same only once`() {
        val screen = open(foundClass)
        Pictures.save(screen, "form-found-class-light")
        screen.tap(R.id.form_weekly)
        screen.tap(R.id.form_save)
        Pictures.save(screen, "form-found-once-light")
    }

    @Test
    fun `a class with large text`() {
        RuntimeEnvironment.setFontScale(2f)
        val screen = open(newClass.copy(form = twoClasses))
        Pictures.save(screen, "form-class-large")
        screen.findViewById<View>(R.id.form_more).let { it.requestRectangleOnScreen(Rect(0, 0, 9, 200)) }
        Pictures.save(screen, "form-class-large-below")
    }

    @Test
    fun `a class with somewhat larger text`() {
        RuntimeEnvironment.setFontScale(1.3f)
        Pictures.save(open(newClass.copy(form = twoClasses)), "form-class-larger")
    }

    @Test
    @Config(qualifiers = "w412dp-h900dp-xhdpi")
    fun `a class on a wide phone`() = Pictures.save(open(newClass.copy(form = twoClasses)), "form-class-wide")

    @Test
    @Config(qualifiers = "w360dp-h640dp-xhdpi")
    fun `a class on a small phone`() =
        Pictures.save(open(newClass.copy(form = twoClasses.copy(color = null))), "form-class-small")

    @Test
    @Config(qualifiers = "w390dp-h1100dp-xhdpi")
    fun `an exam with everything`() {
        Pictures.save(open(savedExam), "form-exam-light")
    }

    @Test
    @Config(qualifiers = "w390dp-h1900dp-xhdpi")
    fun `an exam with everything and large text`() {
        RuntimeEnvironment.setFontScale(2f)
        Pictures.save(open(savedExam), "form-exam-large")
    }

    @Test
    @Config(qualifiers = "in-rID-w390dp-h848dp-night-xhdpi")
    fun `a task in the dark`() = Pictures.save(open(paper), "form-task-dark")

    @Test
    @Config(qualifiers = "w320dp-h640dp-xhdpi")
    fun `a task on a very small phone`() = Pictures.save(open(paper), "form-task-small")

    @Test
    @Config(qualifiers = "w390dp-h1500dp-xhdpi")
    fun `a task with large text`() {
        RuntimeEnvironment.setFontScale(2f)
        Pictures.save(open(paper), "form-task-large")
    }

    @Test
    fun `what is missing`() {
        val screen = open(newClass)
        screen.tap(R.id.form_save)
        Pictures.save(screen, "form-mistakes-light")
    }

    @Test
    fun `the pickers`() = drawPickers("light")

    @Test
    @Config(qualifiers = "+night")
    fun `the pickers in the dark`() = drawPickers("dark")

    private fun drawPickers(theme: String) {
        val screen = open(FormRequest(meeting))
        screen.input(R.id.form_date).performClick()
        idle()
        Pictures.save(screen, "form-picker-date-$theme")
        ShadowDialog.getLatestDialog().cancel()
        idle()
        screen.input(R.id.form_start).performClick()
        idle()
        Pictures.save(screen, "form-picker-hour-$theme")
    }
}
