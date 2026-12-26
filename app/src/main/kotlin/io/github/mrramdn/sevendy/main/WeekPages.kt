package io.github.mrramdn.sevendy.main

import android.animation.ValueAnimator
import androidx.viewpager2.widget.ViewPager2
import io.github.mrramdn.sevendy.core.monday
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/** Page 0 is a week that nobody goes back to. */
private val FIRST_MONDAY = LocalDate.of(1970, 1, 5)

/** Enough for more than a century. A page is only made when it is looked at. */
const val WEEK_PAGES = 10_000

fun weekPageOf(day: LocalDate): Int = ChronoUnit.WEEKS.between(FIRST_MONDAY, day.monday()).toInt()

fun mondayOf(page: Int): LocalDate = FIRST_MONDAY.plusWeeks(page.toLong())

/** Goes to [page]: a neighbour slides in, and one that is further away is there at once. */
fun ViewPager2.turnTo(page: Int) {
    // The scroller of a list does not look at "Hapus animasi" in the settings of the phone by itself.
    val slides = abs(page - currentItem) == 1 && ValueAnimator.areAnimatorsEnabled()
    if (page != currentItem) setCurrentItem(page, slides)
}

/** Calls [act] with the page that somebody turned to, and also with the one [turnTo] goes to. */
fun ViewPager2.whenTurned(act: (page: Int) -> Unit) = registerOnPageChangeCallback(
    object : ViewPager2.OnPageChangeCallback() {
        override fun onPageSelected(position: Int) = act(position)
    },
)
