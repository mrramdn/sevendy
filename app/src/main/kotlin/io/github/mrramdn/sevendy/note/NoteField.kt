package io.github.mrramdn.sevendy.note

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.text.Editable
import android.text.InputFilter
import android.text.ParcelableSpan
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.CharacterStyle
import android.text.style.DynamicDrawableSpan
import android.text.style.LineHeightSpan
import android.text.style.ParagraphStyle
import android.text.style.SuggestionSpan
import android.util.AttributeSet
import android.util.TypedValue
import android.view.MotionEvent
import android.view.ViewConfiguration
import androidx.appcompat.widget.AppCompatEditText
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.Note
import io.github.mrramdn.sevendy.core.endOfTitle
import io.github.mrramdn.sevendy.ui.dp

/** So much more room there is below the title than between two lines, in dp. */
private const val BELOW_TITLE = 6f

/** The text of a note on the whole page. The first line is the title, and has large letters while it is typed. */
class NoteField @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    AppCompatEditText(context, attrs) {

    /** Gets the whole text after every change by the user. */
    var onType: (String) -> Unit = {}

    /** There is no room for what was typed or pasted. */
    var onFull: () -> Unit = {}

    private val textSizeOfRest = textSize
    private val font: Typeface? = typeface
    private val title = TitleSpan(context.semibold, titleSize(), dp(BELOW_TITLE).toInt())
    private var isShowing = false

    init {
        addTextChangedListener(Style())
        styleEmpty()
    }

    private fun titleSize(): Float {
        val style = context.obtainStyledAttributes(R.style.Text_Sevendy_Title, intArrayOf(android.R.attr.textSize))
        return style.getDimension(0, textSize).also { style.recycle() }
    }

    fun show(note: String) {
        isShowing = true
        // What is there already may be longer, and stays.
        filters = emptyArray()
        setText(note)
        filters = arrayOf(MostLetters())
        isShowing = false
    }

    /** The hint and the cursor in an empty note are as large as the title that will stand there. */
    private fun styleEmpty() {
        val isEmpty = text.isNullOrEmpty()
        val size = if (isEmpty) titleSize() else textSizeOfRest
        if (textSize == size) return
        setTextSize(TypedValue.COMPLEX_UNIT_PX, size)
        typeface = if (isEmpty) context.semibold else font
    }

    /** Below the text a tap means its end, and not the letter of the last line that is straight above it. */
    @SuppressLint("ClickableViewAccessibility") // super calls performClick, and this only moves the cursor after it.
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val isHandled = super.onTouchEvent(event)
        val isTap = event.action == MotionEvent.ACTION_UP &&
            event.eventTime - event.downTime < ViewConfiguration.getLongPressTimeout()
        val end = totalPaddingTop + (layout?.height ?: 0)
        if (isTap && isFocused && event.y + scrollY > end) setSelection(length())
        return isHandled
    }

    /** Keeps the title large, and takes away what was pasted along with the words: colours, sizes, pictures. */
    private inner class Style : TextWatcher {
        private var changed = 0..0

        override fun beforeTextChanged(text: CharSequence, start: Int, count: Int, after: Int) = Unit

        override fun onTextChanged(text: CharSequence, start: Int, before: Int, count: Int) {
            changed = start..start + count
        }

        override fun afterTextChanged(text: Editable) {
            text.getSpans(changed.first, minOf(changed.last, text.length), Any::class.java)
                .filter { text.isFormat(it) }
                .forEach { text.removeSpan(it) }
            // Only when it moved, because Android then measures these lines once more.
            val end = endOfTitle(text)
            if (end == 0) {
                text.removeSpan(title)
            } else if (text.getSpanStart(title) != 0 || text.getSpanEnd(title) != end) {
                text.setSpan(title, 0, end, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
            }
            styleEmpty()
            if (!isShowing) onType(text.toString())
        }

        /** Not what the keyboard needs for the word that is being typed, and for its suggestions. */
        private fun Spanned.isFormat(span: Any): Boolean {
            val isStyle = span is CharacterStyle && span !is SuggestionSpan || span is ParagraphStyle
            val isFromOutside = span is ParcelableSpan || span is DynamicDrawableSpan
            return isStyle && isFromOutside && getSpanFlags(span) and Spanned.SPAN_COMPOSING == 0
        }
    }

    private class TitleSpan(font: Typeface?, size: Float, private val below: Int) :
        FontSpan(font, size), LineHeightSpan {

        /** Called for each line of the title. Only the last one, before the rest of the note, gets the room. */
        override fun chooseHeight(
            text: CharSequence, start: Int, end: Int, top: Int, lineHeight: Int, metrics: Paint.FontMetricsInt,
        ) {
            if (end > (text as Spanned).getSpanEnd(this)) {
                metrics.descent += below
                metrics.bottom += below
            }
        }
    }

    private inner class MostLetters : InputFilter.LengthFilter(Note.MOST_LETTERS) {
        override fun filter(
            source: CharSequence, start: Int, end: Int, dest: Spanned, dstart: Int, dend: Int,
        ): CharSequence? = super.filter(source, start, end, dest, dstart, dend).also { if (it != null) onFull() }
    }
}
