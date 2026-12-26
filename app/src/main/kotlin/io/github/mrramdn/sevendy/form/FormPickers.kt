package io.github.mrramdn.sevendy.form

import androidx.annotation.StringRes
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.FragmentActivity
import com.google.android.material.datepicker.MaterialDatePicker
import com.google.android.material.timepicker.MaterialTimePicker
import com.google.android.material.timepicker.TimeFormat
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.ui.dayFromPicker
import io.github.mrramdn.sevendy.ui.mondayFirst
import io.github.mrramdn.sevendy.ui.toPicker
import java.time.LocalTime

private const val DATE = "date"
private const val START = "start"
private const val END = "end"

/** Where the clock stands when there is no hour yet. */
private val MORNING = LocalTime.of(8, 0)
private val LAST_MINUTE = LocalTime.of(23, 59)

/** The pickers for the day and the hours of the form. */
class FormPickers(private val screen: FragmentActivity, private val model: FormViewModel) {

    private val fragments = screen.supportFragmentManager

    init {
        // After the phone was turned they are there again, but without anybody who listens to them.
        find<MaterialDatePicker<Long>>(DATE)?.let { listenToDate(it) }
        find<MaterialTimePicker>(START)?.let { listenToStart(it) }
        find<MaterialTimePicker>(END)?.let { listenToEnd(it) }
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T : DialogFragment> find(tag: String): T? = fragments.findFragmentByTag(tag) as T?

    fun pickDate() {
        val day = model.form.date ?: model.now.value.toLocalDate()
        val picker = MaterialDatePicker.Builder.datePicker()
            .setTitleText(R.string.form_pick_date)
            .setSelection(day.toPicker())
            .setCalendarConstraints(mondayFirst().build())
            .setPositiveButtonText(R.string.pick)
            .setNegativeButtonText(R.string.close)
            .build()
        listenToDate(picker)
        picker.open(DATE)
    }

    private fun listenToDate(picker: MaterialDatePicker<Long>) {
        picker.addOnPositiveButtonClickListener { model.change { copy(date = dayFromPicker(it)) } }
    }

    fun pickStart() {
        val form = model.form
        val title = if (form.isDeadline) R.string.form_pick_deadline else R.string.form_pick_start
        val picker = clock(title, form.start ?: if (form.isDeadline) LAST_MINUTE else MORNING)
        listenToStart(picker)
        picker.open(START)
    }

    private fun listenToStart(picker: MaterialTimePicker) {
        picker.addOnPositiveButtonClickListener { model.pickStart(LocalTime.of(picker.hour, picker.minute)) }
    }

    fun pickEnd() {
        val form = model.form
        val picker = clock(R.string.form_pick_end, form.end ?: form.start ?: MORNING)
        listenToEnd(picker)
        picker.open(END)
    }

    private fun listenToEnd(picker: MaterialTimePicker) {
        picker.addOnPositiveButtonClickListener {
            model.change { copy(end = LocalTime.of(picker.hour, picker.minute)) }
        }
    }

    private fun clock(@StringRes title: Int, time: LocalTime): MaterialTimePicker = MaterialTimePicker.Builder()
        .setTheme(R.style.ThemeOverlay_Sevendy_Clock)
        .setTimeFormat(TimeFormat.CLOCK_24H)
        .setTitleText(title)
        .setHour(time.hour)
        .setMinute(time.minute)
        .setPositiveButtonText(R.string.pick)
        .setNegativeButtonText(R.string.close)
        .build()

    private fun DialogFragment.open(tag: String) {
        // A second tap can come before the first picker is in sight.
        if (fragments.findFragmentByTag(tag) != null) return
        val window = screen.window
        WindowCompat.getInsetsController(window, window.decorView).hide(WindowInsetsCompat.Type.ime())
        showNow(fragments, tag)
    }
}
