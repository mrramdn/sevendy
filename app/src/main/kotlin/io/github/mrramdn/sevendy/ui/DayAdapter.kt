package io.github.mrramdn.sevendy.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.AgendaDay
import io.github.mrramdn.sevendy.core.BlockText
import io.github.mrramdn.sevendy.core.DayLine
import io.github.mrramdn.sevendy.core.Event
import io.github.mrramdn.sevendy.core.Kind
import io.github.mrramdn.sevendy.core.Look
import io.github.mrramdn.sevendy.core.State
import io.github.mrramdn.sevendy.core.Timetable
import io.github.mrramdn.sevendy.core.lookOf
import io.github.mrramdn.sevendy.core.text
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime

/** What stands to the left of the first block of a day. */
sealed interface DayName {
    data class Dated(val date: LocalDate, val today: LocalDate) : DayName
    data class Weekday(val weekday: DayOfWeek) : DayName
}

/** One row of a list of days. */
sealed interface DayRow {
    /** The same thing keeps its key when the list changes, so that it can move instead of blink. */
    val key: String

    data class Block(
        /** Only with the first block of a day. */
        val day: DayName?,
        val line: DayLine,
        val text: BlockText,
        val look: Look,
        val color: Int?,
        val corners: Corners,
    ) : DayRow {
        override val key: String get() = "${line.event.id} ${line.isGone}"
    }

    data class Nothing(val day: DayName) : DayRow {
        override val key: String get() = "$day"
    }

    /** From here on there is only what is not as every week. [hidesClasses]: that is worth a line. */
    data class Later(val hidesClasses: Boolean) : DayRow {
        override val key: String get() = "later"
    }
}

/** A deadline can be ticked off where it stands. */
val DayLine.hasCheck: Boolean
    get() = event.kind == Kind.DEADLINE && !isGone && event.state != State.CANCELLED

/** The rows of one day. [timeLeft] has the words that stand out, by the id of the entry. */
fun Timetable.rowsOf(day: AgendaDay, now: LocalDateTime, timeLeft: Map<Long, String> = emptyMap()): List<DayRow> {
    val name = DayName.Dated(day.date, now.toLocalDate())
    if (day.lines.isEmpty()) return listOf(DayRow.Nothing(name))
    return day.lines.mapIndexed { index, line ->
        DayRow.Block(
            day = if (index == 0) name else null,
            line = line,
            text = line.text(left = timeLeft[line.event.id].takeIf { !line.isGone }.orEmpty()),
            look = lookOf(line, now),
            color = colorOf(line.event),
            corners = Corners.of(index, day.lines.size),
        )
    }
}

/** Shows the rows of several days below each other. */
class DayAdapter(
    private val onOpen: (Event) -> Unit,
    private val onCheck: (Event) -> Unit = {},
) : ListAdapter<DayRow, RecyclerView.ViewHolder>(SameRow) {

    override fun getItemViewType(position: Int): Int = when (getItem(position)) {
        is DayRow.Block -> R.layout.item_block
        is DayRow.Nothing -> R.layout.item_nothing
        is DayRow.Later -> R.layout.item_later
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(viewType, parent, false)
        return when (viewType) {
            R.layout.item_block -> BlockHolder(view)
            R.layout.item_nothing -> NothingHolder(view)
            else -> LaterHolder(view)
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = getItem(position)) {
            is DayRow.Block -> (holder as BlockHolder).bind(row)
            is DayRow.Nothing -> (holder as NothingHolder).bind(row)
            is DayRow.Later -> (holder as LaterHolder).bind(row)
        }
    }

    private inner class BlockHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val label: DayLabel = view.findViewById(R.id.row_day)
        private val block: BlockView = view.findViewById(R.id.row_block)

        fun bind(row: DayRow.Block) {
            label.show(row.day)
            block.show(row.text, row.look, row.color, row.corners)
            if (row.line.hasCheck) block.showCheck(row.line.event.state == State.DONE) { onCheck(row.line.event) }
            block.setOnClickListener { onOpen(row.line.event) }
            itemView.updatePadding(bottom = itemView.resources.getDimensionPixelSize(row.corners.gap()))
        }
    }

    private class NothingHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val label: DayLabel = view.findViewById(R.id.row_day)
        fun bind(row: DayRow.Nothing) = label.show(row.day)
    }

    private class LaterHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val note: TextView = view.findViewById(R.id.later_note)

        fun bind(row: DayRow.Later) {
            note.isVisible = row.hidesClasses
        }
    }

    private object SameRow : DiffUtil.ItemCallback<DayRow>() {
        override fun areItemsTheSame(old: DayRow, new: DayRow) = old.key == new.key
        override fun areContentsTheSame(old: DayRow, new: DayRow) = old == new
    }
}

/** Without a day the label keeps its place, so that all blocks begin at the same line. */
private fun DayLabel.show(day: DayName?) {
    visibility = when {
        day != null -> View.VISIBLE
        context.hasLargeText -> View.GONE
        else -> View.INVISIBLE
    }
    when (day) {
        is DayName.Dated -> show(day.date, day.today)
        is DayName.Weekday -> show(day.weekday)
        null -> Unit
    }
}
