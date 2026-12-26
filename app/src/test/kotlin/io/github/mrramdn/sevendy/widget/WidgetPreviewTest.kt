package io.github.mrramdn.sevendy.widget

import android.view.LayoutInflater
import android.widget.FrameLayout
import android.widget.TextView
import androidx.annotation.LayoutRes
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.SevendyApp
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The pictures in the list of widgets of the phone. The light ones without a wallpaper are the files widget_preview… in
 * res/drawable-nodpi: copy them there when a widget looks different.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "in-rID-w390dp-h848dp-xhdpi")
class WidgetPreviewTest {

    private val app = RuntimeEnvironment.getApplication() as SevendyApp

    private fun draw(name: String, @LayoutRes layout: Int, width: Int, height: Int, edge: Int) {
        val view = LayoutInflater.from(app).inflate(layout, FrameLayout(app), false).laidOut(width, height)
        view.assertNothingIsCut(name)
        for (text in view.texts()) assertEquals(text.text.toString(), 0, text.ellipsis())
        view.save("widget-preview-$name", edge)
    }

    private fun TextView.ellipsis(): Int = layout.getEllipsisCount(layout.lineCount - 1)

    private fun drawAll(theme: String, edge: Int) {
        draw("next-$theme", R.layout.widget_next, 170, 170, edge)
        draw("agenda-$theme", R.layout.widget_preview, 330, 150, edge)
        draw("tasks-$theme", R.layout.widget_preview_tasks, 330, 150, edge)
    }

    @Test
    fun `in the light theme, for older phones as well`() = drawAll("light", edge = 0)

    @Test
    @Config(qualifiers = "+night")
    fun `in the dark theme`() = drawAll("dark", edge = 16)
}
