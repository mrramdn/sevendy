package io.github.mrramdn.sevendy.ui

import android.content.Context
import android.graphics.Color
import androidx.annotation.ArrayRes
import androidx.annotation.ColorRes
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.Look

/** How a block is painted: its background, what is written on it, and the line around it if there is one. */
data class Coat(val ground: Int, val ink: Int, val line: Int? = null, val isDashed: Boolean = false)

/** With more of the strong colour the words on it would be harder to read, and with less nobody sees the difference. */
private const val PASSED = 0.25f

/**
 * The colours of the blocks, for the theme of [context]. One rule holds everywhere: the colour is that of the course, a
 * light block is as every week, and a dark one needs attention.
 */
class Palette(private val context: Context) {

    private val tints = colors(R.array.course_tint)
    private val texts = colors(R.array.course_text)
    private val solids = colors(R.array.course_solid)
    private val onSolids = colors(R.array.course_on_solid)

    /** [color] is the number that Timetable.colorOf gives to a course, null for what belongs to no course. */
    fun coat(look: Look, color: Int?): Coat = when (look) {
        Look.QUIET -> Coat(tints[place(color)], texts[place(color)])
        Look.STRONG -> Coat(solids[place(color)], onSolids[place(color)])
        Look.PAST -> Coat(neutral(R.color.tray), neutral(R.color.quiet))
        Look.OFF -> Coat(Color.TRANSPARENT, neutral(R.color.quiet), line = neutral(R.color.line))
        Look.UNSURE -> Coat(Color.TRANSPARENT, neutral(R.color.text), line = solids[place(color)], isDashed = true)
    }

    /** Behind words in a message. That stands on the tray, where the grey of a block can hardly be seen. */
    fun mark(color: Int?): Int = if (color == null) neutral(R.color.line) else tints[color]

    fun solid(color: Int?): Int = solids[place(color)]

    /** The part of a light block that has passed. What is written on it stays easy to read. */
    fun passed(color: Int?): Int = ColorUtils.blendARGB(tints[place(color)], solids[place(color)], PASSED)

    /** The grey at the end of each array is for what belongs to no course. */
    private fun place(color: Int?): Int = color ?: tints.lastIndex

    private fun neutral(@ColorRes id: Int): Int = ContextCompat.getColor(context, id)

    private fun colors(@ArrayRes id: Int): IntArray {
        val items = context.resources.obtainTypedArray(id)
        val colors = IntArray(items.length()) { items.getColor(it, 0) }
        items.recycle()
        return colors
    }
}
