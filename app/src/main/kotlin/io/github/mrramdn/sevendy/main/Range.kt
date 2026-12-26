package io.github.mrramdn.sevendy.main

import androidx.annotation.IdRes
import androidx.annotation.StringRes
import androidx.fragment.app.Fragment
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.monday
import java.time.LocalDate

/** How much of the agenda is shown at once, with what belongs to that on the screen. */
enum class Range(
    @IdRes val button: Int,
    val content: Class<out Fragment>,
    @StringRes val previous: Int,
    @StringRes val next: Int,
    @StringRes val backToNow: Int,
) {
    /** A list that begins now, so there is nothing to turn a page to. */
    DAYS(R.id.range_days, DaysFragment::class.java, previous = 0, next = 0, backToNow = 0),

    WEEK(
        R.id.range_week, WeekFragment::class.java,
        R.string.previous_week, R.string.next_week, R.string.back_to_this_week,
    ),

    MONTH(
        R.id.range_month, MonthFragment::class.java,
        R.string.previous_month, R.string.next_month, R.string.back_to_this_month,
    );

    /** The day to look at for whoever goes [steps] weeks or months ahead from [day]. */
    fun move(day: LocalDate, steps: Long, today: LocalDate): LocalDate = when (this) {
        DAYS -> day
        WEEK -> day.plusWeeks(steps)
        MONTH -> day.withDayOfMonth(1).plusMonths(steps).let { if (isSame(it, today)) today else it }
    }

    /** True when both days are in the same week or month. */
    fun isSame(day: LocalDate, other: LocalDate): Boolean = when (this) {
        DAYS -> true
        WEEK -> day.monday() == other.monday()
        MONTH -> day.withDayOfMonth(1) == other.withDayOfMonth(1)
    }
}
