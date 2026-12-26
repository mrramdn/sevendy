package io.github.mrramdn.sevendy.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.annotation.DimenRes
import androidx.annotation.LayoutRes
import androidx.annotation.StringRes
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearSmoothScroller
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.SimpleItemAnimator
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.BlockText
import io.github.mrramdn.sevendy.core.DayLine
import io.github.mrramdn.sevendy.core.Event
import io.github.mrramdn.sevendy.core.Look
import io.github.mrramdn.sevendy.core.State
import io.github.mrramdn.sevendy.core.Timetable
import io.github.mrramdn.sevendy.core.datedText
import io.github.mrramdn.sevendy.core.lookOf
import java.time.LocalDateTime

/** One row of a page that is a list from top to bottom. It says what there is, and the page how that is shown. */
interface PageRow {
    /** The same thing keeps its key when the page changes, so that it can move instead of blink. */
    val key: String

    @get:LayoutRes
    val layout: Int

    /** How far it is to the row below it. */
    @get:DimenRes
    val gap: Int get() = R.dimen.day_gap

    /** A row is drawn again only when something in it is different, so it has to be a data class or a data object. */
    override fun equals(other: Any?): Boolean
}

/** Shows the rows of a page. [show] fills one in: it gets the row and a view with the layout of that row. */
class PageAdapter(private val show: (PageRow, View) -> Unit) :
    ListAdapter<PageRow, PageAdapter.Holder>(SameRow) {

    class Holder(view: View) : RecyclerView.ViewHolder(view)

    init {
        // The rows come from the database, and a page that was scrolled has to wait for them.
        stateRestorationPolicy = StateRestorationPolicy.PREVENT_WHEN_EMPTY
    }

    override fun getItemViewType(position: Int): Int = getItem(position).layout

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        Holder(LayoutInflater.from(parent.context).inflate(viewType, parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val row = getItem(position)
        val view = holder.itemView
        view.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            bottomMargin = view.resources.getDimensionPixelSize(row.gap)
        }
        show(row, view)
    }

    private object SameRow : DiffUtil.ItemCallback<PageRow>() {
        override fun areItemsTheSame(old: PageRow, new: PageRow) = old.key == new.key && old.layout == new.layout
        override fun areContentsTheSame(old: PageRow, new: PageRow) = old == new
    }
}

/** Shows [adapter], that gets other rows while somebody looks at them: every minute, and after every tap. */
fun RecyclerView.showChanging(adapter: ListAdapter<*, *>) {
    this.adapter = adapter
    // Otherwise the block with the time that is left would blink every minute.
    (itemAnimator as SimpleItemAnimator).supportsChangeAnimations = false
}

/** Gives [rows] to [adapter]. One that comes in above the first one would stay out of sight otherwise. */
fun <T> RecyclerView.submit(adapter: ListAdapter<T, *>, rows: List<T>) {
    // Not when there was nothing yet: then the list goes back to where it was scrolled to.
    val isAtTop = childCount > 0 && !canScrollVertically(-1)
    adapter.submitList(rows) { if (isAtTop) scrollToPosition(0) }
}

/** Unlike smoothScrollToPosition, which goes down to the end of a first row that is higher than the list. */
fun RecyclerView.scrollToFirstRow() {
    val scroller = object : LinearSmoothScroller(context) {
        override fun getVerticalSnapPreference(): Int = SNAP_TO_START
    }
    scroller.targetPosition = 0
    layoutManager?.startSmoothScroll(scroller)
}

/** What the rows below it have in common. [words] stand at the end of its line. */
data class Heading(@StringRes val title: Int, val words: String = "") : PageRow {
    override val key: String get() = "heading $title"
    override val layout: Int get() = R.layout.page_heading
    override val gap: Int get() = R.dimen.heading_gap

    fun showIn(view: View) {
        view.findViewById<TextView>(R.id.heading_title).setText(title)
        val end = view.findViewById<TextView>(R.id.heading_words)
        end.text = words
        end.isVisible = words.isNotEmpty()
    }
}

/** A sentence without a block. */
data class Sentence(@StringRes val words: Int) : PageRow {
    override val key: String get() = "sentence $words"
    override val layout: Int get() = R.layout.page_sentence

    fun showIn(view: View) = (view as TextView).setText(words)
}

/** The gap below a block: blocks of one group touch each other. */
@DimenRes
fun Corners.gap(): Int = if (isLast) R.dimen.day_gap else R.dimen.block_gap

/** One entry over the full width. With [hasDay] its day stands on the left, and otherwise its hour. */
data class EntryRow(
    val line: DayLine,
    val text: BlockText,
    val look: Look,
    val color: Int?,
    val corners: Corners,
    val hasDay: Boolean = false,
) : PageRow {
    override val key: String get() = "entry ${line.event.id} ${line.isGone}"
    override val layout: Int get() = R.layout.page_entry
    override val gap: Int get() = corners.gap()

    fun showIn(view: View, onOpen: (Event) -> Unit, onCheck: (Event) -> Unit) {
        val block = view as BlockView
        block.show(text, look, color, corners, hasDay)
        if (line.hasCheck) block.showCheck(line.event.state == State.DONE) { onCheck(line.event) }
        block.setOnClickListener { onOpen(line.event) }
    }
}

/** Rows for [lines] with the day of each. [more] is how many other rows of the same group come after them. */
fun Timetable.datedRows(lines: List<DayLine>, now: LocalDateTime, more: Int = 0): List<EntryRow> =
    lines.mapIndexed { index, line ->
        EntryRow(
            line = line,
            text = line.datedText(now),
            look = lookOf(line, now),
            color = colorOf(line.event),
            corners = Corners.of(index, lines.size + more),
            hasDay = true,
        )
    }
