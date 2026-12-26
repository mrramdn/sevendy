package io.github.mrramdn.sevendy.form

import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import android.widget.LinearLayout
import android.widget.Space
import androidx.appcompat.content.res.AppCompatResources
import com.google.android.material.button.MaterialButton
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.Wording
import io.github.mrramdn.sevendy.ui.hasLargeText
import java.time.DayOfWeek

/** "Sen" to "Min" next to each other, or in two rows when the text is large. */
class WeekdayPicker @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    LinearLayout(context, attrs) {

    private val buttons = mutableMapOf<DayOfWeek, MaterialButton>()
    private var chosen = emptySet<DayOfWeek>()
    private var isMultiple = false

    var onChange: (Set<DayOfWeek>) -> Unit = {}

    init {
        orientation = VERTICAL
        putGaps()
        val places = if (context.hasLargeText) 4 else DayOfWeek.entries.size
        for (weekdays in DayOfWeek.entries.chunked(places)) {
            val row = LinearLayout(context)
            row.putGaps()
            for (weekday in weekdays) row.addDay(weekday)
            // The days of a row that is not full are as wide as those above them.
            repeat(places - weekdays.size) { row.addView(Space(context), LayoutParams(0, 0, 1f)) }
            addView(row, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }
    }

    private fun LinearLayout.putGaps() {
        dividerDrawable = AppCompatResources.getDrawable(context, R.drawable.form_gap_small)
        showDividers = SHOW_DIVIDER_MIDDLE
    }

    private fun LinearLayout.addDay(weekday: DayOfWeek) {
        val button = LayoutInflater.from(context).inflate(R.layout.form_weekday, this, false) as MaterialButton
        button.text = Wording.shortDay(weekday)
        button.contentDescription = Wording.day(weekday)
        button.setOnClickListener { pick(weekday) }
        buttons[weekday] = button
        addView(button)
    }

    private fun pick(weekday: DayOfWeek) {
        val days = when {
            !isMultiple -> setOf(weekday)
            weekday in chosen -> chosen - weekday
            else -> chosen + weekday
        }
        // The tap has turned the button over already, also when it has to stay as it was.
        show(days, isMultiple)
        onChange(days)
    }

    fun show(chosen: Set<DayOfWeek>, isMultiple: Boolean) {
        this.chosen = chosen
        this.isMultiple = isMultiple
        for ((weekday, button) in buttons) button.isChecked = weekday in chosen
    }

    /** What gets the focus when no day was picked. */
    val first: MaterialButton get() = buttons.getValue(DayOfWeek.MONDAY)
}
