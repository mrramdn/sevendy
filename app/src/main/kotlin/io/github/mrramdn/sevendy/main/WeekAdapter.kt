package io.github.mrramdn.sevendy.main

import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams
import androidx.recyclerview.widget.RecyclerView
import io.github.mrramdn.sevendy.core.Agenda
import io.github.mrramdn.sevendy.core.Event
import java.time.LocalDateTime

/** One page for each week. */
class WeekAdapter(private val onOpen: (Event) -> Unit) : RecyclerView.Adapter<WeekAdapter.Holder>() {

    private var agenda = Agenda()
    private var now = LocalDateTime.MIN

    class Holder(val page: WeekPage) : RecyclerView.ViewHolder(page)

    fun show(agenda: Agenda, now: LocalDateTime) {
        this.agenda = agenda
        this.now = now
        // With a payload the page stays the same view, so nothing blinks and it stays where it was scrolled to.
        notifyItemRangeChanged(0, itemCount, Unit)
    }

    override fun getItemCount(): Int = WEEK_PAGES

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val page = WeekPage(parent.context.forCalendar(), onOpen)
        page.layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        return Holder(page)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) =
        holder.page.show(agenda.weekOf(mondayOf(position), now), now)
}
