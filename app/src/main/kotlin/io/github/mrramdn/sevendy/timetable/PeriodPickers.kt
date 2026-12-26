package io.github.mrramdn.sevendy.timetable

import androidx.annotation.StringRes
import androidx.core.util.Pair
import androidx.fragment.app.FragmentManager
import com.google.android.material.datepicker.CalendarConstraints
import com.google.android.material.datepicker.DateValidatorPointBackward
import com.google.android.material.datepicker.DateValidatorPointForward
import com.google.android.material.datepicker.MaterialDatePicker
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.Break
import io.github.mrramdn.sevendy.core.Term
import io.github.mrramdn.sevendy.ui.dayFromPicker
import io.github.mrramdn.sevendy.ui.mondayFirst
import io.github.mrramdn.sevendy.ui.toPicker
import java.time.LocalDate

private const val TERM = "term"
private const val FIRST_DAY = "first_day"
private const val LAST_DAY = "last_day"
private const val BREAK = "break"

/** The pickers for the days of the term, and for a time without classes. */
class PeriodPickers(private val fragments: FragmentManager, private val model: TimetableViewModel) {

    init {
        // After the phone was turned they are there again, but without anybody who listens to them.
        for (tag in listOf(TERM, BREAK)) {
            @Suppress("UNCHECKED_CAST")
            (fragments.findFragmentByTag(tag) as MaterialDatePicker<Pair<Long, Long>>?)?.let { listen(it, tag) }
        }
        for (tag in listOf(FIRST_DAY, LAST_DAY)) {
            @Suppress("UNCHECKED_CAST")
            (fragments.findFragmentByTag(tag) as MaterialDatePicker<Long>?)?.let { listenForDay(it, tag) }
        }
    }

    /** Begins with the term as it is. */
    fun pickTerm() {
        val term = model.timetable.term
        open(TERM, R.string.timetable_term, term?.let { Pair(it.firstDay.toPicker(), it.lastDay.toPicker()) })
    }

    /** Begins without any days. The term that is over is only in the way of the next one. */
    fun pickNextTerm() = open(TERM, R.string.timetable_term, selection = null)

    fun pickBreak() = open(BREAK, R.string.timetable_breaks, selection = null)

    fun pickFirstDay() {
        val term = model.timetable.term ?: return
        val days = DateValidatorPointBackward.before(term.lastDay.toPicker())
        pickDay(FIRST_DAY, R.string.timetable_first_day, term.firstDay, days)
    }

    fun pickLastDay() {
        val term = model.timetable.term ?: return
        val days = DateValidatorPointForward.from(term.firstDay.toPicker())
        pickDay(LAST_DAY, R.string.timetable_last_day, term.lastDay, days)
    }

    private fun pickDay(tag: String, @StringRes title: Int, now: LocalDate, days: CalendarConstraints.DateValidator) {
        if (fragments.findFragmentByTag(tag) != null) return
        val picker = MaterialDatePicker.Builder.datePicker()
            .setTitleText(title)
            .setSelection(now.toPicker())
            .setCalendarConstraints(mondayFirst().setValidator(days).setOpenAt(now.toPicker()).build())
            .setPositiveButtonText(R.string.save)
            .setNegativeButtonText(R.string.close)
            .setNegativeButtonContentDescription(R.string.close)
            .build()
        listenForDay(picker, tag)
        picker.showNow(fragments, tag)
    }

    private fun listenForDay(picker: MaterialDatePicker<Long>, tag: String) {
        picker.addOnPositiveButtonClickListener { picked ->
            val day = dayFromPicker(picked)
            model.changeTerm { if (tag == FIRST_DAY) it.copy(firstDay = day) else it.copy(lastDay = day) }
        }
    }

    private fun open(tag: String, @StringRes title: Int, selection: Pair<Long, Long>?) {
        // A second tap can come before the first picker is in sight.
        if (fragments.findFragmentByTag(tag) != null) return
        val picker = MaterialDatePicker.Builder.dateRangePicker()
            .setTitleText(title)
            .setSelection(selection)
            .setCalendarConstraints(mondayFirst().build())
            .setPositiveButtonText(R.string.save)
            .setNegativeButtonText(R.string.close)
            .setNegativeButtonContentDescription(R.string.close)
            .build()
        listen(picker, tag)
        picker.showNow(fragments, tag)
    }

    private fun listen(picker: MaterialDatePicker<Pair<Long, Long>>, tag: String) {
        picker.addOnPositiveButtonClickListener { days ->
            save(tag, dayFromPicker(days.first), dayFromPicker(days.second))
        }
    }

    private fun save(tag: String, from: LocalDate, to: LocalDate) {
        if (tag == TERM) model.changeTerm { Term(from, to) } else model.addBreak(Break(from, to))
    }
}
