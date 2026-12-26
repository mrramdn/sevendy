package io.github.mrramdn.sevendy.main

import android.content.Context
import android.content.res.Configuration
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.view.ContextThemeWrapper
import androidx.annotation.DimenRes
import androidx.annotation.FontRes
import androidx.core.content.res.ResourcesCompat
import io.github.mrramdn.sevendy.R

private const val LARGEST = 1.3f

/** How wide the letters are, in percent. The font has nothing narrower than the last one. */
private val WIDTHS = listOf(100, 85, 75)

/**
 * For the week and the grid of the month. Their letters grow to at most 1.3 times, because larger ones do not fit in
 * a column. "Hari" and the rows below the month show the same entries in full size.
 */
fun Context.forCalendar(): Context {
    val smaller = Configuration(resources.configuration)
    smaller.fontScale = minOf(smaller.fontScale, LARGEST)
    return ContextThemeWrapper(createConfigurationContext(smaller), R.style.Theme_Sevendy)
}

/**
 * One kind of writing that becomes narrower when it has to, and after that smaller: first not larger than usual, and in
 * the end as small as [smallest].
 */
class Letters(
    context: Context,
    @FontRes font: Int,
    weight: Int,
    @DimenRes size: Int,
    @DimenRes smallest: Int = size,
) {

    // Made once, because making a variation of a font takes too long for every block of a week.
    private val paints: List<TextPaint>

    init {
        val large = context.resources.getDimension(size)
        val scale = maxOf(1f, context.resources.configuration.fontScale)
        val usual = large / scale
        val smaller = listOf((large + usual) / 2, usual, context.resources.getDimension(smallest) / scale)
        val sizes = WIDTHS.map { it to large } + smaller.map { WIDTHS.last() to it }
        paints = sizes.map { (width, height) ->
            TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply {
                typeface = ResourcesCompat.getFont(context, font)
                textSize = height
                fontFeatureSettings = "tnum"
                fontVariationSettings = "'wdth' $width, 'wght' $weight"
            }
        }
    }

    /** The largest letters with which each of [parts] fits in [width]. */
    fun fitting(parts: List<String>, width: Float): TextPaint =
        paints.find { paint -> parts.all { paint.measureText(it) <= width } } ?: paints.last()
}

/** Cuts every word that is wider than [width]. Android would go on with the rest of it in the next line. */
fun TextPaint.cutWords(words: String, width: Int): String = words.split(' ').joinToString(" ") {
    TextUtils.ellipsize(it, this, width.toFloat(), TextUtils.TruncateAt.END)
}

/** Writes [words] below each other in [width]. What does not fit in [maxLines] is cut with an ellipsis. */
fun TextPaint.write(words: String, width: Int, maxLines: Int, lineHeight: Float): StaticLayout {
    val metrics = fontMetricsInt
    return StaticLayout.Builder.obtain(words, 0, words.length, this, width)
        .setIncludePad(false)
        .setLineSpacing(lineHeight - (metrics.descent - metrics.ascent), 1f)
        .setMaxLines(maxLines)
        .setEllipsize(TextUtils.TruncateAt.END)
        .build()
}
