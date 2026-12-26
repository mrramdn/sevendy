package io.github.mrramdn.sevendy.course

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import androidx.appcompat.widget.AppCompatTextView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat
import androidx.core.view.children
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.Presence
import io.github.mrramdn.sevendy.core.Wording
import io.github.mrramdn.sevendy.ui.dp
import kotlin.math.ceil
import kotlin.math.max

/** The classes of a term from left to right and from top to bottom, as many in a row as fit. */
class SessionGrid @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    ViewGroup(context, attrs) {

    private val leastSpace = dp(2f).toInt()
    private val spaceBelow = dp(10f).toInt()
    private var inRow = 1

    fun show(row: SessionsRow, onTap: (SessionSquare) -> Unit) {
        while (childCount > row.squares.size) removeViewAt(childCount - 1)
        while (childCount < row.squares.size) addView(SessionView(context))
        row.squares.forEachIndexed { index, square ->
            (getChildAt(index) as SessionView).show(square, row.color) { onTap(square) }
        }
    }

    /** All of them are as wide as the one with the longest date. */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val free = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        children.forEach { it.measure(free, free) }
        val wide = children.maxOfOrNull { it.measuredWidth } ?: 0
        val high = children.maxOfOrNull { it.measuredHeight } ?: 0
        inRow = max(1, (width - paddingLeft - paddingRight + leastSpace) / (wide + leastSpace))
        val exactly = MeasureSpec.makeMeasureSpec(wide, MeasureSpec.EXACTLY)
        children.forEach { it.measure(exactly, MeasureSpec.makeMeasureSpec(high, MeasureSpec.EXACTLY)) }
        val rows = (childCount + inRow - 1) / inRow
        setMeasuredDimension(width, max(0, rows * (high + spaceBelow) - spaceBelow))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val inside = width - paddingLeft - paddingRight
        children.forEachIndexed { index, child ->
            val left = if (inRow == 1) 0 else index % inRow * (inside - child.measuredWidth) / (inRow - 1)
            val top = index / inRow * (child.measuredHeight + spaceBelow)
            val start = paddingLeft + left
            child.layout(start, top, start + child.measuredWidth, top + child.measuredHeight)
        }
    }
}

/** One class: a square that says what became of it, and its date below that. */
private class SessionView(context: Context) : AppCompatTextView(context) {

    private val painter = PresencePainter(this)
    private val square = RectF()
    private val corner = dp(10f)
    private var presence = Presence.AHEAD
    private var color: Int? = null
    private val touched = RippleDrawable(
        ColorStateList.valueOf(ContextCompat.getColor(context, R.color.ripple)),
        null,
        GradientDrawable().apply {
            cornerRadius = corner
            setColor(Color.WHITE)
        },
    )

    init {
        gravity = Gravity.CENTER_HORIZONTAL or Gravity.BOTTOM
        setPadding(0, dp(SIDE + 4f).toInt(), 0, 0)
    }

    fun show(session: SessionSquare, color: Int?, onTap: () -> Unit) {
        presence = session.presence
        this.color = color
        val event = session.event
        val isToday = event.date == session.today
        text = Wording.shortDayAndMonth(event.date)
        // Always as wide as in semibold, or a tap could change how many of them fit in a row.
        setTextAppearance(R.style.Text_Sevendy_Small_Strong)
        val wide = ceil(paint.measureText(text.toString())).toInt()
        minWidth = max(resources.getDimensionPixelSize(R.dimen.touch), wide)
        if (!isToday) setTextAppearance(R.style.Text_Sevendy_Small_Quiet)
        val away = if (isToday) ", ${Wording.away(event.date, session.today).lowercase()}" else ""
        contentDescription = Wording.date(event.date, session.today) + away
        ViewCompat.setStateDescription(this, context.getString(session.state))
        setOnClickListener(if (session.canBeMissed) OnClickListener { onTap() } else null)
        // After the listener, because taking one away leaves the view clickable.
        isClickable = session.canBeMissed
        isFocusable = session.canBeMissed
        background = if (session.canBeMissed) touched else null
        ViewCompat.setScreenReaderFocusable(this, true)
        if (session.canBeMissed) {
            val isMissed = presence == Presence.MISSED
            val action = context.getString(if (isMissed) R.string.course_mark_attended else R.string.course_mark_missed)
            ViewCompat.replaceAccessibilityAction(this, AccessibilityActionCompat.ACTION_CLICK, action, null)
        } else {
            // The class can have been cancelled while the page was open.
            ViewCompat.removeAccessibilityAction(this, AccessibilityActionCompat.ACTION_CLICK.id)
        }
        invalidate()
    }

    private val SessionSquare.state: Int
        get() = when (presence) {
            Presence.ATTENDED -> R.string.course_attended
            Presence.MISSED -> R.string.course_missed
            Presence.CANCELLED -> R.string.course_cancelled
            Presence.AHEAD -> if (canBeMissed) R.string.course_going else R.string.course_ahead
        }

    /** One that does nothing is no button for a screen reader either. */
    override fun getAccessibilityClassName(): CharSequence =
        if (isClickable) Button::class.java.name else View::class.java.name

    override fun onDraw(canvas: Canvas) {
        square.set(0f, 0f, width.toFloat(), dp(SIDE))
        painter.draw(canvas, presence, color, square, corner)
        super.onDraw(canvas)
    }

    private companion object {
        const val SIDE = 42f
    }
}
