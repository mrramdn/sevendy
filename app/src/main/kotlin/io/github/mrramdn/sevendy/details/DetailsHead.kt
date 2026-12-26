package io.github.mrramdn.sevendy.details

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.LayoutInflater
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.isVisible
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.Kind
import io.github.mrramdn.sevendy.core.Look
import io.github.mrramdn.sevendy.core.MISSED
import io.github.mrramdn.sevendy.core.State
import io.github.mrramdn.sevendy.core.Wording
import io.github.mrramdn.sevendy.ui.Palette

/** The top of the sheet, in the colours that the block of this entry has everywhere else. */
class DetailsHead @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    LinearLayout(context, attrs) {

    private val palette = Palette(context)

    init {
        orientation = VERTICAL
        LayoutInflater.from(context).inflate(R.layout.details_head, this, true)
    }

    fun show(details: Details) {
        val event = details.event
        val coat = palette.coat(details.look, details.color)
        background = GradientDrawable().apply {
            val corner = resources.getDimension(R.dimen.details_corner)
            cornerRadii = floatArrayOf(corner, corner, corner, corner, 0f, 0f, 0f, 0f)
            setColor(coat.ground)
        }
        findViewById<ImageButton>(R.id.details_close).setColorFilter(coat.ink)

        write(R.id.details_date, Wording.date(event.date, details.today), coat.ink)
        val title = write(R.id.details_title, event.title, coat.ink)
        title.paint.isStrikeThruText = details.look == Look.OFF
        write(R.id.details_hours, Wording.spokenHours(event).capitalized(), coat.ink)
        val online = if (event.link.isEmpty()) "" else context.getString(R.string.details_online)
        write(R.id.details_place, event.place.ifEmpty { online }, coat.ink)
        write(R.id.details_state, state(details), coat.ink)
    }

    /**
     * What happened to it, unless the choice below the head says that. "Sudah lewat" does not depend on that choice, or
     * a tap there would make the head higher.
     */
    private fun state(details: Details): String {
        val event = details.event
        val isDeadline = event.kind == Kind.DEADLINE
        return when {
            event.state == State.DONE -> context.getString(R.string.details_done)
            event.state == State.CANCELLED -> context.getString(R.string.details_cancelled)
            event.state == State.MISSED && !details.canBeMissed -> MISSED
            details.isOver -> context.getString(if (isDeadline) R.string.details_overdue else R.string.details_over)
            else -> ""
        }
    }

    private fun write(id: Int, words: String, ink: Int): TextView = findViewById<TextView>(id).apply {
        text = words
        isVisible = words.isNotEmpty()
        setTextColor(ink)
    }
}
