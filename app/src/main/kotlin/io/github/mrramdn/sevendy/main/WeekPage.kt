package io.github.mrramdn.sevendy.main

import android.annotation.SuppressLint
import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.doOnLayout
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.core.widget.NestedScrollView
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.Event
import io.github.mrramdn.sevendy.core.Wording
import io.github.mrramdn.sevendy.ui.dp
import java.time.LocalDate
import java.time.LocalDateTime

private const val DAYS_A_WEEK = 7

/** In dp. A phone that lies on its side is lower than this. */
private const val LOW_SCREEN = 480

/** One week: the names of the days, what has no hour, and the hours. */
@SuppressLint("ViewConstructor") // Only the adapter makes it, never a layout.
class WeekPage(context: Context, private val onOpen: (Event) -> Unit) : LinearLayout(context) {

    private val pens = WeekPens(context)
    private val names: List<View>
    private val above: View
    private val aboveDays: List<LinearLayout>
    private val scroll: NestedScrollView
    private val grid: WeekGrid
    private var week: Week? = null

    init {
        orientation = VERTICAL
        // The hours stand on the left in every language of the phone.
        layoutDirection = LAYOUT_DIRECTION_LTR
        LayoutInflater.from(context).inflate(R.layout.week_page, this, true)
        above = findViewById(R.id.week_above)
        scroll = findViewById(R.id.week_scroll)
        grid = findViewById(R.id.week_grid)
        val nameRow: LinearLayout = findViewById(R.id.week_days)
        val aboveRow: LinearLayout = findViewById(R.id.week_above_days)
        names = List(DAYS_A_WEEK) {
            LayoutInflater.from(context).inflate(R.layout.week_day, nameRow, false).also { nameRow.addView(it) }
        }
        aboveDays = List(DAYS_A_WEEK) { newColumn().also { aboveRow.addView(it) } }
        if (resources.configuration.screenHeightDp < LOW_SCREEN) scrollAllButNames()
    }

    /** Otherwise there would be no room left for the hours. */
    private fun scrollAllButNames() {
        val content: LinearLayout = findViewById(R.id.week_content)
        val line: View = findViewById(R.id.week_line)
        for (view in listOf(line, above)) {
            removeView(view)
            content.addView(view, 0)
        }
    }

    private fun newColumn() = LinearLayout(context).apply {
        orientation = VERTICAL
        layoutParams = LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        setPadding(dp(1.5f).toInt(), 0, dp(1.5f).toInt(), 0)
    }

    fun show(new: Week, now: LocalDateTime) {
        grid.showNow(now)
        val old = week
        if (new == old) return
        week = new
        names.forEachIndexed { index, view ->
            view.isVisible = index < new.days.size
            if (view.isVisible) view.showName(new.days[index].date, new.today)
        }
        above.isVisible = new.hasAbove
        // Not gone: the columns stay where they are.
        findViewById<View>(R.id.week_deadlines).visibility = if (new.hasOnlyDeadlinesAbove) VISIBLE else INVISIBLE
        aboveDays.forEachIndexed { index, column ->
            column.isVisible = index < new.days.size
            column.showEntries(new.days.getOrNull(index)?.above.orEmpty())
        }
        grid.show(new, pens, onOpen)
        val end = if (new.isFirst) R.dimen.calendar_end else R.dimen.calendar_end_with_button
        scroll.updatePadding(bottom = resources.getDimensionPixelSize(end))
        if (new.monday != old?.monday) scrollToBegin(new, now)
    }

    private fun View.showName(date: LocalDate, today: LocalDate) {
        val isToday = date == today
        val name: TextView = findViewById(R.id.week_day_name)
        val number: TextView = findViewById(R.id.week_day_number)
        name.text = Wording.shortDay(date)
        name.setTextAppearance(if (isToday) R.style.Text_Sevendy_Small_Strong else R.style.Text_Sevendy_Small_Quiet)
        number.text = date.dayOfMonth.toString()
        number.setBackgroundResource(if (isToday) R.drawable.circle_main else 0)
        number.setTextColor(ContextCompat.getColor(context, if (isToday) R.color.on_main else R.color.text))
        val words = Wording.date(date, today)
        contentDescription = if (isToday) "$words, ${Wording.away(date, today).lowercase()}" else words
        ViewCompat.setAccessibilityHeading(this, true)
    }

    private fun LinearLayout.showEntries(entries: List<WeekEntry>) {
        while (childCount > entries.size) removeViewAt(childCount - 1)
        while (childCount < entries.size) addView(newEntry(isFirst = childCount == 0))
        entries.forEachIndexed { index, entry ->
            val view = getChildAt(index) as WeekBlockView
            view.show(entry)
            view.setOnClickListener { onOpen(entry.line.event) }
        }
    }

    private fun newEntry(isFirst: Boolean) = WeekBlockView(context, pens).apply {
        updatePadding(top = dp(6f).toInt(), bottom = dp(6f).toInt())
        minimumHeight = dp(28f).toInt()
        val size = LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        size.topMargin = if (isFirst) 0 else dp(2f).toInt()
        layoutParams = size
    }

    /** At the top, or in this week at a whole hour from which the present time can be seen. */
    private fun scrollToBegin(week: Week, now: LocalDateTime) = scroll.doOnLayout {
        val hoursInSight = (scroll.height / grid.hour).toInt()
        val hour = now.hour - hoursInSight / 2
        val isAtTop = !week.isThisWeek || hour <= week.firstHour
        scroll.scrollTo(0, if (isAtTop) 0 else grid.top + grid.heightOf(hour * 60).toInt())
    }
}
