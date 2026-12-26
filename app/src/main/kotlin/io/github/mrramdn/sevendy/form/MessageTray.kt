package io.github.mrramdn.sevendy.form

import android.view.View
import androidx.core.view.doOnLayout
import androidx.core.view.isVisible
import com.google.android.material.button.MaterialButton
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.ui.MessageView

private const val LINES = 4

/** The announcement above the fields, to copy from. Only its first lines, or the fields would be out of sight. */
class MessageTray(tray: View, private val model: FormViewModel) {

    private val message: MessageView = tray.findViewById(R.id.form_message)
    private val toggle: MaterialButton = tray.findViewById(R.id.form_message_toggle)

    init {
        val words = model.request.message
        tray.isVisible = words.isNotEmpty()
        message.show(words, marks = emptyList())
        toggle.setOnClickListener {
            model.isMessageOpen = !model.isMessageOpen
            show()
        }
        show()
        // How many lines it takes is only known when its width is.
        message.doOnLayout { it.post { toggle.isVisible = model.isMessageOpen || isCutOff() } }
    }

    private fun show() {
        message.maxLines = if (model.isMessageOpen) Int.MAX_VALUE else LINES
        toggle.setText(if (model.isMessageOpen) R.string.form_message_less else R.string.show_all)
    }

    private fun isCutOff(): Boolean {
        val layout = message.layout
        return layout.lineCount > LINES || layout.getEllipsisCount(layout.lineCount - 1) > 0
    }
}
