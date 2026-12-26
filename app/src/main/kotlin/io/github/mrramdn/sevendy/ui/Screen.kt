package io.github.mrramdn.sevendy.ui

import android.content.Context
import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding

/** From here on, two things next to each other no longer fit, so they stand below each other. */
private const val LARGE_TEXT = 1.5f

/** The user made the text of the phone much larger. */
val Context.hasLargeText: Boolean get() = resources.configuration.fontScale >= LARGE_TEXT

fun View.dp(value: Float): Float = value * resources.displayMetrics.density

/** The app draws behind the bars of the phone, and this keeps the content of the view out of them. */
fun View.keepClearOfBars(top: Boolean = false, bottom: Boolean = false, keyboard: Boolean = false) {
    val (oldLeft, oldTop, oldRight, oldBottom) = listOf(paddingLeft, paddingTop, paddingRight, paddingBottom)
    ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
        val kinds = WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
        val bars = insets.getInsets(if (keyboard) kinds or WindowInsetsCompat.Type.ime() else kinds)
        updatePadding(
            left = oldLeft + bars.left,
            top = oldTop + if (top) bars.top else 0,
            right = oldRight + bars.right,
            bottom = oldBottom + if (bottom) bars.bottom else 0,
        )
        insets
    }
}
