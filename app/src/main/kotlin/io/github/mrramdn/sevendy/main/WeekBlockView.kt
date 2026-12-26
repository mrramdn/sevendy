package io.github.mrramdn.sevendy.main

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.StaticLayout
import android.view.View
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.withTranslation
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.Look
import io.github.mrramdn.sevendy.ui.Coat
import io.github.mrramdn.sevendy.ui.Palette
import io.github.mrramdn.sevendy.ui.dp

/** What all blocks of one page write and paint with. */
class WeekPens(context: Context) {
    val palette = Palette(context)
    val ground = ContextCompat.getColor(context, R.color.ground)
    val title =
        Letters(context, R.font.semibold, weight = 600, R.dimen.week_title, smallest = R.dimen.week_title_smallest)
    val place =
        Letters(context, R.font.regular, weight = 400, R.dimen.week_place, smallest = R.dimen.week_title_smallest)
    val titleLine = context.resources.getDimension(R.dimen.week_title_line)
    val placeLine = context.resources.getDimension(R.dimen.week_place_line)
}

/**
 * One entry in the week: its title, and its place when there is room for it. It draws its words itself, because how
 * they are written depends on how much fits in the size that the hours give it.
 */
@SuppressLint("ViewConstructor") // Only the page and the grid make it, never a layout.
class WeekBlockView(context: Context, private val pens: WeekPens) : View(context) {

    private var entry: WeekEntry? = null
    private var ink = 0
    private var side = 0f
    private var titleTop = 0f
    private var title: StaticLayout? = null
    private var place: StaticLayout? = null

    init {
        setPadding(0, dp(5f).toInt(), 0, dp(4f).toInt())
    }

    fun show(entry: WeekEntry) {
        if (entry == this.entry) return
        this.entry = entry
        val coat = pens.palette.coat(entry.look, entry.color)
        ink = coat.ink
        background = background(coat)
        contentDescription = entry.spoken
        writeAgain()
    }

    private fun background(coat: Coat): RippleDrawable {
        val shape = GradientDrawable()
        shape.cornerRadius = dp(9f)
        // The lines of the hours must not go through the words of a block that is only an outline.
        shape.setColor(if (coat.line == null) coat.ground else pens.ground)
        if (coat.line != null) shape.setStroke(resources.getDimensionPixelSize(R.dimen.block_stroke), coat.line)
        val touched = ColorUtils.setAlphaComponent(coat.ink, 0x26)
        return RippleDrawable(ColorStateList.valueOf(touched), shape, shape.constantState?.newDrawable())
    }

    /** The grid says how high it is. Above the hours it is as high as one line. */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val oneLine = paddingTop + pens.titleLine.toInt() + paddingBottom
        setMeasuredDimension(
            getDefaultSize(suggestedMinimumWidth, widthMeasureSpec),
            resolveSize(maxOf(oneLine, suggestedMinimumHeight), heightMeasureSpec),
        )
    }

    override fun onSizeChanged(width: Int, height: Int, oldWidth: Int, oldHeight: Int) = writeAgain()

    private fun writeAgain() {
        val entry = entry ?: return
        // Entries at the same time leave each other hardly any room, and then every letter counts.
        val isNarrow = width < dp(40f)
        side = when {
            isNarrow -> dp(2f)
            // With the weekend next to it, "Ruang 401" just fits like this on a phone of 360 dp.
            width < dp(60f) -> dp(3f)
            else -> dp(6f)
        }
        val inside = (width - 2 * side).toInt()
        if (inside <= 0) return
        val room = height - paddingTop - paddingBottom
        val lines = maxOf(1, (room / pens.titleLine).toInt())
        val parts = if (lines == 1) listOf(entry.title) else entry.title.split(' ')
        val paint = pens.title.fitting(parts, inside.toFloat())
        val words = if (isNarrow || lines == 1) entry.title else paint.cutWords(entry.title, inside)
        val title = paint.write(words, inside, lines, pens.titleLine)
        this.title = title
        val linesLeft = ((room - title.lineCount * pens.titleLine) / pens.placeLine).toInt()
        val hasPlace = entry.place.isNotEmpty() && linesLeft > 0 && !isNarrow
        place = if (hasPlace) writePlace(entry.place, inside, linesLeft) else null
        // Small letters would stand too high in a pill that is made for large ones.
        val isOneLine = lines == 1 && !hasPlace
        titleTop = if (isOneLine) (height - title.height) / 2f else paddingTop.toFloat()
        invalidate()
    }

    private fun writePlace(words: String, inside: Int, lines: Int): StaticLayout {
        val paint = pens.place.fitting(listOf(words), inside.toFloat())
        return paint.write(paint.cutWords(words, inside), inside, lines, pens.placeLine)
    }

    override fun onDraw(canvas: Canvas) {
        val title = title ?: return
        // The paints belong to all blocks of the page.
        title.paint.color = ink
        title.paint.isStrikeThruText = entry?.look == Look.OFF
        canvas.withTranslation(side, titleTop) { title.draw(this) }
        place?.let {
            it.paint.color = ink
            val top = titleTop + title.lineCount * pens.titleLine
            canvas.withTranslation(side, top) { it.draw(this) }
        }
    }
}
