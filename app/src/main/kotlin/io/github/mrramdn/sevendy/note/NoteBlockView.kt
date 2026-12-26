package io.github.mrramdn.sevendy.note

import android.content.Context
import android.text.SpannableString
import android.text.Spanned
import android.util.AttributeSet
import android.view.LayoutInflater
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.isVisible
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.Look
import io.github.mrramdn.sevendy.core.Note
import io.github.mrramdn.sevendy.core.Timetable
import io.github.mrramdn.sevendy.core.Wording
import io.github.mrramdn.sevendy.core.excerpt
import io.github.mrramdn.sevendy.core.placesOf
import io.github.mrramdn.sevendy.ui.Corners
import io.github.mrramdn.sevendy.ui.PageRow
import io.github.mrramdn.sevendy.ui.Palette
import io.github.mrramdn.sevendy.ui.dp
import io.github.mrramdn.sevendy.ui.gap
import io.github.mrramdn.sevendy.ui.paintBlock
import java.time.LocalDate

/**
 * One note in a list. On the page of a course [hasCourse] is off, because there all of them are about that one.
 * [search] is what it was found with.
 */
data class NoteRow(
    val note: Note,
    val color: Int?,
    val corners: Corners,
    val today: LocalDate,
    val hasCourse: Boolean = true,
    val search: String = "",
) : PageRow {
    override val key: String get() = "note ${note.id}"
    override val layout: Int get() = R.layout.page_note
    override val gap: Int get() = corners.gap()
}

/** Rows for [notes], as one group. */
fun Timetable.noteRows(
    notes: List<Note>, today: LocalDate, hasCourse: Boolean = true, search: String = "",
): List<NoteRow> = notes.mapIndexed { index, note ->
    NoteRow(note, colorOf(note.course), Corners.of(index, notes.size), today, hasCourse, search)
}

/** What a note begins with, and below it which course and day it belongs to. */
class NoteBlockView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    LinearLayout(context, attrs) {

    private val title: TextView
    private val rest: TextView
    private val about: TextView

    init {
        LayoutInflater.from(context).inflate(R.layout.view_note_block, this, true)
        title = findViewById(R.id.note_title)
        rest = findViewById(R.id.note_rest)
        about = findViewById(R.id.note_about)
        orientation = VERTICAL
        val side = dp(16f).toInt()
        val above = dp(12f).toInt()
        setPadding(side, above, side, above)
    }

    fun show(row: NoteRow) {
        val note = row.note
        val coat = Palette(context).coat(Look.QUIET, row.color)
        title.text = note.title
        val excerpt = note.excerpt(row.search)
        rest.text = excerpt.text.marked(excerpt.found)
        rest.isVisible = excerpt.text.isNotEmpty()
        val day = Wording.date(note.date, row.today)
        val course = note.course.ifEmpty { context.getString(R.string.no_course) }
        about.text = if (row.hasCourse) "$course, $day".marked(placesOf(row.search, note.course)) else day
        for (words in listOf(title, rest, about)) words.setTextColor(coat.ink)
        paintBlock(coat, row.corners)
    }

    /** With what was found in semibold. The title is that already. */
    private fun String.marked(found: List<IntRange>): CharSequence {
        if (found.isEmpty()) return this
        val words = SpannableString(this)
        for (place in found) {
            words.setSpan(FontSpan(context.semibold), place.first, place.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        return words
    }
}
