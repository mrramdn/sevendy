package io.github.mrramdn.sevendy.timetable

import android.view.View
import io.github.mrramdn.sevendy.Pictures
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.Break
import io.github.mrramdn.sevendy.waitUntil
import java.time.LocalDate
import org.junit.Assert.assertEquals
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
class BreaksSheetTest {

    private fun TimetableActivity.openBreaks(): View {
        findViewById<View>(R.id.timetable_breaks).performClick()
        idle()
        return supportFragmentManager.fragments.filterIsInstance<BreaksSheet>().single().requireView()
    }

    @Test
    fun `the list of breaks`() {
        fill(listOf(exams, Break(LocalDate.of(2027, 3, 17), LocalDate.of(2027, 3, 17))))
        val screen = open()
        screen.openBreaks()
        Pictures.save(screen, "timetable-breaks-light")
    }

    @Test
    @Config(qualifiers = "+night")
    fun `the list of breaks in the dark`() {
        fill()
        val screen = open()
        screen.openBreaks()
        Pictures.save(screen, "timetable-breaks-dark")
    }

    @Test
    fun `the list of breaks with large text`() {
        RuntimeEnvironment.setFontScale(2f)
        fill()
        val screen = open()
        screen.openBreaks()
        Pictures.save(screen, "timetable-breaks-large")
    }

    @Test
    fun `no breaks yet`() {
        fill(breaks = emptyList())
        val screen = open()
        assertEquals("Belum diisi", screen.note(R.id.timetable_breaks))
        val sheet = screen.openBreaks()
        assertTrue(sheet.findViewById<View>(R.id.breaks_none).isShown)
        Pictures.save(screen, "timetable-breaks-none-light")

        sheet.findViewById<View>(R.id.breaks_add).performClick()
        idle()
        screen.pick(exams.from, exams.to)
        waitUntil("the break is saved") { agenda().timetable.breaks == listOf(exams) }
    }

    @Test
    fun `a break is deleted, and that can be undone`() {
        fill()
        val screen = open()
        val sheet = screen.openBreaks()
        sheet.findViewById<View>(R.id.break_delete).performClick()
        waitUntil("the break is gone") { agenda().timetable.breaks.isEmpty() }
        val undo = com.google.android.material.R.id.snackbar_action
        waitUntil("undo is offered") { screen.findViewById<View>(undo)?.isShown == true }
        assertTrue(screen.supportFragmentManager.fragments.none { it is BreaksSheet })
        screen.findViewById<View>(undo).performClick()
        waitUntil("the break is back") { agenda().timetable.breaks == listOf(exams) }
    }
}
