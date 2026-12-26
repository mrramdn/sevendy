package io.github.mrramdn.sevendy.main

import android.os.Bundle
import android.view.View
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.recyclerview.widget.RecyclerView
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.Agenda
import io.github.mrramdn.sevendy.core.tasks
import io.github.mrramdn.sevendy.ui.EntryRow
import io.github.mrramdn.sevendy.ui.Heading
import io.github.mrramdn.sevendy.ui.PageAdapter
import io.github.mrramdn.sevendy.ui.PageRow
import io.github.mrramdn.sevendy.ui.Sentence
import io.github.mrramdn.sevendy.ui.datedRows
import io.github.mrramdn.sevendy.ui.showChanging
import io.github.mrramdn.sevendy.ui.submit
import io.github.mrramdn.sevendy.ui.whileSeen
import java.time.LocalDateTime
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull

/** "Tugas": every deadline, what matters most on top. */
class TasksFragment : Fragment(R.layout.page) {

    private val model: MainViewModel by activityViewModels()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val list = view as RecyclerView
        val page = PageAdapter(::show)
        list.showChanging(page)
        val rows = combine(model.agenda.filterNotNull(), model.now) { agenda, now -> agenda.taskRows(now) }
        viewLifecycleOwner.whileSeen(rows) { list.submit(page, it) }
    }

    private fun show(row: PageRow, view: View) {
        when (row) {
            is EntryRow -> row.showIn(view, onOpen = { model.open(it.id) }, onCheck = { model.check(it) })
            is Heading -> row.showIn(view)
            is Sentence -> row.showIn(view)
        }
    }
}

fun Agenda.taskRows(now: LocalDateTime): List<PageRow> {
    val tasks = tasks(now)
    return buildList {
        if (tasks.open.isEmpty() && tasks.overdue.isEmpty()) {
            add(Sentence(if (tasks.done.isEmpty()) R.string.no_tasks else R.string.all_tasks_done))
        }
        addAll(timetable.datedRows(tasks.open, now))
        for ((title, lines) in listOf(R.string.overdue to tasks.overdue, R.string.done to tasks.done)) {
            if (lines.isEmpty()) continue
            add(Heading(title))
            addAll(timetable.datedRows(lines, now))
        }
    }
}
