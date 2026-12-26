package io.github.mrramdn.sevendy.main

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.isVisible
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.Wording
import io.github.mrramdn.sevendy.ui.dp
import java.time.DayOfWeek
import java.time.LocalDate
import kotlin.math.roundToInt

private const val DAYS_A_WEEK = 7

/** The calendar of a month: the names of the days, four to six weeks, and the line below them. */
@SuppressLint("ViewConstructor") // Only the adapter makes it, never a layout.
class MonthGrid(context: Context, private val onPick: (LocalDate) -> Unit) : ViewGroup(context) {

    private val side = dp(8f)
    private val scale = maxOf(1f, resources.configuration.fontScale)
    private val pens = MonthPens(context)
    private val namePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.quiet)
        typeface = ResourcesCompat.getFont(context, R.font.regular)
        textSize = resources.getDimension(R.dimen.month_name)
        textAlign = Paint.Align.CENTER
    }
    private val linePaint = Paint().apply { color = ContextCompat.getColor(context, R.color.line) }
    private val namesTop = dp(4f)
    private val weeksTop = namesTop + namePaint.fontSpacing + dp(2f)

    private var count = 0

    init {
        setWillNotDraw(false)
    }

    /** The cells of an earlier month are used again. */
    fun show(days: List<MonthDay>) {
        while (childCount < days.size) addView(MonthCell(context, pens))
        count = days.size
        cells().forEachIndexed { index, cell ->
            cell.isVisible = index < count
            if (index < count) {
                cell.show(days[index])
                cell.setOnClickListener { onPick(days[index].date) }
            }
        }
        requestLayout()
        invalidate()
    }

    private fun cells(): List<MonthCell> = List(childCount) { getChildAt(it) as MonthCell }

    /** A week is as high as its fullest day needs. */
    private fun weekHeights(): List<Int> = cells().take(count).chunked(DAYS_A_WEEK).map { week ->
        maxOf(dp(62f) * scale, week.maxOf { it.heightOfContent() }).roundToInt()
    }

    private fun cellWidth(): Float = (width - 2 * side) / DAYS_A_WEEK

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        // The line below the weeks, with room on both sides of it.
        val height = weeksTop + weekHeights().sum() + dp(6f) + dp(1f) + dp(12f)
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), height.roundToInt())
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        var y = weeksTop.roundToInt()
        weekHeights().forEachIndexed { week, height ->
            for (day in 0 until DAYS_A_WEEK) {
                val x = (side + day * cellWidth()).roundToInt()
                val end = (side + (day + 1) * cellWidth()).roundToInt()
                val cell = getChildAt(week * DAYS_A_WEEK + day)
                cell.measure(
                    MeasureSpec.makeMeasureSpec(end - x, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY),
                )
                cell.layout(x, y, end, y + height)
            }
            y += height
        }
    }

    /** The names are only drawn: for a screen reader every cell says its own day. */
    override fun onDraw(canvas: Canvas) {
        for (day in DayOfWeek.entries) {
            val x = side + (day.ordinal + 0.5f) * cellWidth()
            canvas.drawText(Wording.shortDay(day), x, namesTop - namePaint.fontMetrics.ascent, namePaint)
        }
        val y = height - dp(12f)
        canvas.drawRect(0f, y - dp(1f), width.toFloat(), y, linePaint)
    }
}
