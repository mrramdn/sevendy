package io.github.mrramdn.sevendy.main

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.View
import androidx.core.content.ContextCompat
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.Kind
import io.github.mrramdn.sevendy.core.Look
import io.github.mrramdn.sevendy.core.State
import io.github.mrramdn.sevendy.core.Wording
import io.github.mrramdn.sevendy.core.label
import io.github.mrramdn.sevendy.ui.Palette
import io.github.mrramdn.sevendy.ui.dp

/** What all days of one calendar write and paint with. */
class MonthPens(private val context: Context) {
    val palette = Palette(context)
    val number = Letters(context, R.font.semibold, weight = 600, R.dimen.month_number)
    val label = Letters(context, R.font.semibold, weight = 600, R.dimen.month_label)
    val shape = Paint(Paint.ANTI_ALIAS_FLAG)

    val main = color(R.color.main)
    val onMain = color(R.color.on_main)
    val text = color(R.color.text)
    val quiet = color(R.color.quiet)
    val touched = color(R.color.ripple)

    private fun color(id: Int): Int = ContextCompat.getColor(context, id)
}

/**
 * One day of the calendar: its number, a mark when there is something as every week, and a pill for what is not. It
 * draws all of that itself, because 42 days with several views each would be slow.
 */
@SuppressLint("ViewConstructor") // Only the grid makes it, never a layout.
class MonthCell(context: Context, private val pens: MonthPens) : View(context) {

    private val scale = maxOf(1f, resources.configuration.fontScale)
    private val circle = dp(28f) * scale
    private val pill = dp(17f) * scale
    private val gap = dp(2f)
    private val markGap = dp(3f)
    private val markTop = gap + circle + markGap
    private val markHeight = dp(3.5f)

    /** Also without a mark, so that the pills of one week stand level. */
    private val firstPill = markTop + markHeight + markGap
    private var day: MonthDay? = null

    init {
        val shape = GradientDrawable()
        shape.setColor(Color.WHITE)
        shape.cornerRadius = dp(12f)
        background = RippleDrawable(ColorStateList.valueOf(pens.touched), null, shape)
    }

    fun show(day: MonthDay) {
        if (day == this.day) return
        this.day = day
        // A screen reader says that it is picked.
        isSelected = day.isPicked
        contentDescription = spoken(day)
        invalidate()
    }

    /** "Senin 11 Januari, hari ini, 2 kelas, Kuis Mobile Programming" */
    private fun spoken(day: MonthDay): String {
        val (classes, others) = day.regular.partition { it.kind == Kind.CLASS }
        val parts = buildList {
            add(Wording.date(day.date, day.today))
            if (day.isToday) add(Wording.away(day.date, day.today).lowercase())
            if (classes.isNotEmpty()) add(context.getString(R.string.month_classes, classes.size))
            addAll(others.map { it.title })
            addAll(day.special.map { it.spoken() })
        }
        return parts.joinToString(", ")
    }

    private fun MonthEntry.spoken(): String {
        val title = line.event.title
        return when {
            // "Basis Data pindah"
            look == Look.OFF -> "$title ${line.label().lowercase()}"
            line.event.state == State.DONE -> context.getString(R.string.month_done, title)
            isOverdue -> context.getString(R.string.month_overdue, title)
            else -> title
        }
    }

    fun heightOfContent(): Float {
        val day = day ?: return 0f
        val lines = day.pills.size + if (day.more > 0) 1 else 0
        return firstPill + lines * (pill + gap) + gap
    }

    override fun onDraw(canvas: Canvas) {
        val day = day ?: return
        drawNumber(canvas, day)
        if (day.regular.isNotEmpty()) drawMark(canvas)
        var top = firstPill
        for (entry in day.pills) {
            drawPill(canvas, entry, top)
            top += pill + gap
        }
        if (day.more > 0) drawWords(canvas, "+${day.more}", top, pens.quiet)
    }

    private fun drawNumber(canvas: Canvas, day: MonthDay) {
        val middle = gap + circle / 2
        if (day.isToday) {
            pens.shape.color = pens.main
            canvas.drawCircle(width / 2f, middle, circle / 2, pens.shape)
        }
        if (day.isPicked && !day.isToday) drawRing(canvas, middle)
        val number = day.date.dayOfMonth.toString()
        val paint = pens.number.fitting(listOf(number), circle)
        paint.color = if (day.isToday) pens.onMain else if (day.isInMonth) pens.text else pens.quiet
        canvas.drawText(number, (width - paint.measureText(number)) / 2, middle + paint.toMiddle(), paint)
    }

    private fun drawRing(canvas: Canvas, middle: Float) {
        pens.shape.color = pens.text
        pens.shape.outlined(dp(2f)) { canvas.drawCircle(width / 2f, middle, circle / 2 - dp(1f), it) }
    }

    private fun drawMark(canvas: Canvas) {
        pens.shape.color = pens.quiet
        pens.shape.alpha = 0xB3
        val (left, right) = width / 2f - dp(8f) to width / 2f + dp(8f)
        val round = markHeight / 2
        canvas.drawRoundRect(left, markTop, right, markTop + markHeight, round, round, pens.shape)
    }

    private fun drawPill(canvas: Canvas, entry: MonthEntry, top: Float) {
        val coat = pens.palette.coat(entry.look, entry.color)
        val (left, right) = gap to width - gap
        val corner = dp(6f)
        pens.shape.color = coat.line ?: coat.ground
        if (coat.line == null) {
            canvas.drawRoundRect(left, top, right, top + pill, corner, corner, pens.shape)
        } else {
            val half = dp(0.5f)
            pens.shape.outlined(dp(1f)) {
                canvas.drawRoundRect(left + half, top + half, right - half, top + pill - half, corner, corner, it)
            }
        }
        drawWords(canvas, entry.line.label(), top, coat.ink, isStruck = entry.look == Look.OFF)
    }

    private fun drawWords(canvas: Canvas, words: String, top: Float, ink: Int, isStruck: Boolean = false) {
        val paint = pens.label.fitting(listOf(words), width - 4 * gap)
        paint.color = ink
        paint.isStrikeThruText = isStruck
        canvas.drawText(words, (width - paint.measureText(words)) / 2, top + pill / 2 + paint.toMiddle(), paint)
    }

    private fun Paint.outlined(width: Float, draw: (Paint) -> Unit) {
        style = Paint.Style.STROKE
        strokeWidth = width
        draw(this)
        style = Paint.Style.FILL
    }

    /** From the middle of a line to the place where its letters stand. */
    private fun Paint.toMiddle(): Float = -(fontMetrics.ascent + fontMetrics.descent) / 2
}
