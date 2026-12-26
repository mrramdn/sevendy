package io.github.mrramdn.sevendy.core

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class DateResolverTest {
    /** 4 January 2027, a Monday. */
    private val monday = LocalDate.of(2027, 1, 4)

    private fun known(year: Int, month: Int, day: Int): DateAnswer = DateAnswer.Known(LocalDate.of(year, month, day))

    private fun ask(why: Why, vararg options: LocalDate): DateAnswer = DateAnswer.Ask(why, options.toList())

    private fun january(day: Int): LocalDate = LocalDate.of(2027, 1, day)

    private fun check(expected: DateAnswer, said: SaidDate, sentOn: LocalDate = monday) {
        assertEquals("$said sent on $sentOn", expected, DateResolver.resolve(said, sentOn))
    }

    // The table in docs/spec.md, row by row.

    @Test
    fun weekdayAndDateThatDisagree() {
        check(
            ask(Why.WEEKDAY_MISMATCH, january(8), january(9)),
            SaidDate(weekday = SaidWeekday.FRIDAY, day = 9, month = 1),
        )
    }

    @Test
    fun weekdayAlone() {
        check(known(2027, 1, 6), SaidDate(weekday = SaidWeekday.WEDNESDAY))
        check(ask(Why.WHICH_WEEK, january(4), january(11)), SaidDate(weekday = SaidWeekday.MONDAY))
    }

    @Test
    fun weekdayWithThisOrNext() {
        check(known(2027, 1, 8), SaidDate(weekday = SaidWeekday.FRIDAY, relative = Relative.THIS))
        check(
            ask(Why.WHICH_WEEK, january(8), january(15)),
            SaidDate(weekday = SaidWeekday.FRIDAY, relative = Relative.NEXT),
        )
        check(known(2027, 1, 15), SaidDate(weekday = SaidWeekday.FRIDAY, relative = Relative.NEXT_WEEK))
    }

    @Test
    fun relativeDays() {
        check(known(2027, 1, 5), SaidDate(relative = Relative.TOMORROW))
        check(known(2027, 1, 6), SaidDate(relative = Relative.DAY_AFTER_TOMORROW))
        check(known(2027, 1, 7), SaidDate(relative = Relative.IN_DAYS, inDays = 3))
        check(
            ask(Why.WEEKDAY_MISMATCH, january(5), january(8)),
            SaidDate(weekday = SaidWeekday.FRIDAY, relative = Relative.TOMORROW),
        )
    }

    @Test
    fun dayAndMonth() {
        check(known(2026, 12, 30), SaidDate(day = 30, month = 12))
        check(ask(Why.NO_SUCH_DATE), SaidDate(day = 31, month = 2))
        check(known(2027, 1, 5), SaidDate(day = 5, month = 1), LocalDate.of(2026, 12, 28))
        check(known(2026, 1, 9), SaidDate(weekday = SaidWeekday.FRIDAY, day = 9, month = 1, year = 2026))
        check(known(2027, 1, 5), SaidDate(weekday = SaidWeekday.TUESDAY, day = 5, month = 1))
    }

    @Test
    fun dayWithoutMonth() {
        check(known(2027, 1, 14), SaidDate(day = 14))
        check(ask(Why.WHICH_MONTH, january(2), LocalDate.of(2027, 2, 2)), SaidDate(day = 2))
        check(known(2027, 2, 5), SaidDate(day = 5, relative = Relative.NEXT_MONTH))
        check(known(2027, 3, 31), SaidDate(day = 31), LocalDate.of(2027, 2, 20))
    }

    @Test
    fun onlyAWeek() {
        check(ask(Why.NOT_SAID), SaidDate(relative = Relative.NEXT_WEEK))
    }

    // Edges the table does not show.

    @Test
    fun nothingThatNamesADay() {
        check(ask(Why.NOT_SAID), SaidDate())
        check(ask(Why.NOT_SAID), SaidDate(month = 1))
        check(ask(Why.NOT_SAID), SaidDate(relative = Relative.THIS_WEEK))
        check(ask(Why.NOT_SAID), SaidDate(relative = Relative.NEXT_MONTH))
        check(ask(Why.NOT_SAID), SaidDate(weekday = SaidWeekday.FRIDAY, relative = Relative.NEXT_MONTH))
        check(ask(Why.NOT_SAID), SaidDate(weekday = SaidWeekday.FRIDAY, relative = Relative.THIS_MONTH))
        check(ask(Why.NOT_SAID), SaidDate(weekday = SaidWeekday.FRIDAY, month = 1))
    }

    @Test
    fun aDayOfTheMonthThatHasJustPassed() {
        val february = LocalDate.of(2027, 2, 2)
        // The weekday says which of the two it is: 2 January is a Saturday, 2 February a Tuesday.
        check(known(2027, 1, 2), SaidDate(weekday = SaidWeekday.SATURDAY, day = 2))
        check(known(2027, 2, 2), SaidDate(weekday = SaidWeekday.TUESDAY, day = 2))
        check(
            ask(Why.WEEKDAY_MISMATCH, february, LocalDate.of(2027, 2, 3)),
            SaidDate(weekday = SaidWeekday.WEDNESDAY, day = 2),
        )
        // Fourteen days back is still asked about, fifteen is not.
        check(ask(Why.WHICH_MONTH, january(4), LocalDate.of(2027, 2, 4)), SaidDate(day = 4), january(18))
        check(known(2027, 2, 3), SaidDate(day = 3), january(18))
        // A year without a month changes nothing.
        check(ask(Why.WHICH_MONTH, january(2), february), SaidDate(day = 2, year = 2027))
    }

    @Test
    fun lastYearsNumberInJanuary() {
        check(
            ask(Why.WHICH_YEAR, LocalDate.of(2026, 1, 8), january(8)),
            SaidDate(day = 8, month = 1, year = 2026),
        )
        // 8 January is a Friday in 2027 and a Thursday in 2026.
        check(known(2027, 1, 8), SaidDate(weekday = SaidWeekday.FRIDAY, day = 8, month = 1, year = 2026))
        check(known(2026, 1, 8), SaidDate(weekday = SaidWeekday.THURSDAY, day = 8, month = 1, year = 2026))
        // Two weeks ago is not last year's number.
        check(known(2026, 12, 21), SaidDate(day = 21, month = 12, year = 2026))
        check(known(2028, 1, 8), SaidDate(day = 8, month = 1, year = 2028))
    }

    @Test
    fun todayWithAndWithoutItsWeekday() {
        check(known(2027, 1, 4), SaidDate(relative = Relative.TODAY))
        check(known(2027, 1, 4), SaidDate(weekday = SaidWeekday.MONDAY, relative = Relative.TODAY))
        // Saturday 2 January is nearer, but it has passed.
        check(
            ask(Why.WEEKDAY_MISMATCH, january(4), january(9)),
            SaidDate(weekday = SaidWeekday.SATURDAY, relative = Relative.TODAY),
        )
    }

    @Test
    fun inDaysOnlyCountsFrom1To400() {
        check(known(2028, 2, 8), SaidDate(relative = Relative.IN_DAYS, inDays = 400))
        check(ask(Why.NOT_SAID), SaidDate(relative = Relative.IN_DAYS, inDays = 401))
        check(ask(Why.NOT_SAID), SaidDate(relative = Relative.IN_DAYS, inDays = 0))
        check(ask(Why.NOT_SAID), SaidDate(relative = Relative.IN_DAYS, inDays = -1))
        check(known(2027, 1, 8), SaidDate(weekday = SaidWeekday.FRIDAY, relative = Relative.IN_DAYS, inDays = 0))
    }

    @Test
    fun dayOfTheMonthWinsFromARelativeWord() {
        check(known(2027, 1, 14), SaidDate(day = 14, relative = Relative.TOMORROW))
        check(known(2027, 3, 14), SaidDate(day = 14, month = 3, relative = Relative.NEXT_WEEK))
    }

    @Test
    fun endOfTheYear() {
        check(known(2027, 1, 1), SaidDate(relative = Relative.TOMORROW), LocalDate.of(2026, 12, 31))
        check(known(2027, 1, 1), SaidDate(weekday = SaidWeekday.FRIDAY), LocalDate.of(2026, 12, 30))
        check(known(2027, 1, 5), SaidDate(day = 5, relative = Relative.NEXT_MONTH), LocalDate.of(2026, 12, 28))
    }

    @Test
    fun aDateUpTo60DaysBackIsInThePast() {
        val march = LocalDate.of(2027, 3, 5)
        check(known(2027, 1, 4), SaidDate(day = 4, month = 1), march)
        check(known(2028, 1, 3), SaidDate(day = 3, month = 1), march)
    }

    @Test
    fun leapDay() {
        check(known(2028, 2, 29), SaidDate(day = 29, month = 2))
        check(known(2028, 2, 29), SaidDate(day = 29, month = 2), LocalDate.of(2028, 3, 10))
        check(known(2028, 2, 29), SaidDate(day = 29), LocalDate.of(2028, 2, 20))
        check(ask(Why.NO_SUCH_DATE), SaidDate(day = 29, month = 2), LocalDate.of(2026, 1, 4))
        check(ask(Why.NO_SUCH_DATE), SaidDate(day = 29, month = 2), LocalDate.of(2028, 7, 4))
        check(ask(Why.NO_SUCH_DATE), SaidDate(day = 29, month = 2, year = 2027))
    }

    @Test
    fun numbersOutsideTheCalendar() {
        check(ask(Why.NO_SUCH_DATE), SaidDate(day = 32))
        check(ask(Why.NO_SUCH_DATE), SaidDate(day = -1))
        check(ask(Why.NO_SUCH_DATE), SaidDate(day = 5, month = 13))
        check(ask(Why.NO_SUCH_DATE), SaidDate(day = 5, month = -1))
    }

    @Test
    fun dayInThisOrNextMonth() {
        check(known(2027, 1, 4), SaidDate(day = 4))
        check(known(2027, 1, 2), SaidDate(day = 2, relative = Relative.THIS_MONTH))
        check(ask(Why.NO_SUCH_DATE), SaidDate(day = 30, relative = Relative.NEXT_MONTH))
        check(known(2027, 3, 30), SaidDate(day = 30), LocalDate.of(2027, 2, 15))
    }

    @Test
    fun mismatchTakesTheNearestDay() {
        check(
            ask(Why.WEEKDAY_MISMATCH, january(9), january(11)),
            SaidDate(weekday = SaidWeekday.MONDAY, day = 9, month = 1),
        )
        check(
            ask(Why.WEEKDAY_MISMATCH, january(9), january(12)),
            SaidDate(weekday = SaidWeekday.TUESDAY, day = 9),
        )
        // The other day can be today.
        check(
            ask(Why.WEEKDAY_MISMATCH, january(4), january(5)),
            SaidDate(weekday = SaidWeekday.MONDAY, relative = Relative.TOMORROW),
        )
        // Saturday 2 January is nearer to the 5th, but it has passed.
        check(
            ask(Why.WEEKDAY_MISMATCH, january(5), january(9)),
            SaidDate(weekday = SaidWeekday.SATURDAY, day = 5, month = 1),
        )
    }

    @Test
    fun mismatchWithADateThatHasPassedStaysInThePast() {
        check(
            ask(Why.WEEKDAY_MISMATCH, LocalDate.of(2026, 12, 30), january(1)),
            SaidDate(weekday = SaidWeekday.FRIDAY, day = 30, month = 12),
        )
        check(
            ask(Why.WEEKDAY_MISMATCH, LocalDate.of(2026, 12, 9), LocalDate.of(2026, 12, 10)),
            SaidDate(weekday = SaidWeekday.THURSDAY, day = 9, month = 12, year = 2026),
        )
    }

    @Test
    fun weekdayInTheMiddleOfTheWeek() {
        val thursday = january(7)
        check(known(2027, 1, 4), SaidDate(weekday = SaidWeekday.MONDAY, relative = Relative.THIS_WEEK), thursday)
        // "Kamis besok" on a Thursday is not today.
        check(
            ask(Why.WHICH_WEEK, thursday, january(14)),
            SaidDate(weekday = SaidWeekday.THURSDAY, relative = Relative.THIS),
            thursday,
        )
        check(known(2027, 1, 11), SaidDate(weekday = SaidWeekday.MONDAY, relative = Relative.NEXT), thursday)
    }

    @Test
    fun onASundayTheWeekCanStillBegin() {
        val sunday = january(10)
        val thisWeek = SaidDate(weekday = SaidWeekday.WEDNESDAY, relative = Relative.THIS_WEEK)
        check(known(2027, 1, 13), thisWeek, sunday)
        check(ask(Why.WHICH_WEEK, january(13), january(20)), thisWeek.copy(relative = Relative.NEXT_WEEK), sunday)
        check(
            ask(Why.WHICH_WEEK, january(11), january(18)),
            SaidDate(weekday = SaidWeekday.MONDAY, relative = Relative.NEXT),
            sunday,
        )
        // Sunday itself is today or a week from now, whichever way the week is counted.
        check(known(2027, 1, 10), SaidDate(weekday = SaidWeekday.SUNDAY, relative = Relative.THIS_WEEK), sunday)
        check(known(2027, 1, 17), SaidDate(weekday = SaidWeekday.SUNDAY, relative = Relative.NEXT_WEEK), sunday)
        check(known(2027, 1, 17), SaidDate(weekday = SaidWeekday.SUNDAY, relative = Relative.NEXT), sunday)
    }

    @Test
    fun aWeekdayAndANumberOfWeeks() {
        val friday = SaidDate(weekday = SaidWeekday.FRIDAY, relative = Relative.IN_DAYS)
        check(ask(Why.WHICH_WEEK, january(8), january(15)), friday.copy(inDays = 7))
        check(ask(Why.WHICH_WEEK, january(15), january(22)), friday.copy(inDays = 14))
        check(known(2027, 1, 22), friday.copy(inDays = 14), january(8))
        check(known(2027, 1, 18), SaidDate(relative = Relative.IN_DAYS, inDays = 14))
        // Any other number of days has to fall on that weekday itself.
        check(ask(Why.WEEKDAY_MISMATCH, january(7), january(8)), friday.copy(inDays = 3))
    }

    @Test
    fun aDayOfTheMonthAcrossTheEndOfAMonth() {
        check(ask(Why.WHICH_MONTH, LocalDate.of(2026, 12, 30), january(30)), SaidDate(day = 30))
        check(ask(Why.WHICH_MONTH, january(30), LocalDate.of(2027, 3, 30)), SaidDate(day = 30), january(31))
    }

    @Test
    fun theOtherDayCanBeThreeDaysEarlier() {
        check(
            ask(Why.WEEKDAY_MISMATCH, january(6), january(9)),
            SaidDate(weekday = SaidWeekday.WEDNESDAY, day = 9, month = 1),
        )
    }
}
