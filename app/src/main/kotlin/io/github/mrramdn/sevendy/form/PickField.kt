package io.github.mrramdn.sevendy.form

import android.content.Context
import android.util.AttributeSet
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.view.updatePadding
import com.google.android.material.textfield.TextInputLayout
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.ui.dp

private val OPENING_KEYS = setOf(KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_SPACE)

/** Looks like a field to type in, but opens a picker. An hour that is not needed can be taken out again. */
class PickField @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    TextInputLayout(context, attrs) {

    init {
        // Not the context of the constructor: this one has the style for what stands in a field.
        LayoutInflater.from(getContext()).inflate(R.layout.form_pick_input, this, true)
        makeRoomForLabel()
        endIconMode = END_ICON_CUSTOM
        setErrorIconDrawable(null)
        setTextInputAccessibilityDelegate(SpokenAsButton(this))
    }

    fun onPick(open: () -> Unit) {
        input.setOnClickListener { open() }
        // A text field keeps the enter key to itself, also when nobody can type in it.
        input.setOnKeyListener { _, key, event ->
            val opens = key in OPENING_KEYS
            if (opens && event.action == KeyEvent.ACTION_UP) open()
            opens
        }
    }

    /** Without [onClear] there is only the arrow. */
    fun show(words: String, onClear: (() -> Unit)? = null) {
        if (input.text.toString() != words) input.setText(words)
        val icon = if (onClear == null) R.drawable.ic_down else R.drawable.ic_close
        endIconDrawable = AppCompatResources.getDrawable(context, icon)
        endIconContentDescription = if (onClear == null) null else context.getString(R.string.form_clear, hint)
        // Without a listener the arrow lets the tap through to the field.
        setEndIconOnClickListener(onClear?.let { clear -> OnClickListener { clear() } })
    }

    private val input get() = checkNotNull(editText)

    /** Nobody can type here, so a screen reader should not call it a text field. */
    private class SpokenAsButton(private val field: PickField) : AccessibilityDelegate(field) {
        override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfoCompat) {
            super.onInitializeAccessibilityNodeInfo(host, info)
            info.className = Button::class.java.name
            info.contentDescription = "${field.hint}, ${field.input.text.toString().ifEmpty { field.placeholderText }}"
        }
    }
}

/** Material brings the label and what stands below it so close together with large text that they overlap. */
fun TextInputLayout.makeRoomForLabel() {
    val label = resources.getDimension(R.dimen.form_label_height)
    editText?.updatePadding(top = (dp(10f) + label).toInt())
}

/** Says below the field what is wrong and draws a line around it, or takes both away when [words] is null. */
fun TextInputLayout.showMistake(words: String?) {
    // The same words once more would be read out at every letter.
    if (error?.toString() == words) return
    error = words
    isErrorEnabled = words != null
    val line = if (words == null) R.drawable.form_line else R.drawable.form_line_wrong
    editText?.foreground = AppCompatResources.getDrawable(context, line)
}
