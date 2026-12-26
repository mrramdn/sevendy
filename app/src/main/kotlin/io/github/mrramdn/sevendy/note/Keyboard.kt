package io.github.mrramdn.sevendy.note

import android.view.View
import android.view.inputmethod.InputMethodManager

/** Puts the keyboard away. The focus goes as well, or it would be there again when the user comes back. */
fun View.stopTyping() {
    clearFocus()
    context.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(windowToken, 0)
}
