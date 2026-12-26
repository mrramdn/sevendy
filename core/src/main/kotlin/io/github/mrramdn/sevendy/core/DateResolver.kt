package io.github.mrramdn.sevendy.core

import java.time.DateTimeException
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/** What the words for a day come down to: one date, or a question for the user. */
sealed interface DateAnswer {
    data class Known(val date: LocalDate) : DateAnswer

    /** [options] are sorted and distinct. Empty when there is nothing to choose from. */
    data class Ask(val why: Why, val options: List<LocalDate>) : DateAnswer
}

enum class Why { WEEKDAY_MISMATCH, WHICH_WEEK, WHICH_MONTH, WHICH_YEAR, SAME_DAY_OR_NEXT, NO_SUCH_DATE, NOT_SAID }

/** Turns the words of a message into a date with fixed rules. It asks instead of guessing. */
object DateResolver {
    /** "30 Desember" read in January is the one that just passed, not the one in eleven months. */
    private const val DAYS_BACK = 60L

    /** "Tanggal 2" on the 4th can be two days ago, for example when the message was pasted late. */
    private const val DAYS_BACK_WITHOUT_MONTH = 14L
    private const val MOST_DAYS_AHEAD = 400

    /** [sentOn] is the day the message was sent, because "besok" counts from there. */
    fun resolve(said: SaidDate, sentOn: LocalDate): DateAnswer {
        val weekday = said.weekday.toDayOfWeek()
        val ahead = daysAhead(said)
        return when {
            said.day != 0 -> dayOfMonth(said, weekday, sentOn)
            weekday != null && ahead != null && ahead > 0 && ahead % 7 == 0L ->
                weekdayAround(sentOn.plusDays(ahead), weekday)
            ahead != null -> checkWeekday(sentOn.plusDays(ahead), weekday, sentOn)
            // "Jumat bulan depan" leaves four or five Fridays open, so a month without a day is no answer.
            weekday == null || said.namesMonth -> ask(Why.NOT_SAID)
            else -> weekdayAlone(weekday, said.relative, sentOn)
        }
    }

    /** False for "minggu depan" or "bulan ini", which can be any day of it. */
    internal fun isDay(said: SaidDate): Boolean =
        said.weekday != SaidWeekday.NONE || said.day != 0 || daysAhead(said) != null

    /** How far away a word such as "besok" is. Null when there is no such word. */
    internal fun daysAhead(said: SaidDate): Long? = when (said.relative) {
        Relative.TODAY -> 0L
        Relative.TOMORROW -> 1L
        Relative.DAY_AFTER_TOMORROW -> 2L
        Relative.IN_DAYS -> if (said.inDays in 1..MOST_DAYS_AHEAD) said.inDays.toLong() else null
        else -> null
    }

    /** When the words fit two dates, the weekday can settle it: "Jumat 8 Januari 2026" is a Friday only in 2027. */
    private fun dayOfMonth(said: SaidDate, weekday: DayOfWeek?, sentOn: LocalDate): DateAnswer {
        val dates = if (said.month != 0) datesInMonth(said, sentOn) else datesWithoutMonth(said, sentOn)
        val fitting = dates.filter { weekday == null || it.dayOfWeek == weekday }
        return when {
            dates.isEmpty() -> ask(Why.NO_SUCH_DATE)
            fitting.isEmpty() -> checkWeekday(dates.last(), weekday, sentOn)
            fitting.size == 1 -> DateAnswer.Known(fitting.single())
            else -> DateAnswer.Ask(if (said.month != 0) Why.WHICH_YEAR else Why.WHICH_MONTH, fitting)
        }
    }

    /** One date, or two when the year puts it far in the past: in January many people still write the old year. */
    private fun datesInMonth(said: SaidDate, sentOn: LocalDate): List<LocalDate> {
        val earliest = sentOn.minusDays(DAYS_BACK)
        val near = listOf(sentOn.year - 1, sentOn.year, sentOn.year + 1)
            .mapNotNull { year -> dateOrNull(year, said.month, said.day) }
            .firstOrNull { it >= earliest }
        if (said.year == 0) return listOfNotNull(near)
        val written = dateOrNull(said.year, said.month, said.day) ?: return emptyList()
        return if (written < earliest) listOfNotNull(written, near) else listOf(written)
    }

    /** One date, or two when that day of the month has only just passed. */
    private fun datesWithoutMonth(said: SaidDate, sentOn: LocalDate): List<LocalDate> = when (said.relative) {
        Relative.THIS_MONTH -> listOfNotNull(dayInMonth(said.day, sentOn))
        Relative.NEXT_MONTH -> listOfNotNull(dayInMonth(said.day, sentOn.plusMonths(1)))
        else -> {
            // Two months further is enough: there are never two months in a row without a 29th, 30th or 31st.
            val near = (-1L..2L).mapNotNull { months -> dayInMonth(said.day, sentOn.plusMonths(months)) }
            val passed = near.lastOrNull { it < sentOn && it >= sentOn.minusDays(DAYS_BACK_WITHOUT_MONTH) }
            listOfNotNull(passed, near.firstOrNull { it >= sentOn })
        }
    }

    private fun dayInMonth(day: Int, month: LocalDate): LocalDate? = dateOrNull(month.year, month.monthValue, day)

    /** The date, or a question when the message names another weekday with it. */
    private fun checkWeekday(date: LocalDate, weekday: DayOfWeek?, sentOn: LocalDate): DateAnswer {
        if (weekday == null || date.dayOfWeek == weekday) return DateAnswer.Known(date)
        val nearest = date.minusDays(3).with(TemporalAdjusters.nextOrSame(weekday))
        // A day that is still to come cannot be mixed up with one that has passed.
        val other = if (date >= sentOn && nearest < sentOn) nearest.plusWeeks(1) else nearest
        return ask(Why.WEEKDAY_MISMATCH, date, other)
    }

    /** "Jumat 2 minggu lagi" can be the Friday before or the one after the day that is two weeks away. */
    private fun weekdayAround(day: LocalDate, weekday: DayOfWeek): DateAnswer {
        if (day.dayOfWeek == weekday) return DateAnswer.Known(day)
        val next = day.with(TemporalAdjusters.next(weekday))
        return ask(Why.WHICH_WEEK, next.minusWeeks(1), next)
    }

    private fun weekdayAlone(weekday: DayOfWeek, relative: Relative, sentOn: LocalDate): DateAnswer {
        val next = sentOn.with(TemporalAdjusters.next(weekday))
        // For some people Sunday ends the week, for others it begins one, as on an Indonesian calendar. Said on a
        // Sunday, "Rabu minggu ini" is the coming one either way, but "Rabu minggu depan" can be that one or the next.
        val twoWeeksInUse = sentOn.dayOfWeek == DayOfWeek.SUNDAY && weekday != DayOfWeek.SUNDAY
        val monday = if (twoWeeksInUse) sentOn.plusDays(1) else sentOn.monday()
        val inThisWeek = monday.with(TemporalAdjusters.nextOrSame(weekday))
        val inNextWeek = inThisWeek.plusWeeks(1)
        return when (relative) {
            Relative.THIS_WEEK -> DateAnswer.Known(inThisWeek)
            Relative.NEXT_WEEK ->
                if (twoWeeksInUse) ask(Why.WHICH_WEEK, next, inNextWeek) else DateAnswer.Known(inNextWeek)
            Relative.NEXT ->
                if (next == inNextWeek) DateAnswer.Known(next) else ask(Why.WHICH_WEEK, next, inNextWeek)
            else ->
                if (sentOn.dayOfWeek == weekday) ask(Why.WHICH_WEEK, sentOn, next) else DateAnswer.Known(next)
        }
    }

    private fun ask(why: Why, vararg options: LocalDate): DateAnswer =
        DateAnswer.Ask(why, options.distinct().sorted())
}

/** The same answer, counted on by a number of days. */
internal fun DateAnswer.plusDays(days: Long): DateAnswer = when (this) {
    is DateAnswer.Known -> DateAnswer.Known(date.plusDays(days))
    is DateAnswer.Ask -> copy(options = options.map { it.plusDays(days) })
}

/** The first day of the week this day is in. */
fun LocalDate.monday(): LocalDate = with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

/** Null for [SaidWeekday.NONE]. */
internal fun SaidWeekday.toDayOfWeek(): DayOfWeek? = if (this == SaidWeekday.NONE) null else DayOfWeek.valueOf(name)

/** Null when the calendar has no such date, such as 31 February. */
internal fun dateOrNull(year: Int, month: Int, day: Int): LocalDate? =
    try {
        LocalDate.of(year, month, day)
    } catch (e: DateTimeException) {
        null
    }
