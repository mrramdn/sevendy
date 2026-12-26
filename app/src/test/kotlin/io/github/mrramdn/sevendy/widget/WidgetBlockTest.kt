package io.github.mrramdn.sevendy.widget

import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.annotation.IdRes
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.Sample
import io.github.mrramdn.sevendy.SevendyApp
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * On the home screen of HyperOS, all shapes from a layout get the colour set last, and a tint in the layout wins over
 * the colour that is sent. No test can draw that, so these look at who brings the shape and the colour.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "in-rID-w390dp-h848dp-xhdpi")
class WidgetBlockTest {

    private val app = RuntimeEnvironment.getApplication() as SevendyApp

    private fun View.ground(@IdRes id: Int): ImageView = findViewById(id)

    @Test
    fun `the layout of a row has neither the shape nor the colour of its block`() {
        val rows = mapOf(
            R.layout.widget_row to R.id.widget_block,
            R.layout.widget_row_narrow to R.id.widget_block,
            R.layout.widget_task to R.id.widget_task_ground,
        )
        for ((layout, id) in rows) {
            val name = app.resources.getResourceEntryName(layout)
            val ground = LayoutInflater.from(app).inflate(layout, FrameLayout(app), false).ground(id)
            assertNull(name, ground.drawable)
            assertNull(name, ground.imageTintList)
        }
    }

    /** Its layout has two examples for the list of widgets. Neither may be left once the widget has its own entries. */
    @Test
    fun `both shapes of the next entry are sent along`() {
        Sample.fillMidterm(app)
        val agenda = runBlocking { app.store.agenda() }
        val views = NextViews(app, agenda, Sample.midterm).of(WidgetSize(168, 180, fontScale = 1f))
        val widget = views.apply(app, FrameLayout(app))
        val grounds = listOf(R.id.widget_first_ground, R.id.widget_second_ground).map { widget.ground(it) }
        grounds.forEach { it.setImageDrawable(null) }
        views.reapply(app, widget)
        for (ground in grounds) {
            val name = app.resources.getResourceEntryName(ground.id)
            assertNotNull(name, ground.drawable)
            assertNull(name, ground.imageTintList)
        }
    }
}
