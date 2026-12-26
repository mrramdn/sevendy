package io.github.mrramdn.sevendy.ui

import android.content.Context
import android.util.AttributeSet
import android.widget.LinearLayout

/** A row with the day to the left of its block, or above it when the text is large. */
class DayRowLayout @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    LinearLayout(context, attrs) {

    init {
        orientation = if (context.hasLargeText) VERTICAL else HORIZONTAL
        val left = if (context.hasLargeText) 16f else 8f
        setPadding(dp(left).toInt(), 0, dp(16f).toInt(), 0)
    }

    override fun onFinishInflate() {
        super.onFinishInflate()
        if (orientation == HORIZONTAL) return
        for (i in 0 until childCount) {
            getChildAt(i).layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        }
    }
}
