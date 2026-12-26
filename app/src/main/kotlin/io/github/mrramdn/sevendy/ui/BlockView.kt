package io.github.mrramdn.sevendy.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Paint
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.BlockText
import io.github.mrramdn.sevendy.core.Look

/** "Hari ini" fits in it, so that all titles below each other begin at the same line. In sp: it grows with the text. */
private const val DAY_WIDTH = 62f

/**
 * One activity: the hour on the left, and what it is and where next to that. The same block stands in the list of days,
 * under the calendar of a month, in the timetable and in the sheet of a message.
 */
class BlockView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    LinearLayout(context, attrs) {

    private val times: LinearLayout
    private val hour: TextView
    private val end: TextView
    private val title: TextView
    private val details: TextView
    private val extra: TextView
    private val check: ImageButton
    private val palette = Palette(context)

    init {
        LayoutInflater.from(context).inflate(R.layout.view_block, this, true)
        times = findViewById(R.id.block_times)
        hour = findViewById(R.id.block_hour)
        end = findViewById(R.id.block_end)
        title = findViewById(R.id.block_title)
        details = findViewById(R.id.block_details)
        extra = findViewById(R.id.block_extra)
        check = findViewById(R.id.block_check)
        val side = dp(16f).toInt()
        val above = dp(12f).toInt()
        setPadding(side, above, side, above)
        minimumHeight = dp(66f).toInt()
        // One item with one text, also where it cannot be tapped.
        ViewCompat.setScreenReaderFocusable(this, true)
        if (context.hasLargeText) standBelowEachOther()
    }

    /** The hour gets a line of its own above the title. */
    private fun standBelowEachOther() {
        orientation = VERTICAL
        times.orientation = HORIZONTAL
        times.layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        (end.layoutParams as LayoutParams).marginStart = dp(10f).toInt()
        findViewById<View>(R.id.block_words).layoutParams =
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        check.layoutParams = LayoutParams(check.layoutParams.width, check.layoutParams.height, 0f)
            .apply { gravity = Gravity.END }
    }

    /** With [hasDay] the name of a day stands where the hour is, and that needs more room. */
    fun show(
        text: BlockText,
        look: Look,
        color: Int?,
        corners: Corners = Corners.ALONE,
        hasDay: Boolean = false,
    ) {
        val coat = palette.coat(look, color)
        val dayWidth = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, DAY_WIDTH, resources.displayMetrics)
        times.minimumWidth = (if (hasDay) dayWidth else dp(52f)).toInt()
        hour.show(text.hour, coat.ink)
        end.show(text.end, coat.ink)
        title.show(text.title, coat.ink)
        details.show(text.details, coat.ink)
        extra.show(text.extra, coat.ink)
        title.paintFlags =
            if (look == Look.OFF) title.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
            else title.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
        // Not gone: the titles of one day stand straight below each other, also of an entry without an hour.
        times.visibility = if (text.hour.isEmpty() && text.end.isEmpty()) INVISIBLE else VISIBLE
        if (context.hasLargeText) times.isVisible = text.hour.isNotEmpty() || text.end.isNotEmpty()
        contentDescription = text.spoken
        paintBlock(coat, corners)
        check.isVisible = false
    }

    private fun TextView.show(words: String, ink: Int) {
        text = words
        isVisible = words.isNotEmpty()
        setTextColor(ink)
    }

    /** The round check of a deadline. Call it after [show], and only for a deadline. */
    fun showCheck(isDone: Boolean, onTap: () -> Unit) {
        check.isVisible = true
        check.setImageResource(if (isDone) R.drawable.check_on else R.drawable.check_off)
        check.imageTintList = ColorStateList.valueOf(title.currentTextColor)
        val name = title.text
        check.contentDescription =
            context.getString(if (isDone) R.string.reopen_named else R.string.mark_done_named, name)
        check.setOnClickListener { onTap() }
    }
}
