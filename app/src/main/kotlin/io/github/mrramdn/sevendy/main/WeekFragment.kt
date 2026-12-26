package io.github.mrramdn.sevendy.main

import android.os.Bundle
import android.view.View
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.viewpager2.widget.ViewPager2
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.ui.whileSeen
import kotlinx.coroutines.flow.combine

/** "Minggu": the days of one week next to each other, with the hours below each other. One page is one week. */
class WeekFragment : Fragment(R.layout.pager) {

    private val model: MainViewModel by activityViewModels()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val pager = view as ViewPager2
        val weeks = WeekAdapter(onOpen = { model.open(it.id) })
        var picked: Shown? = null
        pager.whenTurned { page ->
            val shown = picked ?: return@whenTurned
            // Zero when the pager only follows the arrows, so the two never push each other on.
            val steps = page - weekPageOf(shown.weekDay)
            if (steps != 0) model.goToWeekOf(shown.weekDay.plusWeeks(steps.toLong()))
        }
        viewLifecycleOwner.whileSeen(combine(model.shown, model.now, ::Pair)) { (shown, now) ->
            picked = shown
            weeks.show(shown.agenda, now)
            // Not before there is something to show, or it would begin with page 0.
            if (pager.adapter == null) pager.adapter = weeks
            pager.turnTo(weekPageOf(shown.weekDay))
        }
    }
}
