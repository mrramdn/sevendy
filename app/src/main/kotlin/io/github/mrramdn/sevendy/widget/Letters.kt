package io.github.mrramdn.sevendy.widget

import android.content.Context
import android.graphics.Typeface
import android.text.StaticLayout
import android.text.TextPaint
import android.util.TypedValue
import android.widget.RemoteViews
import androidx.annotation.DimenRes
import androidx.annotation.IdRes

/** The letters become smaller by so much, until the words fit. */
private const val STEP = 0.96f

/** So much smaller they may be to stay on one line. */
private const val ONE_LINE_SHARE = 0.9f

/** How small they may become for a title that is too long or has a very long word, as a part of the usual size. */
private const val TITLE_SHARE = 0.7f
private const val TEXT_SHARE = 0.85f

/** Words of which is known how they fit: letters of [size] pixels, on at most [lines] lines of [lineHeight]. */
class Words(val text: String, val size: Float, val lines: Int, private val lineHeight: Float) {

    val height: Float get() = if (text.isEmpty()) 0f else lineHeight * lines

    /** Only the first line, and the rest is cut off. */
    fun inOneLine() = Words(text, size, 1, lineHeight)

    fun showIn(views: RemoteViews, @IdRes id: Int) {
        views.setTextViewText(id, text)
        views.setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_PX, size)
        views.setInt(id, "setMaxLines", lines)
    }
}

/**
 * Finds out how words fit, in the font that the home screen draws them with. [width] is the room for them in pixels.
 * A widget cannot do that by itself: it would break a long word in two.
 */
class Letters(private val context: Context, width: Float) {

    /**
     * A little less than there is, because the home screen rounds the sides of the text to whole pixels. Some home
     * screens make a widget narrower than it allows.
     */
    private val width = (width.toInt() - 2).coerceAtLeast(1)

    private val fontScale = context.resources.configuration.fontScale
    private val regular = Typeface.create("sans-serif", Typeface.NORMAL)
    private val strong = Typeface.create("sans-serif-medium", Typeface.NORMAL)

    /**
     * On one line, or else on two. A little smaller when that saves the second line, and much smaller only when a word
     * is too wide or two lines are not enough. [share] makes all of it larger or smaller to begin with.
     */
    fun fit(text: String, @DimenRes letters: Int, isTitle: Boolean = false, share: Float = 1f): Words {
        val usual = context.resources.getDimension(letters)
        val largest = usual * share
        val smallest = usual / maxOf(fontScale, 1f) * if (isTitle) TITLE_SHARE else TEXT_SHARE
        val pen = penFor(isTitle)
        val inOneLine = pen.apply { textSize = largest }.let { width / it.measureText(text) }
        if (inOneLine >= ONE_LINE_SHARE) return pen.words(text, largest * minOf(inOneLine, 1f))
        var size = largest
        while (!pen.fits(text, size) && size * STEP >= smallest) size *= STEP
        return pen.words(text, size)
    }

    /** So much of their usual size, 1 at most, the [letters] may have to show each of these [lines] whole. */
    fun shareFor(lines: List<String>, @DimenRes letters: Int, isTitle: Boolean = false): Float {
        val pen = penFor(isTitle).apply { textSize = context.resources.getDimension(letters) }
        val longest = lines.maxOf { pen.measureText(it) }
        return if (longest <= width) 1f else width / longest
    }

    private fun penFor(isTitle: Boolean) = TextPaint().apply { typeface = if (isTitle) strong else regular }

    private fun TextPaint.fits(text: String, size: Float): Boolean {
        textSize = size
        return layout(text).lineCount <= 2 && text.split(' ').all { measureText(it) <= width }
    }

    private fun TextPaint.words(text: String, size: Float): Words {
        textSize = size
        val layout = layout(text)
        return Words(text, size, layout.lineCount.coerceAtMost(2), layout.height.toFloat() / layout.lineCount)
    }

    private fun TextPaint.layout(text: String): StaticLayout =
        // One more, or a line that fits exactly could be broken.
        StaticLayout.Builder.obtain(text, 0, text.length, this, width + 1).setIncludePad(false).build()
}
