package io.github.mrramdn.sevendy.main

import android.view.View
import androidx.core.widget.NestedScrollView
import io.github.mrramdn.sevendy.NO_APP
import io.github.mrramdn.sevendy.Pictures
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.Sample
import io.github.mrramdn.sevendy.SevendyApp
import io.github.mrramdn.sevendy.settings.SettingsActivity
import io.github.mrramdn.sevendy.waitForLine
import io.github.mrramdn.sevendy.waitUntil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The screen of an agenda that is still empty. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "in-rID-w390dp-h848dp-xhdpi")
class StartScreenTest {

    private val app = RuntimeEnvironment.getApplication() as SevendyApp

    @Before
    fun setUp() {
        app.now = { Sample.now }
    }

    private fun open(): MainActivity {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        waitUntil("the start is there") { activity.findViewById<View>(R.id.start_restore) != null }
        return activity
    }

    /** One picture of the top, and one of the end. What stands last must be above the bars of the phone there. */
    private fun saveBoth(name: String) {
        val activity = open()
        Pictures.save(activity, "start-$name")
        val restore = activity.findViewById<View>(R.id.start_restore)
        (restore.parent.parent as NestedScrollView).fullScroll(View.FOCUS_DOWN)
        Pictures.save(activity, "start-end-$name")

        val place = IntArray(2).also { restore.getLocationOnScreen(it) }
        val bar = 48 * activity.resources.displayMetrics.density
        assertTrue(place[1] + restore.height <= activity.window.decorView.height - bar)
    }

    @Test
    fun `the start`() = saveBoth("light")

    @Test
    @Config(qualifiers = "+night")
    fun `the start in the dark`() = saveBoth("dark")

    @Test
    @Config(qualifiers = "w360dp-h640dp-xhdpi")
    fun `the start on a small phone`() = saveBoth("small")

    @Test
    @Config(qualifiers = "in-rID-w848dp-h390dp-land-xhdpi")
    fun `the start on a phone on its side`() = saveBoth("land")

    @Test
    fun `the start with large text`() {
        RuntimeEnvironment.setFontScale(2f)
        saveBoth("large")
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-xhdpi")
    fun `the start on a small phone with large text`() {
        RuntimeEnvironment.setFontScale(2f)
        saveBoth("small-large")
    }

    @Test
    @Config(qualifiers = "w320dp-h568dp-xhdpi")
    fun `the start on the smallest phone with large text`() {
        RuntimeEnvironment.setFontScale(2f)
        saveBoth("smallest-large")
    }

    @Test
    fun `on a phone without a picker for pictures it says so, and the button still works`() {
        val activity = open()
        shadowOf(app).checkActivities(true)
        activity.findViewById<View>(R.id.start_picture).performClick()
        waitForLine(activity.window.decorView, NO_APP)
        Pictures.save(activity, "start-no-picker-light")

        shadowOf(app).checkActivities(false)
        activity.findViewById<View>(R.id.start_picture).performClick()
        assertNotNull(shadowOf(activity).nextStartedActivityForResult)
    }

    @Test
    fun `a backup can be put back from here`() {
        val activity = open()
        activity.findViewById<View>(R.id.start_restore).performClick()
        val opened = shadowOf(activity).nextStartedActivity
        assertTrue(opened.filterEquals(SettingsActivity.restore(app)))
        assertEquals(SettingsActivity::class.java.name, opened.component?.className)
    }
}
