package io.github.mrramdn.sevendy.main

import android.os.Bundle
import android.view.View
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.viewpager2.widget.ViewPager2
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.ui.whileSeen
import kotlinx.coroutines.flow.combine

/** "Bulan": what is not as every week, and below that the day that is picked. One page is one month. */
class MonthFragment : Fragment(R.layout.pager) {

    private val model: MainViewModel by activityViewModels()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val pager = view as ViewPager2
        val months = MonthAdapter(
            onPick = { model.goTo(it) },
            onOpen = { model.open(it.id) },
            onCheck = { model.check(it) },
        )
        var picked: Shown? = null
        pager.whenTurned { page ->
            val shown = picked ?: return@whenTurned
            // Zero when the pager only follows the arrows or a tap, so the two never push each other on.
            val steps = page - monthPageOf(shown.day)
            if (steps != 0) model.goTo(Range.MONTH.move(shown.day, steps.toLong(), shown.today))
        }
        viewLifecycleOwner.whileSeen(combine(model.shown, model.now, ::Pair)) { (shown, now) ->
            picked = shown
            months.show(shown.agenda, shown.day, now)
            // Not before there is something to show, or it would begin with page 0.
            if (pager.adapter == null) pager.adapter = months
            pager.turnTo(monthPageOf(shown.day))
        }
    }
}
