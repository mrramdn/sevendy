package io.github.mrramdn.sevendy.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.util.AttributeSet
import com.google.android.material.textview.MaterialTextView
import io.github.mrramdn.sevendy.core.Look

/** A stretch of a message to mark, in the colour of its course. A dashed line below it stands for "is this right?". */
data class MarkedWords(val range: IntRange, val color: Int?, val isSure: Boolean)

/** The text of a message, with the words marked that became part of an entry. Of Material, for its line height. */
class MessageView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    MaterialTextView(context, attrs) {

    private val palette = Palette(context)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dashes = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1.5f)
        pathEffect = DashPathEffect(floatArrayOf(dp(4f), dp(2.5f)), 0f)
    }
    private val box = RectF()
    private var marks: List<MarkedWords> = emptyList()

    init {
        // The marks reach a little outside the letters.
        val side = dp(3f).toInt()
        setPadding(paddingLeft + side, paddingTop, paddingRight + side, paddingBottom)
    }

    fun show(message: String, marks: List<MarkedWords>) {
        this.marks = marks
        val words = SpannableString(message)
        for (mark in marks.filter { it.isSure }) {
            val ink = ForegroundColorSpan(palette.coat(Look.QUIET, mark.color).ink)
            words.setSpan(ink, mark.range.first, mark.range.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        text = words
    }

    override fun onDraw(canvas: Canvas) {
        val saved = canvas.save()
        canvas.translate(totalPaddingLeft.toFloat(), totalPaddingTop.toFloat())
        for (mark in marks) {
            drawMark(canvas, mark)
        }
        canvas.restoreToCount(saved)
        super.onDraw(canvas)
    }

    private fun drawMark(canvas: Canvas, mark: MarkedWords) {
        paint.color = palette.mark(mark.color)
        dashes.color = palette.solid(mark.color)
        val from = mark.range.first
        val to = mark.range.last + 1
        // A stretch that goes on in the next line gets a box in each of them.
        for (line in layout.getLineForOffset(from)..layout.getLineForOffset(to)) {
            val start = maxOf(from, layout.getLineStart(line))
            val end = minOf(to, layout.getLineVisibleEnd(line))
            if (start >= end) continue
            // At the very end of a line the next place is at the beginning of the line below it.
            val isWholeRest = end == layout.getLineVisibleEnd(line)
            val right = if (isWholeRest) layout.getLineRight(line) else layout.getPrimaryHorizontal(end)
            val baseline = layout.getLineBaseline(line)
            val letters = getPaint().fontMetrics
            box.set(layout.getPrimaryHorizontal(start), baseline + letters.ascent, right, baseline + letters.descent)
            if (mark.isSure) {
                box.inset(dp(-2.5f), dp(-1f))
                canvas.drawRoundRect(box, dp(5f), dp(5f), paint)
            } else {
                canvas.drawLine(box.left, box.bottom, box.right, box.bottom, dashes)
            }
        }
    }
}
