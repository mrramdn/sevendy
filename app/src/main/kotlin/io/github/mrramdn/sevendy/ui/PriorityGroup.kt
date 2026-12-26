package io.github.mrramdn.sevendy.ui

import android.content.Context
import android.util.AttributeSet
import io.github.mrramdn.sevendy.core.Priority

/** In the order in which they are drawn: from low to high. */
private val SHOWN = listOf(Priority.LOW, Priority.MEDIUM, Priority.HIGH)

/** "Rendah", "Sedang", "Tinggi", for a deadline. */
class PriorityGroup @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    ChoiceGroup(context, attrs) {

    /** Only a tap calls [onChoose]. */
    fun show(chosen: Priority, onChoose: (Priority) -> Unit) {
        val words = SHOWN.map { priority -> priority.words.replaceFirstChar { it.uppercase() } }
        show(words, SHOWN.indexOf(chosen)) { onChoose(SHOWN[it]) }
    }
}
