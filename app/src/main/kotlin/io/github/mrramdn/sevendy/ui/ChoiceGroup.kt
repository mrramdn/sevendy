package io.github.mrramdn.sevendy.ui

import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import io.github.mrramdn.sevendy.R

/**
 * A few choices against each other, such as "Jumat 8" or "Jumat 15", of which at most one is taken. With large text
 * they stand below each other.
 */
open class ChoiceGroup @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    MaterialButtonToggleGroup(context, attrs) {

    private var onChoose: (Int) -> Unit = {}

    init {
        orientation = if (context.hasLargeText) VERTICAL else HORIZONTAL
        isBaselineAligned = false
        addOnButtonCheckedListener { _, id, isChecked ->
            if (isChecked) onChoose(indexOfChild(findViewById(id)))
        }
    }

    /** [chosen] is the place of the one that is taken in [choices], or null. Only a tap calls [onChoose]. */
    fun show(choices: List<String>, chosen: Int?, onChoose: (Int) -> Unit) {
        this.onChoose = {}
        while (childCount > choices.size) removeViewAt(childCount - 1)
        while (childCount < choices.size) {
            val button = newButton()
            addView(button)
            // The group cuts long words off after one line, so this has to come after it was added.
            button.isSingleLine = false
        }
        choices.forEachIndexed { index, words -> (getChildAt(index) as MaterialButton).text = words }
        if (chosen == null) clearChecked() else check(getChildAt(chosen).id)
        this.onChoose = onChoose
    }

    private fun newButton(): MaterialButton {
        val button = LayoutInflater.from(context).inflate(R.layout.item_choice, this, false) as MaterialButton
        button.id = View.generateViewId()
        button.layoutParams = if (orientation == VERTICAL) {
            LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        } else {
            // All as high as the one with the most lines.
            LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f)
        }
        return button
    }
}
