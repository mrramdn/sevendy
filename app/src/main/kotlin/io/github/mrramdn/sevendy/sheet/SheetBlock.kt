package io.github.mrramdn.sevendy.sheet

import androidx.annotation.StringRes
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.BlockText
import io.github.mrramdn.sevendy.core.Look
import io.github.mrramdn.sevendy.core.MessageSheet
import io.github.mrramdn.sevendy.ui.Corners
import io.github.mrramdn.sevendy.ui.DayName

/** What a tap on a block does. */
enum class Tap {
    NOTHING,

    /** Opens the form with what stands in the block. */
    FORM,

    /** Offers another entry of the agenda, or to leave this one out. */
    MENU,
}

/** What can be written on a button below a block. */
enum class RowButton(@StringRes val words: Int) {
    OTHER_DAY(R.string.sheet_other_day),

    /** The same, when there is no day to choose from. */
    PICK_DAY(R.string.pick_day),
    PICK_HOUR(R.string.pick_hour),
    UNKNOWN_HOUR(R.string.sheet_unknown_hour),
    PICK_ENTRY(R.string.sheet_pick_entry),
    NO_ENTRY(R.string.sheet_no_entry),
    TAKE_IN(R.string.sheet_take_in),
}

/** One answer to an [Ask], with what it decides. */
class Option(val words: String, val decide: MessageSheet.() -> MessageSheet)

/** Something to choose below a block. [question] and [reason] are empty when the options say enough. */
class Ask(
    val options: List<Option>,
    /** The place of the one that is taken, or null. */
    val chosen: Int? = null,
    val question: String = "",
    val reason: String = "",
    /** The options are too long to stand next to each other. */
    val isList: Boolean = false,
)

/** One block on the sheet with everything that belongs to it. A class that moves has two: the old day and the new. */
data class SheetBlock(
    /** The place in MessageSheet.items. */
    val item: Int,
    /** Null as long as nobody knows it. */
    val day: DayName?,
    val text: BlockText,
    val look: Look,
    /** The colour from Timetable.colorOf. */
    val color: Int?,
    val tap: Tap = Tap.NOTHING,
    val asks: List<Ask> = emptyList(),
    val buttons: List<RowButton> = emptyList(),
    /** The old day of what the next block shows. */
    val isBefore: Boolean = false,
    val corners: Corners = Corners.ALONE,
) {
    val isWaiting: Boolean get() = look == Look.UNSURE

    /** Nothing stands between this block and [next], so they can be one group. */
    private fun isJoinedWith(next: SheetBlock?): Boolean = next != null && day != null && day == next.day &&
        asks.isEmpty() && buttons.isEmpty() && !isWaiting && !next.isWaiting

    companion object {

        /** The same blocks, with those of one day against each other. */
        fun joined(blocks: List<SheetBlock>): List<SheetBlock> = blocks.mapIndexed { index, block ->
            val isFirst = blocks.getOrNull(index - 1)?.isJoinedWith(block) != true
            val isLast = !block.isJoinedWith(blocks.getOrNull(index + 1))
            block.copy(corners = Corners.entries.first { it.isFirst == isFirst && it.isLast == isLast })
        }
    }
}
