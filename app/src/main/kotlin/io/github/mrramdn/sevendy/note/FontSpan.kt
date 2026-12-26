package io.github.mrramdn.sevendy.note

import android.content.Context
import android.graphics.Typeface
import android.text.TextPaint
import android.text.style.MetricAffectingSpan
import androidx.core.content.res.ResourcesCompat
import io.github.mrramdn.sevendy.R

/**
 * Letters of another weight, and of another [size] when that is given, in px. What Android has for this only takes a
 * font of the app from version 9 on.
 */
open class FontSpan(private val font: Typeface?, private val size: Float? = null) : MetricAffectingSpan() {

    override fun updateMeasureState(paint: TextPaint) = change(paint)
    override fun updateDrawState(paint: TextPaint) = change(paint)

    private fun change(paint: TextPaint) {
        paint.typeface = font
        if (size != null) paint.textSize = size
    }
}

val Context.semibold: Typeface? get() = ResourcesCompat.getFont(this, R.font.semibold)
