package io.github.mrramdn.sevendy.widget

private const val MOST_ROWS = 5

/** What lies around all the rows: the padding of the layout of the widget, above and below. */
internal const val AROUND = 16

/** What lies around the text of one row at least: the padding of the block and the gap to the next one. */
private const val AROUND_ROW = 12

/** The part of that which is the gap. */
private const val BETWEEN_ROWS = 4

/** The height of the text in a row, in sp: the title and the place, and in a narrow widget the hour above those. */
private const val TEXT_OF_ROW = 41
private const val TEXT_OF_NARROW_ROW = 63

/** The line below the tasks that says how many more there are. */
private const val TEXT_OF_MORE = 24

/** Below this there is no room for the hour next to the title. */
private const val NARROW = 230

/** And below this none for the end next to the hour. */
private const val VERY_NARROW = 130

/** The day and the check of a task stand next to its title, so that needs more. */
private const val NARROW_FOR_TASKS = 276

/** How large the widget is, in dp. Large text needs more of that. */
data class WidgetSize(val width: Int, val height: Int, val fontScale: Float) {

    val isNarrow: Boolean get() = width / fontScale < NARROW

    /** The end of an entry is the first thing that can be missed. */
    val hasEnd: Boolean get() = !isVeryNarrow

    val isVeryNarrow: Boolean get() = width / fontScale < VERY_NARROW

    /** So many rows, of the height that a whole one needs, fit in the widget. */
    private val fits: Float
        get() {
            val text = if (isNarrow) TEXT_OF_NARROW_ROW else TEXT_OF_ROW
            return (height - AROUND) / (text * fontScale + AROUND_ROW)
        }

    val rows: Int get() = fits.toInt().coerceIn(1, MOST_ROWS)

    /** Whether [text] dp of text fit in the only row of a narrow widget. */
    fun hasRoomFor(text: Float): Boolean = isNarrow && rows == 1 && height - AROUND - BETWEEN_ROWS >= text

    /** Not when even one row is too high. The hour and the title matter more than the place. */
    val hasDetails: Boolean get() = fits >= 1

    /** Whether the day of a task has a column of its own. */
    val hasDayColumn: Boolean get() = width / fontScale >= NARROW_FOR_TASKS

    /** How many rows of [count] tasks there is room for, and whether that leaves a line for the others. */
    fun roomFor(count: Int): TaskRoom {
        val row = maxOf(TEXT_OF_ROW * fontScale + AROUND_ROW, SMALLEST_ROW)
        val inside = height - AROUND
        val rows = (inside / row).toInt()
        val hasDetails = rows > 0
        val most = rows.coerceIn(1, MOST_ROWS)
        if (count <= most) return TaskRoom(most, hasMore = false, hasDetails)
        // One task is worth more than a line that only counts the others.
        val besides = ((inside - TEXT_OF_MORE * fontScale) / row).toInt()
        return TaskRoom(besides.coerceIn(1, MOST_ROWS), hasMore = besides > 0, hasDetails)
    }

    private companion object {
        /** The check has to be easy to hit. */
        const val SMALLEST_ROW = 50f
    }
}

/** [rows] tasks, below them the line "dan 3 lagi" or not, and in each row the hour below the title or not. */
data class TaskRoom(val rows: Int, val hasMore: Boolean, val hasDetails: Boolean)
