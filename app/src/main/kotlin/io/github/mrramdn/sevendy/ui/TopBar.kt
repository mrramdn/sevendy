package io.github.mrramdn.sevendy.ui

import android.content.Context
import android.util.AttributeSet
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.core.content.withStyledAttributes
import io.github.mrramdn.sevendy.R

/** The arrow back and the title, at the top of every screen that is opened from the agenda. */
class TopBar @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : LinearLayout(context, attrs) {

    private val title: TextView

    init {
        LayoutInflater.from(context).inflate(R.layout.view_top_bar, this, true)
        title = findViewById(R.id.top_title)
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(56f).toInt()
        val side = dp(4f).toInt()
        setPadding(side, 0, dp(16f).toInt(), 0)
        context.withStyledAttributes(attrs, R.styleable.TopBar) { show(getText(R.styleable.TopBar_android_text)) }
        findViewById<View>(R.id.top_back).setOnClickListener {
            (context as? ComponentActivity)?.onBackPressedDispatcher?.onBackPressed()
        }
    }

    fun show(words: CharSequence?) {
        title.text = words
    }
}
