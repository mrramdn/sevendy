package io.github.mrramdn.sevendy.widget

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.Agenda
import io.github.mrramdn.sevendy.core.DayLine
import io.github.mrramdn.sevendy.core.Wording
import io.github.mrramdn.sevendy.core.lookOf
import io.github.mrramdn.sevendy.core.text
import io.github.mrramdn.sevendy.core.upNext
import io.github.mrramdn.sevendy.remind.Notifications
import java.time.LocalDate
import java.time.LocalDateTime

/** Below the name of the day: "5", or smaller "1 Feb" in another month. */
private const val NUMBER_SP = 20f
private const val NUMBER_AND_MONTH_SP = 13f

/** What a line of text takes, for letters of size 1. */
private const val LINE = 1.3f

/** The column with the day. */
private const val DAY_SP = 44f

/** A word that needs even smaller letters is broken after all. */
private const val SMALLEST_SHARE = 0.7f

/** "Jadwal": what comes next, with the day on the left as in the agenda. */
class AgendaViews(context: Context, agenda: Agenda, now: LocalDateTime) : WidgetViews(context, agenda, now) {

    override val isEmpty: Boolean get() = upNext(agenda, now, 1).isEmpty()

    /** The height of a row with a title and a place of two lines each below the hour, in dp. */
    private val twoLinesEach: Float = with(context.resources) {
        val letters = 3 * getDimension(R.dimen.widget_strong) + 2 * getDimension(R.dimen.widget_text)
        letters * LINE / displayMetrics.density
    }

    override fun of(size: WidgetSize): RemoteViews {
        val widget = RemoteViews(context.packageName, R.layout.widget_agenda)
        val lines = upNext(agenda, now, size.rows)
        widget.setOnClickPendingIntent(android.R.id.background, Notifications.openApp(context, 0, eventId = null))
        widget.setViewVisibility(R.id.widget_nothing, if (lines.isEmpty()) View.VISIBLE else View.GONE)
        widget.setTextViewText(
            R.id.widget_nothing,
            context.getString(if (agenda.isEmpty) R.string.widget_empty else R.string.nothing_planned),
        )
        widget.removeAllViews(R.id.widget_rows)
        if (lines.isEmpty()) return widget
        for (index in 0 until size.rows) {
            val row = RemoteViews(
                context.packageName, if (size.isNarrow) R.layout.widget_row_narrow else R.layout.widget_row,
            )
            val line = lines.getOrNull(index)
            if (line == null) {
                // An empty row keeps its place. Otherwise the ones above it would grow into huge blocks.
                row.setViewVisibility(R.id.widget_row, View.INVISIBLE)
            } else {
                val isFirstOfDay = index == 0 || line.event.date != lines[index - 1].event.date
                row.show(line, isFirstOfDay, size)
            }
            widget.addView(R.id.widget_rows, row)
        }
        return widget
    }

    private fun RemoteViews.show(line: DayLine, isFirstOfDay: Boolean, size: WidgetSize) {
        val event = line.event
        val text = line.text()
        showDay(event.date)
        setViewVisibility(R.id.widget_day, if (isFirstOfDay) View.VISIBLE else View.INVISIBLE)
        showOrHide(R.id.widget_hour, text.hour)
        showOrHide(R.id.widget_end, if (size.hasEnd) text.end else "")
        setTextViewText(R.id.widget_title, text.title)
        showOrHide(R.id.widget_details, if (size.hasDetails) text.details else "")
        if (size.hasRoomFor(twoLinesEach)) {
            setInt(R.id.widget_title, "setMaxLines", 2)
            setInt(R.id.widget_details, "setMaxLines", 2)
            // They may need all of the height. Shorter ones stand in the middle anyway.
            val side = context.resources.getDimensionPixelSize(R.dimen.widget_side)
            setViewPadding(R.id.widget_text, side, 0, side, 0)
            showWholeWords(text.title, size)
        } else if (size.isNarrow && text.hour.isEmpty()) {
            // It takes the line of the hour as well.
            setInt(R.id.widget_title, "setMaxLines", 2)
        }

        val ink = listOf(R.id.widget_hour, R.id.widget_end, R.id.widget_title, R.id.widget_details)
        paint(R.id.widget_block, R.drawable.widget_block, line, agenda.timetable.lookOf(line, now), ink)
        opens(R.id.widget_row, line)
    }

    /** With large text one word can be wider than the block. Smaller letters keep it from being broken in two. */
    private fun RemoteViews.showWholeWords(title: String, size: WidgetSize) {
        val metrics = context.resources.displayMetrics
        val largest = context.resources.getDimension(R.dimen.widget_strong)
        val besides = AROUND + 2 * context.resources.getDimension(R.dimen.widget_side) / metrics.density
        val room = (size.width - besides) * metrics.density -
            TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, DAY_SP, metrics)
        val pen = Paint().apply {
            textSize = largest
            typeface = Typeface.DEFAULT_BOLD
        }
        val widest = title.split(' ').maxOf { pen.measureText(it) }
        if (widest <= room) return
        val letters = (largest * room / widest).coerceAtLeast(largest * SMALLEST_SHARE)
        setTextViewTextSize(R.id.widget_title, TypedValue.COMPLEX_UNIT_PX, letters)
    }

    /** Never "besok": the widget can still show it when that day has come. */
    private fun RemoteViews.showDay(date: LocalDate) {
        val isThisMonth = date.withDayOfMonth(1) == today.withDayOfMonth(1)
        val number = if (isThisMonth) "${date.dayOfMonth}" else "${date.dayOfMonth} ${Wording.shortMonth(date)}"
        setTextViewText(R.id.widget_day_name, Wording.shortDay(date))
        setTextViewText(R.id.widget_day_number, number)
        val size = if (isThisMonth) NUMBER_SP else NUMBER_AND_MONTH_SP
        setTextViewTextSize(R.id.widget_day_number, TypedValue.COMPLEX_UNIT_SP, size)
    }
}
