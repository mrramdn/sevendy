package io.github.mrramdn.sevendy.sheet

import androidx.core.util.Pair
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.Fragment
import com.google.android.material.datepicker.DateValidatorPointBackward
import com.google.android.material.datepicker.MaterialDatePicker
import com.google.android.material.timepicker.MaterialTimePicker
import com.google.android.material.timepicker.TimeFormat
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.MessageSheet
import io.github.mrramdn.sevendy.core.Term
import io.github.mrramdn.sevendy.ui.dayFromPicker
import io.github.mrramdn.sevendy.ui.mondayFirst
import io.github.mrramdn.sevendy.ui.toPicker
import java.time.LocalDate
import java.time.LocalTime

private const val SENDING_DAY = "sending-day"
private const val TERM = "term"
private const val FIRST_DAY = "first-day"
private const val DAY = "day"
private const val HOUR = "hour"

/** [change], or nothing when there is no row [item]. */
internal fun MessageSheet.ifThere(item: Int, change: MessageSheet.() -> MessageSheet): MessageSheet =
    if (item in rows.indices) change() else this

/** Somewhere to begin when nobody knows the hour. */
private const val FIRST_HOUR = 8

/**
 * The calendars and the clock. What one of them is for stands in its tag, with the item it is about, because it comes
 * back by itself when the phone is turned, but without its listeners.
 */
class SheetPickers(
    private val host: Fragment,
    private val decide: (MessageSheet.() -> MessageSheet) -> Unit,
    /** Also when nothing was picked. */
    private val onClosed: () -> Unit,
) {

    /** Closes what Android brought back, together with the list of entries. */
    fun close() {
        for (picker in host.childFragmentManager.fragments) {
            (picker as? DialogFragment)?.dismissNow()
        }
    }

    /** Call it when the view of [host] is made. */
    fun listenAgain() {
        for (picker in host.childFragmentManager.fragments) {
            picker.tag?.let { listen(picker, it) }
        }
    }

    fun pickDay(item: Int, near: LocalDate) =
        show(calendar(R.string.pick_day).setSelection(near.toPicker()).build(), "$DAY $item")

    fun pickSendingDay(day: LocalDate, today: LocalDate) {
        val past = mondayFirst()
            .setEnd(today.toPicker())
            .setValidator(DateValidatorPointBackward.before(today.toPicker()))
            .build()
        val calendar = calendar(R.string.sheet_sent).setSelection(day.toPicker()).setCalendarConstraints(past)
        show(calendar.build(), SENDING_DAY)
    }

    fun pickTerm(term: Term) {
        val picker = MaterialDatePicker.Builder.dateRangePicker()
            .setTitleText(R.string.sheet_term)
            .setPositiveButtonText(R.string.pick)
            .setNegativeButtonText(R.string.close)
            .setSelection(Pair(term.firstDay.toPicker(), term.lastDay.toPicker()))
            .setCalendarConstraints(mondayFirst().build())
            .build()
        show(picker, TERM)
    }

    fun pickFirstDay(near: LocalDate) =
        show(calendar(R.string.sheet_first_day).setSelection(near.toPicker()).build(), FIRST_DAY)

    fun pickHour(item: Int) {
        val picker = MaterialTimePicker.Builder()
            .setTitleText(R.string.pick_hour)
            .setPositiveButtonText(R.string.pick)
            .setNegativeButtonText(R.string.close)
            .setTimeFormat(TimeFormat.CLOCK_24H)
            .setHour(FIRST_HOUR)
            .build()
        show(picker, "$HOUR $item")
    }

    private fun calendar(title: Int) = MaterialDatePicker.Builder.datePicker()
        .setTitleText(title)
        .setCalendarConstraints(mondayFirst().build())
        .setPositiveButtonText(R.string.pick)
        .setNegativeButtonText(R.string.close)

    private fun show(picker: DialogFragment, tag: String) {
        // A quick second tap must not open two of them.
        if (host.childFragmentManager.findFragmentByTag(tag) != null) return
        listen(picker, tag)
        picker.show(host.childFragmentManager, tag)
    }

    private fun listen(picker: Fragment, tag: String) {
        val item = tag.substringAfter(' ').toIntOrNull()
        when (picker) {
            is MaterialDatePicker<*> -> {
                picker.addOnPositiveButtonClickListener { picked(tag, item, picker.selection) }
                picker.addOnDismissListener { onClosed() }
            }
            is MaterialTimePicker -> picker.addOnPositiveButtonClickListener {
                if (item != null) decide { ifThere(item) { pickHour(item, LocalTime.of(picker.hour, picker.minute)) } }
            }
        }
    }

    private fun picked(tag: String, item: Int?, selection: Any?) {
        when {
            selection is Pair<*, *> -> {
                val first = selection.first as? Long ?: return
                val last = selection.second as? Long ?: return
                decide { during(Term(dayFromPicker(first), dayFromPicker(last))) }
            }
            selection !is Long -> return
            tag == SENDING_DAY -> decide { countFrom(dayFromPicker(selection)) }
            tag == FIRST_DAY -> decide { inNewTerm(dayFromPicker(selection)) }
            item != null -> decide { ifThere(item) { pickDay(item, dayFromPicker(selection)) } }
        }
    }
}
