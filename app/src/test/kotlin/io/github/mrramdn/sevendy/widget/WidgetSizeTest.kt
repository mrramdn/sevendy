package io.github.mrramdn.sevendy.widget

import android.widget.FrameLayout
import io.github.mrramdn.sevendy.Sample
import io.github.mrramdn.sevendy.SevendyApp
import kotlinx.coroutines.runBlocking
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
class WidgetSizeTest {

    @Test
    fun `the number of rows grows with the height`() {
        fun rows(height: Int, fontScale: Float = 1f) = WidgetSize(280, height, fontScale).rows
        assertEquals(1, rows(0))
        assertEquals("two cells", 1, rows(110))
        assertEquals("three cells", 3, rows(180))
        assertEquals("four cells", 4, rows(250))
        assertEquals("never more than five", 5, rows(900))
        assertEquals("large text", 1, rows(180, fontScale = 2f))
    }

    @Test
    fun `the hour stands above the title when there is little room`() {
        assertFalse(WidgetSize(250, 110, 1f).isNarrow)
        assertTrue(WidgetSize(180, 110, 1f).isNarrow)
        assertTrue(WidgetSize(280, 110, 2f).isNarrow)
        assertFalse("no room for the place", WidgetSize(280, 110, 2f).hasDetails)
    }

    @Test
    fun `tasks that do not fit leave room for a line that counts them`() {
        fun room(height: Int, count: Int, fontScale: Float = 1f) = WidgetSize(340, height, fontScale).roomFor(count)
        assertEquals("all of them", TaskRoom(3, hasMore = false, hasDetails = true), room(180, 3))
        assertEquals("one row less for the line", TaskRoom(2, hasMore = true, hasDetails = true), room(180, 4))
        assertEquals(TaskRoom(1, hasMore = true, hasDetails = true), room(110, 4))
        assertEquals("never more than five", TaskRoom(5, hasMore = true, hasDetails = true), room(900, 9))
        assertEquals("a task before the line", TaskRoom(1, hasMore = false, hasDetails = true), room(110, 4, 2f))
        assertEquals("and the title before the day", TaskRoom(1, hasMore = false, hasDetails = false), room(80, 4, 2f))
    }

    /** No home screen should, but one can say so. The widget is drawn while the app starts, and would end it. */
    @Test
    fun `a size without room for a single letter does no harm`() {
        val app = RuntimeEnvironment.getApplication() as SevendyApp
        Sample.fillMidterm(app)
        val agenda = runBlocking { app.store.agenda() }
        for (scale in listOf(1f, 2f)) for (width in listOf(1, 20, 36, 60)) for (height in listOf(1, 40, 110)) {
            for (kind in WidgetKind.entries) {
                val views = kind.views(app, agenda, Sample.midterm).of(WidgetSize(width, height, scale))
                views.apply(app, FrameLayout(app)).laidOut(width, height)
            }
        }
    }
}
