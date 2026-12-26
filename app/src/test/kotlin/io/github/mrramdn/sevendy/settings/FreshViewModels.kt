package io.github.mrramdn.sevendy.settings

import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory

/**
 * Every test has an app of its own, but AndroidX keeps the first one it saw for all view models that only need an app.
 * Call this before a screen is opened. On a phone there is only one app, so there it is right.
 */
fun forgetOldApp() {
    val kept = AndroidViewModelFactory::class.java.getDeclaredField("_instance")
    kept.isAccessible = true
    kept.set(null, null)
}
