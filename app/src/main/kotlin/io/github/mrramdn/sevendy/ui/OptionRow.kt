package io.github.mrramdn.sevendy.ui

import android.content.Context
import android.util.AttributeSet
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import androidx.annotation.ColorInt
import androidx.core.content.withStyledAttributes
import androidx.core.view.isVisible
import com.google.android.material.materialswitch.MaterialSwitch
import io.github.mrramdn.sevendy.R

/** What stands at the end of a row. The numbers are those of the attribute "end". */
private const val ARROW = 1
private const val TOGGLE = 2

/** One line of a list of choices: a name, below it how it stands now, and an arrow or a switch at the end. */
class OptionRow @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    LinearLayout(context, attrs) {

    private val name: TextView
    private val note: TextView
    private val toggle: MaterialSwitch
    private var hasSwitch = false

    init {
        LayoutInflater.from(context).inflate(R.layout.view_option_row, this, true)
        name = findViewById(R.id.option_name)
        note = findViewById(R.id.option_note)
        toggle = findViewById(R.id.option_switch)
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(64f).toInt()
        val side = resources.getDimensionPixelSize(R.dimen.text_side)
        val above = dp(12f).toInt()
        setPadding(side, above, side, above)
        setBackgroundResource(context.touchable())
        isFocusable = true
        context.withStyledAttributes(attrs, R.styleable.OptionRow) {
            name.text = getText(R.styleable.OptionRow_android_text)
            showNote(getText(R.styleable.OptionRow_note))
            val end = getInt(R.styleable.OptionRow_end, 0)
            hasSwitch = end == TOGGLE
            toggle.isVisible = hasSwitch
            findViewById<View>(R.id.option_arrow).isVisible = end == ARROW
        }
    }

    private fun Context.touchable(): Int {
        val value = android.util.TypedValue()
        theme.resolveAttribute(android.R.attr.selectableItemBackground, value, true)
        return value.resourceId
    }

    fun showNote(words: CharSequence?) {
        note.text = words
        note.isVisible = !words.isNullOrEmpty()
    }

    fun colorName(@ColorInt color: Int) = name.setTextColor(color)

    /** Only for a row with a switch. It changes when the app says so, and not already by the tap. */
    var isOn: Boolean
        get() = toggle.isChecked
        set(value) {
            toggle.isChecked = value
        }

    /** A screen reader hears one switch with a name, and not a row with a switch in it. */
    override fun getAccessibilityClassName(): CharSequence =
        if (hasSwitch) Switch::class.java.name else super.getAccessibilityClassName()

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        if (!hasSwitch) return
        info.isCheckable = true
        info.isChecked = isOn
    }
}
