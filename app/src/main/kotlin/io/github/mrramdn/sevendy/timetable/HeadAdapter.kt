package io.github.mrramdn.sevendy.timetable

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.ui.OptionRow

/** What the rows above the classes say. [isOver]: the last lecture has been held. */
data class Head(val term: String, val breaks: String, val isOver: Boolean)

/** The rows above the classes, which scroll away together with them. */
class HeadAdapter(private val onTerm: () -> Unit, private val onBreaks: () -> Unit) :
    RecyclerView.Adapter<HeadAdapter.Holder>() {

    private var head: Head? = null

    /** Null when there are no lectures. */
    fun show(new: Head?) {
        val old = head
        if (new == old) return
        head = new
        when {
            old == null -> notifyItemInserted(0)
            new == null -> notifyItemRemoved(0)
            else -> notifyItemChanged(0)
        }
    }

    override fun getItemCount(): Int = if (head == null) 0 else 1

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        Holder(LayoutInflater.from(parent.context).inflate(R.layout.timetable_head, parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(checkNotNull(head))

    inner class Holder(view: View) : RecyclerView.ViewHolder(view) {
        private val over: View = view.findViewById(R.id.timetable_over)
        private val term: OptionRow = view.findViewById(R.id.timetable_term)
        private val breaks: OptionRow = view.findViewById(R.id.timetable_breaks)

        init {
            term.setOnClickListener { onTerm() }
            breaks.setOnClickListener { onBreaks() }
        }

        fun bind(head: Head) {
            over.isVisible = head.isOver
            term.showNote(head.term)
            breaks.showNote(head.breaks)
        }
    }
}
