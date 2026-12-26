package io.github.mrramdn.sevendy.main

import android.content.Context
import android.util.AttributeSet
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.widget.TextViewCompat
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.ui.dp
import kotlin.math.min

/** Larger than this the four words would not fit next to each other. They are short, and never change. */
private const val LARGEST_TEXT = 1.2f

/** The four places as words, at the bottom of the screen. */
class PlaceBar @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    LinearLayout(context, attrs) {

    /** Also called for the one that is there already. */
    var onPick: (Place) -> Unit = {}

    init {
        for (place in Place.entries) {
            val word = LayoutInflater.from(context).inflate(R.layout.place, this, false) as TextView
            word.id = place.button
            word.setText(place.title)
            val size = min(word.textSize, word.dp(15f) * LARGEST_TEXT)
            word.setTextSize(TypedValue.COMPLEX_UNIT_PX, size)
            TextViewCompat.setLineHeight(word, (size * 4 / 3).toInt())
            word.setOnClickListener { onPick(place) }
            ViewCompat.setAccessibilityDelegate(word, AsTab)
            addView(word)
        }
    }

    fun show(place: Place) {
        for (other in Place.entries) findViewById<View>(other.button).isSelected = other == place
    }

    /** Android has no class for this that a screen reader would know, so it gets the word. */
    private object AsTab : AccessibilityDelegateCompat() {
        override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfoCompat) {
            super.onInitializeAccessibilityNodeInfo(host, info)
            info.roleDescription = host.context.getString(R.string.tab)
        }
    }
}
