package io.github.mrramdn.sevendy.main

import android.content.Context
import android.content.res.ColorStateList
import android.util.AttributeSet
import android.view.Gravity
import android.view.LayoutInflater
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import com.google.android.material.button.MaterialButton
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.Event
import io.github.mrramdn.sevendy.core.FirstText
import io.github.mrramdn.sevendy.core.Look
import io.github.mrramdn.sevendy.note.NoteRequest
import io.github.mrramdn.sevendy.ui.Corners
import io.github.mrramdn.sevendy.ui.PageRow
import io.github.mrramdn.sevendy.ui.Palette
import io.github.mrramdn.sevendy.ui.dp
import io.github.mrramdn.sevendy.ui.gap
import io.github.mrramdn.sevendy.ui.hasLargeText
import io.github.mrramdn.sevendy.ui.paintBlock

/** What goes on or comes next, on top of "Beranda". */
data class FirstRow(
    val event: Event,
    val text: FirstText,
    val look: Look,
    val color: Int?,
    val corners: Corners,
    /** The note about this class. Null when it is none, or has not begun. */
    val note: NoteRequest?,
) : PageRow {
    override val key: String get() = "first"
    override val layout: Int get() = R.layout.page_first
    override val gap: Int get() = corners.gap()
}

/** The largest block of all, with the minutes that are left. The part of it that has passed has another shade. */
class FirstBlockView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    LinearLayout(context, attrs) {

    private val moment: TextView
    private val title: TextView
    private val details: TextView
    private val extra: TextView
    private val count: LinearLayout
    private val number: TextView
    private val unit: TextView
    private val note: MaterialButton
    private val palette = Palette(context)

    init {
        LayoutInflater.from(context).inflate(R.layout.view_first_block, this, true)
        moment = findViewById(R.id.first_moment)
        title = findViewById(R.id.first_title)
        details = findViewById(R.id.first_details)
        extra = findViewById(R.id.first_extra)
        count = findViewById(R.id.first_count)
        number = findViewById(R.id.first_number)
        unit = findViewById(R.id.first_unit)
        note = findViewById(R.id.first_note)
        orientation = VERTICAL
        val side = dp(16f).toInt()
        setPadding(side, side, side, side)
        if (context.hasLargeText) {
            // "28 menit lagi" in one line, below the room.
            count.orientation = HORIZONTAL
            count.gravity = Gravity.START
            count.showDividers = SHOW_DIVIDER_MIDDLE
        }
    }

    fun show(row: FirstRow, onNote: (NoteRequest) -> Unit) {
        val text = row.text
        val coat = palette.coat(row.look, row.color)
        moment.show(text.moment, coat.ink)
        title.show(text.title, coat.ink)
        details.show(text.details, coat.ink)
        extra.show(text.extra, coat.ink)
        showCount(text, coat.ink)
        contentDescription = text.spoken
        // On a dark block the words would not stand out enough from the other shade.
        val showsPassed = row.look == Look.QUIET && !context.hasLargeText
        paintBlock(coat, row.corners, if (showsPassed) text.passed else 0f, palette.passed(row.color))

        note.isVisible = row.note != null
        row.note?.let { request ->
            note.setText(request.words)
            val inside = palette.coat(Look.STRONG, row.color)
            note.backgroundTintList = ColorStateList.valueOf(inside.ground)
            note.setTextColor(inside.ink)
            note.setOnClickListener { onNote(request) }
        }
    }

    /** The minutes are larger than the hour of something that has not begun. */
    private fun showCount(text: FirstText, ink: Int) {
        count.isVisible = text.number.isNotEmpty()
        val isCounted = text.unit.isNotEmpty()
        number.setTextAppearance(if (isCounted) R.style.Text_Sevendy_Number else R.style.Text_Sevendy_Title_Main)
        number.show(text.number, ink)
        unit.show(text.unit, ink)
        if (!context.hasLargeText) {
            count.updateLayoutParams<LayoutParams> {
                gravity = if (isCounted) Gravity.BOTTOM else Gravity.CENTER_VERTICAL
            }
        }
    }

    private fun TextView.show(words: String, ink: Int) {
        text = words
        isVisible = words.isNotEmpty()
        setTextColor(ink)
    }
}

/** What is on the button that leads to a note. */
@get:StringRes
val NoteRequest.words: Int get() = if (id == 0L) R.string.write_note else R.string.open_note
