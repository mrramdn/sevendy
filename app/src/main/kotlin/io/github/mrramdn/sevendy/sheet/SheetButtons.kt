package io.github.mrramdn.sevendy.sheet

import android.os.SystemClock
import android.view.ViewConfiguration
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.view.isVisible
import com.google.android.material.button.MaterialButton
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.ui.ButtonRow
import io.github.mrramdn.sevendy.ui.hasLargeText

/** What is on a button and what it does. */
class SheetButton(val words: String, val onTap: () -> Unit)

/** The one or two buttons that stay in sight at the bottom. The main one is on the right, or on top. */
class SheetButtons(private val row: ButtonRow) {

    private val main: MaterialButton = row.findViewById(R.id.sheet_main)
    private val second: MaterialButton = row.findViewById(R.id.sheet_second)

    /** When the buttons became what they are now, or when something new came above them. */
    private var changedAt = 0L

    /** [isQuiet]: the main button does not do yet what it is for, or there is nothing important to do. */
    fun show(main: SheetButton, second: SheetButton? = null, isQuiet: Boolean = false, isColumn: Boolean = false) {
        row.stand(isColumn || row.context.hasLargeText)
        this.main.show(main)
        color(if (isQuiet) R.color.tray else R.color.button, if (isQuiet) R.color.text else R.color.on_button)
        this.second.isVisible = second != null
        if (second != null) this.second.show(second)
    }

    /** Something has to be done first, so the main button only says that. A tap goes there. */
    fun showWaiting(main: SheetButton, second: SheetButton? = null, isColumn: Boolean = false) {
        show(main, second, isColumn = isColumn)
        color(R.color.tray, R.color.quiet)
    }

    /** From now on a tap counts again as the first one, or as the second of a double tap. */
    fun startAgain() {
        changedAt = SystemClock.uptimeMillis()
    }

    private fun MaterialButton.show(button: SheetButton) {
        if (text.toString() != button.words) startAgain()
        text = button.words
        setOnClickListener { if (!isSecondTap()) button.onTap() }
    }

    /** After "Simpan" there is "Selesai" in the same place, and a double tap must not hit both of them. */
    private fun isSecondTap(): Boolean =
        SystemClock.uptimeMillis() - changedAt < ViewConfiguration.getDoubleTapTimeout()

    private fun color(ground: Int, ink: Int) {
        main.backgroundTintList = AppCompatResources.getColorStateList(row.context, ground)
        main.setTextColor(AppCompatResources.getColorStateList(row.context, ink))
    }
}
