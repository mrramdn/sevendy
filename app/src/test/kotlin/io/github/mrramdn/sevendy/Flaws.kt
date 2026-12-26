package io.github.mrramdn.sevendy

import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import androidx.core.view.children
import io.github.mrramdn.sevendy.form.ColorPicker
import io.github.mrramdn.sevendy.form.WeekdayPicker
import io.github.mrramdn.sevendy.main.WeekBlockView

/** What is wrong on a screen that can be measured: words that are cut off, and things that are hard to hit. */
object Flaws {

    /** Texts that are cut on purpose. */
    private val CUT = setOf(
        // Long messages, with a button below them that shows the rest.
        R.id.sheet_message_text, R.id.form_message,
        // What a note begins with. A tap opens all of it.
        R.id.note_title, R.id.note_rest,
        // On a small phone with large text it would leave no room for the note. The choice of courses has all of it.
        R.id.note_course_name,
        // The calendar that fills the screen has a cross there, without room for the words it has in a dialog.
        com.google.android.material.R.id.cancel_button,
        // In the picture of the widget "Jadwal", as on the home screen of a narrow phone.
        R.id.widget_title,
    )

    /** One line for each, "campus_use “Pakai”: 40 × 48 dp to tap". */
    fun on(screen: View): List<String> = visibleIn(screen).flatMap { view ->
        listOfNotNull((view as? TextView)?.cut(), view.tooSmall()).map { "${view.name()}: $it" }
    }

    private fun visibleIn(view: View): List<View> = when {
        view.visibility != View.VISIBLE || view.alpha == 0f || view.width == 0 || view.height == 0 -> emptyList()
        view is ViewGroup -> listOf(view) + view.children.flatMap { visibleIn(it) }
        else -> listOf(view)
    }

    private fun TextView.cut(): String? {
        val written = layout ?: return null
        // What is typed into a field can be longer than the field. It moves along.
        if (this is EditText || text.isEmpty() || id in CUT) return null
        val high = height - compoundPaddingTop - compoundPaddingBottom
        val wide = width - compoundPaddingLeft - compoundPaddingRight
        val lines = 0 until written.lineCount
        return when {
            // On the page of a course the whole name stands below the bar.
            (parent as? View)?.id == R.id.course_top -> null
            lines.any { written.getEllipsisCount(it) > 0 } -> "ends with an ellipsis"
            written.height > high + 1 -> "is cut off at the bottom, ${written.height} px in $high"
            lines.any { written.getLineMax(it) > wide + 1 } -> "is cut off at the side"
            else -> null
        }
    }

    private fun View.tooSmall(): String? {
        // Its height follows the hours. What is too small there can be opened in "Hari" as well.
        if (!isClickable || !isEnabled || this is WeekBlockView) return null
        // Seven days or eight colours stand in one row, and a narrow phone has less than 48 dp for each of them.
        val isOneOfMany = generateSequence(parent) { it.parent }.any { it is WeekdayPicker || it is ColorPicker }
        val density = resources.displayMetrics.density
        val wide = Math.round(width / density)
        val high = Math.round(height / density)
        return if (wide >= (if (isOneOfMany) 43 else 48) && high >= 48) null else "$wide × $high dp to tap"
    }

    private fun View.name(): String {
        val id = if (id == View.NO_ID) null else runCatching { resources.getResourceEntryName(id) }.getOrNull()
        val words = (contentDescription ?: (this as? TextView)?.text)?.toString()?.replace('\n', ' ')?.take(60)
        return listOfNotNull(id ?: javaClass.simpleName, words?.let { "“$it”" }).joinToString(" ")
    }
}
