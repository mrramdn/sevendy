package io.github.mrramdn.sevendy.form


import android.content.pm.ActivityInfo
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.view.descendants
import androidx.fragment.app.DialogFragment
import com.google.android.material.datepicker.MaterialDatePicker
import com.google.android.material.timepicker.MaterialTimePicker
import io.github.mrramdn.sevendy.Pictures
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.Sample
import io.github.mrramdn.sevendy.SevendyApp
import io.github.mrramdn.sevendy.core.EventForm
import io.github.mrramdn.sevendy.ui.INDONESIAN
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "in-rID-w390dp-h848dp-xhdpi")
class FormPickersTest {

    @Before
    fun fill() = Sample.fill(RuntimeEnvironment.getApplication() as SevendyApp)

    @Test
    fun `what is filled in comes back`() {
        val screen = open(FormRequest(EventForm()))
        screen.type(R.id.form_title, "Rapat himpunan")
        screen.type(R.id.form_place, "Zoom")
        screen.pickDay(LocalDate.of(2027, 1, 13))
        screen.pickHour(R.id.form_start, 19, 0)
        screen.tap(R.id.form_save)

        assertTrue(screen.isFinishing)
        assertEquals(FormRequest(EventForm()).answer(meeting), screen.result())
    }

    @Test
    fun `a picker still works after the phone was turned`() {
        val screen = start(FormRequest(meeting))
        screen.get().input(R.id.form_start).performClick()
        idle()
        screen.recreate()
        idle()
        val picker = screen.get().supportFragmentManager.fragments.last() as MaterialTimePicker
        picker.hour = 20
        picker.requireDialog().findViewById<View>(com.google.android.material.R.id.material_timepicker_ok_button)
            .performClick()
        idle()
        assertEquals("20.00", screen.get().typed(R.id.form_start))
    }

    @Test
    fun `one touch opens a picker, also on the arrow`() {
        val screen = open(FormRequest(EventForm()))
        val field = screen.field(R.id.form_end)
        for (x in listOf(field.width / 3f, field.width - field.height / 2f)) {
            screen.input(R.id.form_title).requestFocus()
            for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                val time = SystemClock.uptimeMillis()
                field.dispatchTouchEvent(MotionEvent.obtain(time, time, action, x, field.height / 2f, 0))
            }
            idle()
            val picker = screen.supportFragmentManager.fragments.single { it is MaterialTimePicker }
            (picker as MaterialTimePicker).dismiss()
            idle()
        }
    }

    @Test
    fun `the enter key opens a picker as well`() {
        val screen = open(FormRequest(meeting))
        val date = screen.input(R.id.form_date)
        date.isFocusableInTouchMode = true
        date.requestFocus()
        for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            date.dispatchKeyEvent(KeyEvent(action, KeyEvent.KEYCODE_ENTER))
        }
        idle()
        assertTrue(screen.supportFragmentManager.fragments.last() is MaterialDatePicker<*>)
    }

    @Test
    fun `a picker is spoken as a button with its value`() {
        val screen = open(FormRequest(meeting))
        val info = screen.input(R.id.form_end).createAccessibilityNodeInfo()
        assertEquals("android.widget.Button", info.className)
        assertEquals("Selesai, Tidak wajib", info.contentDescription)
        val start = screen.input(R.id.form_start).createAccessibilityNodeInfo()
        assertEquals("Mulai, 19.00", start.contentDescription)
    }

    private fun FormActivity.wordsOnPicker(): List<String> {
        val picker = supportFragmentManager.fragments.filterIsInstance<DialogFragment>().last()
        val views = checkNotNull(picker.requireDialog().window).decorView as ViewGroup
        return views.descendants.filterIsInstance<TextView>().filter { it.isShown }.map { it.text.toString() }.toList()
    }

    @Test
    @Config(qualifiers = "+en-rUS")
    fun `the pickers are Indonesian on a phone in English`() {
        val screen = open(FormRequest(meeting.copy(date = LocalDate.of(2027, 5, 13))))
        screen.input(R.id.form_date).performClick()
        idle()
        val calendar = screen.wordsOnPicker()
        assertTrue(calendar.toString(), "13 Mei 2027" in calendar)
        assertTrue(calendar.toString(), "Mei 2027" in calendar)
        Pictures.save(screen, "form-picker-date-english-light")
        ShadowDialog.getLatestDialog().cancel()
        idle()

        screen.input(R.id.form_start).performClick()
        idle()
        val clock = screen.wordsOnPicker()
        assertTrue(clock.toString(), clock.containsAll(listOf("Jam", "Menit")))
        Pictures.save(screen, "form-picker-hour-english-light")
    }

    /** Only the language is that of the app. The theme, the text and the screen are those of the phone. */
    @Test
    @Config(qualifiers = "en-rUS-w848dp-h390dp-land-night-xhdpi")
    fun `everything but the language follows the phone`() {
        RuntimeEnvironment.setFontScale(1.5f)
        val onScreen = open(FormRequest(meeting)).resources.configuration
        assertEquals(INDONESIAN, onScreen.locales[0])
        val phone = RuntimeEnvironment.getApplication().resources.configuration
        assertEquals("en", phone.locales[0].language)
        val language = ActivityInfo.CONFIG_LOCALE or ActivityInfo.CONFIG_LAYOUT_DIRECTION
        assertEquals(0, onScreen.diff(phone) and language.inv())
        assertEquals(1.5f, onScreen.fontScale)
    }

    @Test
    @Config(sdk = [28], qualifiers = "en-rUS-w848dp-h390dp-land-night-xhdpi")
    fun `the same on Android 9`() = `everything but the language follows the phone`()
}
