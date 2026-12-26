package io.github.mrramdn.sevendy.main

import android.os.Bundle
import android.view.View
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.recyclerview.widget.RecyclerView
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.ui.DayAdapter
import io.github.mrramdn.sevendy.ui.showChanging
import io.github.mrramdn.sevendy.ui.submit
import io.github.mrramdn.sevendy.ui.whileSeen
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull

/** "Hari": what comes next, day after day. */
class DaysFragment : Fragment(R.layout.page) {

    private val model: MainViewModel by activityViewModels()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val days = DayAdapter(onOpen = { model.open(it.id) }, onCheck = { model.check(it) })
        val list = view as RecyclerView
        list.showChanging(days)
        val rows = combine(model.agenda.filterNotNull(), model.now) { agenda, now -> agenda.daysAhead(now) }
        viewLifecycleOwner.whileSeen(rows) { list.submit(days, it) }
    }
}
