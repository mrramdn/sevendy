package io.github.mrramdn.sevendy.main

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.Event
import io.github.mrramdn.sevendy.core.WeekBlock
import io.github.mrramdn.sevendy.ui.dp
import java.time.LocalDateTime
import kotlin.math.roundToInt

/** The hours of a week from top to bottom and its days from left to right, with a view for each block. */
class WeekGrid(context: Context, attrs: AttributeSet?) : ViewGroup(context, attrs) {

    private val gutter = resources.getDimension(R.dimen.week_gutter)
    private val end = resources.getDimension(R.dimen.week_end)

    /** How high an hour is. Grows with the letters, or there would be room for fewer of them. */
    val hour = dp(50f) * maxOf(1f, resources.configuration.fontScale)

    private val linePaint = Paint().apply {
        color = ContextCompat.getColor(context, R.color.line)
        strokeWidth = dp(1f)
    }
    private val hourPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.quiet)
        typeface = ResourcesCompat.getFont(context, R.font.regular)
        textSize = resources.getDimension(R.dimen.week_hour)
        fontFeatureSettings = "tnum"
        textAlign = Paint.Align.RIGHT
    }
    private val nowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ContextCompat.getColor(context, R.color.now) }

    /** Around the line for now, because its red is about as light as a block that needs attention. */
    private val edgePaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ContextCompat.getColor(context, R.color.ground) }

    private var week: Week? = null
    private var now: LocalDateTime? = null

    /** The place of each child, with the number of its column. */
    private var places: List<Pair<Int, WeekBlock>> = emptyList()

    init {
        setWillNotDraw(false)
    }

    fun show(week: Week, pens: WeekPens, onOpen: (Event) -> Unit) {
        this.week = week
        val blocks = week.days.flatMapIndexed { column, day -> day.between.map { column to it } }
        while (childCount > blocks.size) removeViewAt(childCount - 1)
        while (childCount < blocks.size) addView(WeekBlockView(context, pens))
        blocks.forEachIndexed { index, (_, block) ->
            val entry = block.second
            val view = getChildAt(index) as WeekBlockView
            view.show(entry)
            view.setOnClickListener { onOpen(entry.line.event) }
        }
        places = blocks.map { (column, block) -> column to block.first }
        requestLayout()
        invalidate()
    }

    fun showNow(now: LocalDateTime) {
        this.now = now
        invalidate()
    }

    /** How far below the top [minute] of the day is. */
    fun heightOf(minute: Int): Float = (minute / 60f - checkNotNull(week).firstHour) * hour

    private fun columnWidth(): Float = (width - gutter - end) / checkNotNull(week).days.size

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val hours = week?.let { it.lastHour - it.firstHour } ?: 0
        // The number of the last hour stands below its line.
        val height = hours * hour + hourPaint.fontSpacing + dp(4f)
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), height.roundToInt())
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        places.forEachIndexed { index, (column, block) ->
            val lane = (columnWidth() - dp(3f)) / block.lanes
            val from = gutter + column * columnWidth() + dp(1.5f) + block.lane * lane
            val gap = if (block.lanes > 1) dp(1f) else 0f
            getChildAt(index).place(
                from.roundToInt(),
                (heightOf(block.from) + dp(1f)).roundToInt(),
                (from + lane - gap).roundToInt(),
                (heightOf(block.to) - dp(1f)).roundToInt(),
            )
        }
    }

    private fun View.place(left: Int, top: Int, right: Int, bottom: Int) {
        measure(
            MeasureSpec.makeMeasureSpec(right - left, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(bottom - top, MeasureSpec.EXACTLY),
        )
        layout(left, top, right, bottom)
    }

    override fun onDraw(canvas: Canvas) {
        val week = week ?: return
        for (number in week.firstHour..week.lastHour) {
            val y = heightOf(number * 60)
            // At the top there is the line below the days already.
            if (number > week.firstHour) canvas.drawLine(gutter, y, width.toFloat(), y, linePaint)
            val words = number.toString().padStart(2, '0')
            canvas.drawText(words, gutter - dp(6f), y + dp(2f) - hourPaint.fontMetrics.ascent, hourPaint)
        }
    }

    /** The present time lies over the blocks. */
    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        val now = now ?: return
        val week = week ?: return
        val column = week.days.indexOfFirst { it.date == now.toLocalDate() }
        if (column < 0 || now.hour !in week.firstHour until week.lastHour) return
        val x = gutter + column * columnWidth()
        val y = heightOf(now.hour * 60 + now.minute)
        canvas.drawNow(x, y, thicker = dp(1.5f), edgePaint)
        canvas.drawNow(x, y, thicker = 0f, nowPaint)
    }

    private fun Canvas.drawNow(x: Float, y: Float, thicker: Float, paint: Paint) {
        drawRect(x, y - dp(1f) - thicker, x + columnWidth(), y + dp(1f) + thicker, paint)
        drawCircle(x, y, dp(5f) + thicker, paint)
    }

    /** Day by day, as the blocks were added. Android would go from left to right through all days first. */
    override fun addChildrenForAccessibility(children: ArrayList<View>) {
        for (index in 0 until childCount) {
            children.add(getChildAt(index))
        }
    }
}
