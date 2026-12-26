package io.github.mrramdn.sevendy.sheet

import android.content.Context
import android.util.AttributeSet
import android.widget.LinearLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import io.github.mrramdn.sevendy.ui.dp

/** All of the sheet. It never reaches the bar at the top, so there is always something of the chat in sight. */
class SheetLayout @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    LinearLayout(context, attrs) {

    private var bar = 0

    init {
        ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
            val kinds = WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.displayCutout()
            bar = insets.getInsets(kinds).top
            requestLayout()
            insets
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val most = maxOf(0, MeasureSpec.getSize(heightMeasureSpec) - bar - dp(8f).toInt())
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(most, MeasureSpec.AT_MOST))
    }
}
