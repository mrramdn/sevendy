package io.github.mrramdn.sevendy.widget

import android.app.PendingIntent
import android.content.Context
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.DimenRes
import androidx.annotation.IdRes
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.Agenda
import io.github.mrramdn.sevendy.core.DayLine
import io.github.mrramdn.sevendy.core.State
import io.github.mrramdn.sevendy.core.lookOf
import io.github.mrramdn.sevendy.core.narrowTaskDetails
import io.github.mrramdn.sevendy.core.taskDetails
import io.github.mrramdn.sevendy.core.taskText
import io.github.mrramdn.sevendy.core.tasksInWidget
import io.github.mrramdn.sevendy.main.MainActivity
import io.github.mrramdn.sevendy.main.Place
import java.time.LocalDateTime

/** The check on the right with what is beside it, in dp. */
private const val CHECK = 50

/** How small the letters may become to show the whole line: with the usual size of text, and with a large one. */
private const val SMALLEST = 0.9f
private const val SMALLEST_OF_LARGE = 0.7f

/** "Tugas": what is still to be handed in, to be ticked off right there. See [Agenda.tasksInWidget] for [ticked]. */
class TaskViews(context: Context, agenda: Agenda, now: LocalDateTime, ticked: Set<Long> = emptySet()) :
    WidgetViews(context, agenda, now) {

    private val lines = agenda.tasksInWidget(now, ticked)

    override val isEmpty: Boolean get() = lines.isEmpty()

    override fun of(size: WidgetSize): RemoteViews {
        val widget = RemoteViews(context.packageName, R.layout.widget_tasks)
        // Also what the line "dan 3 lagi" does: it lies on the ground.
        widget.setOnClickPendingIntent(android.R.id.background, openTasks())
        widget.showIf(R.id.widget_tasks_nothing, isEmpty)
        val room = size.roomFor(lines.size)
        widget.showIf(R.id.widget_tasks_more, room.hasMore)
        widget.setTextViewText(R.id.widget_tasks_more, counted(lines.size - room.rows))
        widget.removeAllViews(R.id.widget_tasks_rows)
        if (isEmpty) return widget

        val shown = lines.take(room.rows)
        // The only row counts the others itself when there is no line below it. The day makes room for that.
        val others = if (room.hasMore) 0 else lines.size - shown.size
        val hasDayColumn = size.hasDayColumn && others == 0
        val letters = Letters(context, roomForWords(size, hasDayColumn))
        val titles = shown.map { it.event.title }
        val titleShare = size.shareOf(letters.shareFor(titles, R.dimen.widget_strong, isTitle = true))
        val details =
            if (hasDayColumn) detailsOf(shown, size, letters) else narrowDetailsOf(shown, others, size, letters)
        // Never larger than the titles, or the day would look more important than what there is to do.
        val detailsShare = minOf(titleShare, size.shareOf(letters.shareFor(details, R.dimen.widget_text)))
        for (index in 0 until room.rows) {
            val row = RemoteViews(context.packageName, R.layout.widget_task)
            val line = shown.getOrNull(index)
            if (line == null) {
                // An empty row keeps its place. Otherwise the ones above it would grow into huge blocks.
                row.setViewVisibility(R.id.widget_task, View.INVISIBLE)
            } else {
                row.show(line, shapeOf(index, shown.size), hasDayColumn, others)
                row.setLetters(R.id.widget_task_title, R.dimen.widget_strong, titleShare)
                row.setLetters(R.id.widget_task_details, R.dimen.widget_text, detailsShare)
                row.showOrHide(R.id.widget_task_details, if (room.hasDetails) details[index] else "")
            }
            widget.addView(R.id.widget_tasks_rows, row)
        }
        return widget
    }

    /** In each row the longest that fits. */
    private fun detailsOf(shown: List<DayLine>, size: WidgetSize, letters: Letters): List<String> = shown.map { line ->
        val hasNamesake = shown.any { it !== line && it.event.title == line.event.title }
        letters.firstThatFits(line.taskDetails(now, hasNamesake).map { listOf(it) }, size).single()
    }

    /** All rows say the same parts, so the longest one that fits in each of them. */
    private fun narrowDetailsOf(shown: List<DayLine>, others: Int, size: WidgetSize, letters: Letters): List<String> {
        val choices = shown.map { line ->
            val details = line.narrowTaskDetails(now)
            if (others == 0) details else details.map { "$it, ${counted(others)}" } + "${details.last()}, +$others"
        }
        val steps = 0..choices.maxOf { it.lastIndex }
        return letters.firstThatFits(steps.map { step -> choices.map { it[minOf(step, it.lastIndex)] } }, size)
    }

    /** The first of these ways to fill all rows, or the last one when none of them fits. */
    private fun Letters.firstThatFits(ways: List<List<String>>, size: WidgetSize): List<String> =
        ways.firstOrNull { shareFor(it, R.dimen.widget_text) >= size.smallestShare } ?: ways.last()

    private fun counted(others: Int): String = context.getString(R.string.widget_more, others)

    /** Between the day, or the side of the block, and the check. In pixels. */
    private fun roomForWords(size: WidgetSize, hasDayColumn: Boolean): Float = with(context.resources) {
        val day = if (hasDayColumn) getDimension(R.dimen.widget_day) else 0f
        (size.width - AROUND - CHECK) * displayMetrics.density - getDimension(R.dimen.widget_side) - day
    }

    private val WidgetSize.smallestShare: Float
        get() = (SMALLEST / fontScale).coerceIn(SMALLEST_OF_LARGE, SMALLEST)

    /**
     * How large the letters are, the same in all rows, when they [fit] with this part of their usual size: a little
     * smaller when that saves the end of a line. What is longer is cut off.
     */
    private fun WidgetSize.shareOf(fit: Float): Float = when {
        fit >= smallestShare -> fit
        // Large letters in a narrow widget leave hardly a word, so there they become smaller in any case.
        isVeryNarrow -> smallestShare
        else -> 1f
    }

    private fun RemoteViews.setLetters(@IdRes id: Int, @DimenRes letters: Int, share: Float) =
        setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_PX, context.resources.getDimension(letters) * share)

    private fun openTasks(): PendingIntent = PendingIntent.getActivity(
        context, 0, MainActivity.intent(context, Place.TASKS),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /** Rows are one group, and only the outside of that is round. */
    private fun shapeOf(index: Int, count: Int): Int = when {
        count == 1 -> R.drawable.widget_block
        index == 0 -> R.drawable.widget_block_top
        index == count - 1 -> R.drawable.widget_block_bottom
        else -> R.drawable.widget_block_middle
    }

    private fun RemoteViews.show(line: DayLine, shape: Int, hasDayColumn: Boolean, others: Int) {
        val event = line.event
        val text = line.taskText(now)
        setImageViewResource(R.id.widget_task_ground, shape)
        showIf(R.id.widget_task_day, hasDayColumn)
        setTextViewText(R.id.widget_task_day_name, text.hour)
        setTextViewText(R.id.widget_task_date, text.end)
        setTextViewText(R.id.widget_task_title, text.title)

        val look = agenda.timetable.lookOf(line, now)
        val ink = listOf(
            R.id.widget_task_day_name, R.id.widget_task_date, R.id.widget_task_title, R.id.widget_task_details,
        )
        paint(R.id.widget_task_ground, line, look, ink)
        opens(R.id.widget_task_open, line, if (others == 0) text.spoken else "${text.spoken}, ${counted(others)}")

        val isDone = event.state == State.DONE
        setImageViewResource(R.id.widget_task_check, if (isDone) R.drawable.check_on else R.drawable.check_off)
        paintPicture(R.id.widget_task_check, line, look)
        val name = context.getString(if (isDone) R.string.widget_reopen else R.string.mark_done)
        setContentDescription(R.id.widget_task_check, "$name, ${event.title}")
        setOnClickPendingIntent(R.id.widget_task_check, CheckReceiver.intent(context, event.id, isDone = !isDone))
    }
}
