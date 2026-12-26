package io.github.mrramdn.sevendy.ui

import android.content.Context
import android.util.AttributeSet
import android.view.Gravity
import android.view.LayoutInflater
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.Wording
import java.time.DayOfWeek
import java.time.LocalDate

/**
 * The day that stands to the left of its first block: "Sen" with a 4 below it, and "Feb" when it is not this month.
 * In a timetable it is only "Sen".
 */
class DayLabel @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    LinearLayout(context, attrs) {

    private val name: TextView
    private val number: TextView
    private val month: TextView

    init {
        LayoutInflater.from(context).inflate(R.layout.view_day_label, this, true)
        name = findViewById(R.id.day_name)
        number = findViewById(R.id.day_number)
        month = findViewById(R.id.day_month)
        orientation = if (context.hasLargeText) HORIZONTAL else VERTICAL
        gravity = if (context.hasLargeText) Gravity.CENTER_VERTICAL else Gravity.CENTER_HORIZONTAL
        if (context.hasLargeText) {
            dividerDrawable = AppCompatResources.getDrawable(context, R.drawable.gap_8)
            showDividers = SHOW_DIVIDER_MIDDLE
            setPadding(0, 0, 0, dp(6f).toInt())
            // Next to the number, and no longer below it.
            month.updateLayoutParams<MarginLayoutParams> { topMargin = 0 }
        }
        ViewCompat.setAccessibilityHeading(this, true)
    }

    fun show(date: LocalDate, today: LocalDate) {
        val isToday = date == today
        name.text = Wording.shortDay(date)
        name.setTextAppearance(if (isToday) R.style.Text_Sevendy_Small_Strong else R.style.Text_Sevendy_Small_Quiet)
        standAt(6f)
        number.isVisible = true
        number.text = date.dayOfMonth.toString()
        number.setBackgroundResource(if (isToday) R.drawable.circle_main else 0)
        number.setTextColor(ContextCompat.getColor(context, if (isToday) R.color.on_main else R.color.text))
        month.isVisible = date.withDayOfMonth(1) != today.withDayOfMonth(1)
        month.text = Wording.shortMonth(date)
        contentDescription = "${Wording.away(date, today)}, ${Wording.date(date, today)}"
    }

    /** So far below the top of the block that both lines of writing look level. */
    private fun standAt(top: Float) {
        if (!context.hasLargeText) setPadding(0, dp(top).toInt(), 0, 0)
    }

    fun show(weekday: DayOfWeek) {
        showWord(Wording.shortDay(weekday), Wording.day(weekday))
    }

    /** A question mark for a day that is not known yet. */
    fun showWord(word: String, spoken: String) {
        standAt(13f)
        name.text = word
        name.setTextAppearance(R.style.Text_Sevendy_Strong)
        number.isVisible = false
        month.isVisible = false
        contentDescription = spoken
    }
}
