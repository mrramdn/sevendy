package io.github.mrramdn.sevendy.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import androidx.annotation.LayoutRes
import androidx.appcompat.app.AppCompatActivity
import java.util.Locale

val INDONESIAN: Locale = Locale.forLanguageTag("id-ID")

/** Every screen is one. The app is Indonesian on every phone, and so are the calendar and the clock of Material. */
abstract class IndonesianActivity(@LayoutRes layout: Int = 0) : AppCompatActivity(layout) {

    @SuppressLint("AppBundleLocaleChanges") // The app has no other language that could be left out of a download.
    override fun attachBaseContext(base: Context) {
        // The calendar writes its dates in this one, whatever the language of the screen is.
        Locale.setDefault(INDONESIAN)
        // Only the language is filled in. What is left open, such as the theme and the size of text, is the phone's.
        val language = Configuration().apply {
            fontScale = 0f
            setLocale(INDONESIAN)
        }
        super.attachBaseContext(base.createConfigurationContext(language))
    }
}
