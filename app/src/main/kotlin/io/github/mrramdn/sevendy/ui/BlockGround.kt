package io.github.mrramdn.sevendy.ui

import android.content.res.ColorStateList
import android.graphics.drawable.ClipDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import androidx.core.graphics.ColorUtils
import io.github.mrramdn.sevendy.R

/** Blocks of one day belong together, so only the outside of the group is round. */
enum class Corners(val isFirst: Boolean, val isLast: Boolean) {
    ALONE(true, true),
    FIRST(true, false),
    MIDDLE(false, false),
    LAST(false, true);

    companion object {
        fun of(index: Int, count: Int): Corners = entries.first {
            it.isFirst == (index == 0) && it.isLast == (index == count - 1)
        }
    }
}

/** Paints a view as a block. [passed] is how much of it is over, from 0 to 1, and that part gets the colour [shade]. */
fun View.paintBlock(coat: Coat, corners: Corners, passed: Float = 0f, shade: Int = coat.ground) {
    val ground = blockShape(coat, corners)
    val touched = ColorUtils.setAlphaComponent(coat.ink, 0x26)
    background = RippleDrawable(
        ColorStateList.valueOf(touched),
        if (passed == 0f) ground else LayerDrawable(arrayOf(ground, passedPart(corners, passed, shade))),
        blockShape(coat, corners),
    )
}

/** The same shape in another shade, cut off with a straight edge where it is now. */
private fun View.passedPart(corners: Corners, passed: Float, shade: Int): Drawable {
    val shape = blockShape(Coat(shade, ink = shade), corners)
    val part = ClipDrawable(shape, Gravity.START, ClipDrawable.HORIZONTAL)
    part.level = (passed * 10_000).toInt()
    return part
}

private fun View.blockShape(coat: Coat, corners: Corners): GradientDrawable {
    val outside = resources.getDimension(R.dimen.block_corner)
    val inside = resources.getDimension(R.dimen.block_inner_corner)
    val top = if (corners.isFirst) outside else inside
    val bottom = if (corners.isLast) outside else inside
    val width = resources.getDimensionPixelSize(R.dimen.block_stroke)
    val dash = if (coat.isDashed) dp(4f) else 0f
    return GradientDrawable().apply {
        cornerRadii = floatArrayOf(top, top, top, top, bottom, bottom, bottom, bottom)
        setColor(coat.ground)
        setStroke(if (coat.line == null) 0 else width, coat.line ?: 0, dash, dash * 0.75f)
    }
}
