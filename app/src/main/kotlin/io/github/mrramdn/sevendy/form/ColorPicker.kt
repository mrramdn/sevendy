package io.github.mrramdn.sevendy.form

import android.content.Context
import android.graphics.drawable.LayerDrawable
import android.util.AttributeSet
import android.widget.LinearLayout
import android.widget.RadioButton
import androidx.appcompat.content.res.AppCompatResources
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.COURSE_COLORS
import io.github.mrramdn.sevendy.core.Look
import io.github.mrramdn.sevendy.ui.Palette

/** The colours of the courses as dots, in two rows when they do not fit into one. */
class ColorPicker @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    LinearLayout(context, attrs) {

    private val dots: List<RadioButton>

    var onChoose: (Int) -> Unit = {}

    init {
        orientation = VERTICAL
        val names = resources.getStringArray(R.array.form_colors)
        dots = (0 until COURSE_COLORS).map { newDot(it, names[it]) }
        for (row in dots.chunked(resources.getInteger(R.integer.form_colors_in_a_row))) {
            val line = LinearLayout(context)
            for (dot in row) line.addView(dot, LayoutParams(0, resources.getDimensionPixelSize(R.dimen.touch), 1f))
            addView(line, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }
    }

    private fun newDot(color: Int, name: String) = RadioButton(context).apply {
        val coat = Palette(context).coat(Look.STRONG, color)
        val layers = AppCompatResources.getDrawable(context, R.drawable.form_dot)?.mutate() as LayerDrawable
        layers.findDrawableByLayerId(R.id.form_dot_color).setTint(coat.ground)
        layers.findDrawableByLayerId(R.id.form_dot_check).setTint(coat.ink)
        background = layers
        buttonDrawable = null
        contentDescription = name
        setOnClickListener {
            show(color)
            onChoose(color)
        }
    }

    /** Null when the app takes the next free one. */
    fun show(chosen: Int?) = dots.forEachIndexed { color, dot -> dot.isChecked = color == chosen }
}
