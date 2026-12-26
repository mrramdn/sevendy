package io.github.mrramdn.sevendy.main

import android.animation.ValueAnimator
import android.view.LayoutInflater
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams
import androidx.core.view.updatePadding
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.RecyclerView
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.Agenda
import io.github.mrramdn.sevendy.core.Event
import io.github.mrramdn.sevendy.ui.DayAdapter
import java.time.LocalDate
import java.time.LocalDateTime

/** One page for each month: the calendar and the picked day in one list, so that they scroll together. */
class MonthAdapter(
    private val onPick: (LocalDate) -> Unit,
    private val onOpen: (Event) -> Unit,
    private val onCheck: (Event) -> Unit,
) : RecyclerView.Adapter<MonthAdapter.Holder>() {

    private var agenda = Agenda()
    private var day = LocalDate.MIN
    private var now = LocalDateTime.MIN

    fun show(agenda: Agenda, day: LocalDate, now: LocalDateTime) {
        this.agenda = agenda
        this.day = day
        this.now = now
        // With a payload the page stays the same view, so nothing blinks and it stays where it was scrolled to.
        notifyItemRangeChanged(0, itemCount, Unit)
    }

    override fun getItemCount(): Int = MONTH_PAGES

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val list = LayoutInflater.from(parent.context).inflate(R.layout.month_page, parent, false) as RecyclerView
        val grid = MonthGridAdapter(onPick = {
            onPick(it)
            // On a small phone the picked day is out of sight, and the tap would seem to do nothing.
            if (ValueAnimator.areAnimatorsEnabled()) list.smoothScrollToPosition(1) else list.scrollToPosition(1)
        })
        return Holder(list, grid, DayAdapter(onOpen, onCheck))
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val today = now.toLocalDate()
        // A page beside the one in sight shows already what it will show when somebody turns to it.
        val steps = position - monthPageOf(day)
        val picked = if (steps == 0) day else Range.MONTH.move(day, steps.toLong(), today)
        holder.show(agenda.monthOf(monthOf(position), picked, now), isThisMonth = Range.MONTH.isSame(picked, today))
    }

    /** The same view shows another month after this, and that one begins at the top. */
    override fun onViewRecycled(holder: Holder) = holder.scrollToTop()

    class Holder(private val list: RecyclerView, private val grid: MonthGridAdapter, private val rows: DayAdapter) :
        RecyclerView.ViewHolder(list) {

        init {
            list.adapter = ConcatAdapter(grid, rows)
            // Another day is an answer to a tap, and has to be there at once.
            list.itemAnimator = null
        }

        fun scrollToTop() = list.scrollToPosition(0)

        fun show(month: Month, isThisMonth: Boolean) {
            grid.show(month.days)
            rows.submitList(month.picked)
            val end = if (isThisMonth) R.dimen.calendar_end else R.dimen.calendar_end_with_button
            list.updatePadding(bottom = list.resources.getDimensionPixelSize(end))
        }
    }
}

/** The calendar as the first item of the list. */
class MonthGridAdapter(private val onPick: (LocalDate) -> Unit) : RecyclerView.Adapter<MonthGridAdapter.Holder>() {

    private var days: List<MonthDay> = emptyList()

    class Holder(val grid: MonthGrid) : RecyclerView.ViewHolder(grid)

    fun show(days: List<MonthDay>) {
        if (days == this.days) return
        this.days = days
        notifyItemChanged(0, Unit)
    }

    override fun getItemCount(): Int = 1

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val grid = MonthGrid(parent.context.forCalendar(), onPick)
        grid.layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        return Holder(grid)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) = holder.grid.show(days)
}
