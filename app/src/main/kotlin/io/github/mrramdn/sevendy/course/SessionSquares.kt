package io.github.mrramdn.sevendy.course

import android.content.Context
import android.graphics.Canvas
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import io.github.mrramdn.sevendy.core.Attendance
import io.github.mrramdn.sevendy.core.Presence
import io.github.mrramdn.sevendy.ui.dp
import kotlin.math.min

/** With more of them in a row the squares would be too small. Most courses have 13 to 16 classes in a term. */
private const val MOST_IN_A_ROW = 18

/** So many squares stand in a row for all of these courses, so that they are equally large and below each other. */
fun List<Attendance>.squaresInRow(): Int = maxOfOrNull { course ->
    val classes = course.sessions.size.coerceAtLeast(1)
    roundedUp(classes, roundedUp(classes, MOST_IN_A_ROW))
} ?: 1

private fun roundedUp(count: Int, size: Int): Int = (count + size - 1) / size

/** One small square for each class of a course. Whoever cannot see them hears it from the block they are in. */
class SessionSquares @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {

    private val painter = PresencePainter(this)
    private val space = dp(4f)
    private val place = RectF()
    private var classes: List<Presence> = emptyList()
    private var inRow = 1
    private var color: Int? = null

    fun show(classes: List<Presence>, inRow: Int, color: Int?) {
        this.classes = classes
        this.inRow = inRow
        this.color = color
        requestLayout()
        invalidate()
    }

    private fun side(width: Int): Float = min(dp(20f), (width + space) / inRow - space)

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val rows = roundedUp(classes.size, inRow)
        setMeasuredDimension(width, (rows * (side(width) + space) - space).coerceAtLeast(0f).toInt())
    }

    override fun onDraw(canvas: Canvas) {
        val side = side(width)
        classes.forEachIndexed { index, presence ->
            val left = index % inRow * (side + space)
            val top = index / inRow * (side + space)
            place.set(left, top, left + side, top + side)
            painter.draw(canvas, presence, color, place, corner = side / 5)
        }
    }
}
