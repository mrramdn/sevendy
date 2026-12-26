package io.github.mrramdn.sevendy.ui

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.view.children
import io.github.mrramdn.sevendy.R

/** Views next to each other, or below each other when the text is large. */
open class SideBySide @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    LinearLayout(context, attrs) {

    /** The views in the order of the layout, with the widths they have next to each other. */
    private var places: List<Pair<View, ViewGroup.LayoutParams>> = emptyList()

    init {
        if (dividerDrawable == null) dividerDrawable = AppCompatResources.getDrawable(context, R.drawable.gap_8)
        showDividers = SHOW_DIVIDER_MIDDLE
        // The text in one of them can take two lines, and the other one still begins at the same top.
        isBaselineAligned = false
    }

    override fun onFinishInflate() {
        super.onFinishInflate()
        places = children.map { it to it.layoutParams }.toList()
        if (context.hasLargeText) stand(isColumn = true)
    }

    fun stand(isColumn: Boolean) {
        if (isColumn == (orientation == VERTICAL)) return
        orientation = if (isColumn) VERTICAL else HORIZONTAL
        removeAllViews()
        if (isColumn) {
            val views = places.map { (view, _) -> view }
            topToBottom(views).forEach { addView(it, LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT) }
        } else {
            places.forEach { (view, width) -> addView(view, width) }
        }
    }

    protected open fun topToBottom(views: List<View>): List<View> = views
}

/** Buttons. The main one stands last in the layout: on the right, under the thumb. In a column it is on top. */
class ButtonRow @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : SideBySide(context, attrs) {

    override fun topToBottom(views: List<View>): List<View> = views.reversed()
}
