package io.github.mrramdn.sevendy.sheet

import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.LayoutRes
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import com.google.android.material.button.MaterialButton
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.MessageSheet
import io.github.mrramdn.sevendy.ui.BlockView
import io.github.mrramdn.sevendy.ui.ChoiceGroup
import io.github.mrramdn.sevendy.ui.DayLabel
import io.github.mrramdn.sevendy.ui.DayName
import io.github.mrramdn.sevendy.ui.dp
import io.github.mrramdn.sevendy.ui.hasLargeText

/** What can be done with the blocks of a [BlockList]. */
interface BlockActions {
    fun onTap(block: SheetBlock, view: View)
    fun onButton(block: SheetBlock, button: RowButton)
    fun decide(change: MessageSheet.() -> MessageSheet)
}

/** The blocks of the sheet below each other. The views stay when the blocks change, so nothing blinks or jumps. */
class BlockList @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    LinearLayout(context, attrs) {

    private var blocks: List<SheetBlock> = emptyList()

    init {
        orientation = VERTICAL
    }

    /** Without [actions] there is only something to see. */
    fun show(blocks: List<SheetBlock>, actions: BlockActions? = null) {
        this.blocks = blocks
        showEach(blocks, R.layout.sheet_block) { view, block -> bind(view, block, actions) }
    }

    /** The first block that waits for an answer, or null. */
    fun waiting(): View? = getChildAt(blocks.indexOfFirst { it.isWaiting })?.findViewById(R.id.row_block)

    private fun bind(view: View, block: SheetBlock, actions: BlockActions?) {
        showDay(view.findViewById(R.id.row_day), block)
        showBlock(view, block, actions)
        view.findViewById<ViewGroup>(R.id.sheet_asks).showEach(block.asks, R.layout.sheet_ask) { part, ask ->
            showAsk(part, ask, block.isWaiting, actions)
        }
        showButtons(view.findViewById(R.id.sheet_row_buttons), block, actions)
        view.updatePadding(bottom = gapBelow(block))
    }

    private fun gapBelow(block: SheetBlock): Int = resources.getDimensionPixelSize(
        when {
            !block.corners.isLast -> R.dimen.block_gap
            block.isBefore -> R.dimen.sheet_moved_gap
            else -> R.dimen.day_gap
        },
    )

    /** Only with the first block of a day. The others keep the place free. */
    private fun showDay(label: DayLabel, block: SheetBlock) {
        label.visibility = when {
            block.corners.isFirst -> VISIBLE
            context.hasLargeText -> GONE
            else -> INVISIBLE
        }
        when (val day = block.day) {
            is DayName.Dated -> label.show(day.date, day.today)
            is DayName.Weekday -> label.show(day.weekday)
            null -> label.showWord("?", context.getString(R.string.sheet_day_unknown))
        }
    }

    private fun showBlock(row: View, block: SheetBlock, actions: BlockActions?) {
        val view = row.findViewById<BlockView>(R.id.row_block)
        val box = row.findViewById<View>(R.id.sheet_box)
        box.background = null
        view.show(block.text, block.look, block.color, block.corners)
        if (block.isWaiting) {
            // The dashed line goes around the question as well.
            box.background = view.background
            view.background = null
        }
        view.setOnClickListener { actions?.onTap(block, view) }
        view.isClickable = actions != null && block.tap != Tap.NOTHING
    }

    private fun showAsk(view: View, ask: Ask, isInside: Boolean, actions: BlockActions?) {
        val side = if (isInside) dp(16f).toInt() else 0
        // Inside the box the block has room below it already.
        view.updatePadding(left = side, top = if (isInside) 0 else dp(12f).toInt(), right = side)
        view.findViewById<TextView>(R.id.sheet_question).showIfAny(ask.question)
        view.findViewById<TextView>(R.id.sheet_reason).showIfAny(ask.reason)
        val options = view.findViewById<ChoiceGroup>(R.id.sheet_options)
        options.isVisible = ask.options.isNotEmpty()
        options.standAs(isList = ask.isList || context.hasLargeText)
        options.show(ask.options.map { it.words }, ask.chosen) { index ->
            // After the tap is done, because the answer can take these buttons away.
            options.post { actions?.decide(ask.options[index].decide) }
        }
    }

    private fun ChoiceGroup.standAs(isList: Boolean) {
        val direction = if (isList) VERTICAL else HORIZONTAL
        if (orientation == direction) return
        // The buttons were made for the other direction.
        removeAllViews()
        orientation = direction
    }

    private fun showButtons(row: ViewGroup, block: SheetBlock, actions: BlockActions?) {
        row.isVisible = block.buttons.isNotEmpty()
        for (place in 0 until row.childCount) {
            val button = row.getChildAt(place) as MaterialButton
            val meaning = block.buttons.getOrNull(place)
            button.isVisible = meaning != null
            if (meaning == null) continue
            button.setText(meaning.words)
            button.setOnClickListener { actions?.onButton(block, meaning) }
        }
        val isLastInBox = block.isWaiting && block.asks.isNotEmpty() && block.buttons.isEmpty()
        findBox(row).updatePadding(bottom = if (isLastInBox) dp(14f).toInt() else 0)
    }

    private fun findBox(row: ViewGroup): View = row.parent as View
}

fun TextView.showIfAny(words: String) {
    text = words
    isVisible = words.isNotEmpty()
}

/** One view from [layout] for each of [items]. Those that are there already are used again. */
private fun <T> ViewGroup.showEach(items: List<T>, @LayoutRes layout: Int, show: (View, T) -> Unit) {
    while (childCount > items.size) removeViewAt(childCount - 1)
    while (childCount < items.size) LayoutInflater.from(context).inflate(layout, this)
    items.forEachIndexed { index, item -> show(getChildAt(index), item) }
}
