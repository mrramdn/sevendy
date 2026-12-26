package io.github.mrramdn.sevendy.sheet

import android.graphics.Bitmap
import android.view.View
import android.view.ViewGroup.LayoutParams
import android.widget.ImageView
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.core.view.doOnPreDraw
import androidx.core.view.isVisible
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.ui.MarkedWords
import io.github.mrramdn.sevendy.ui.MessageView

/** More lines than this are collapsed, so that the rest of the sheet is in sight. */
private const val MAX_LINES = 8

/** What came in to be read: the tray with the text of the message, or with the picture. */
class MessagePart(private val root: View) {

    private val label: TextView = root.findViewById(R.id.sheet_message_label)
    private val text: MessageView = root.findViewById(R.id.sheet_message_text)
    private val all: View = root.findViewById(R.id.sheet_message_all)
    private val picture: ImageView = root.findViewById(R.id.sheet_message_picture)
    private val enlargeButton: TextView = root.findViewById(R.id.sheet_message_enlarge)
    private var isExpanded = false
    private var isEnlarged = false

    init {
        text.maxLines = MAX_LINES
        all.setOnClickListener { expand() }
        picture.setOnClickListener { enlarge(!isEnlarged) }
        enlargeButton.setOnClickListener { enlarge(!isEnlarged) }
        enlarge(false)
    }

    fun hide() {
        root.isVisible = false
    }

    fun showText(words: String, @StringRes name: Int, marks: List<MarkedWords>) {
        root.isVisible = true
        label.setText(name)
        text.isVisible = true
        picture.isVisible = false
        enlargeButton.isVisible = false
        text.show(words, marks)
        // How many lines there are is only known once it has its width.
        text.doOnPreDraw { all.isVisible = !isExpanded && text.lineCount > MAX_LINES }
    }

    /** [image] is null as long as it is not unpacked yet. */
    fun showPicture(image: Bitmap?, @StringRes name: Int) {
        root.isVisible = true
        label.setText(name)
        text.isVisible = false
        all.isVisible = false
        picture.isVisible = image != null
        picture.setImageBitmap(image)
        enlargeButton.isVisible = image != null
    }

    private fun expand() {
        isExpanded = true
        text.maxLines = Int.MAX_VALUE
        all.isVisible = false
    }

    /** As wide as the tray, or not higher than a part of the sheet. */
    private fun enlarge(isLarge: Boolean) {
        isEnlarged = isLarge
        val resources = root.resources
        picture.maxHeight =
            if (isLarge) Int.MAX_VALUE else resources.getDimensionPixelSize(R.dimen.sheet_picture_height)
        picture.layoutParams = picture.layoutParams.apply {
            width = if (isLarge) LayoutParams.MATCH_PARENT else LayoutParams.WRAP_CONTENT
        }
        val action = resources.getString(if (isLarge) R.string.sheet_shrink else R.string.sheet_enlarge)
        enlargeButton.text = action
        picture.contentDescription = "${resources.getString(R.string.sheet_picture)}. $action"
    }
}
