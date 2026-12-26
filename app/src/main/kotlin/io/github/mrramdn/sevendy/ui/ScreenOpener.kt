package io.github.mrramdn.sevendy.ui

import android.content.ActivityNotFoundException
import android.os.SystemClock
import android.view.View
import androidx.annotation.IdRes
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import io.github.mrramdn.sevendy.R

/** Between two taps that are meant as two there is more. */
private const val DOUBLE_TAP_MS = 1_000L

/**
 * Opens other screens for [owner], one at a time. The second of two quick taps can come before the first screen is in
 * sight, and would open it twice. Some phones miss a page of their settings, or have no app that picks a file or a
 * picture. Then it says so at the bottom of [screen], over the view [above] when that has to stay in sight.
 */
class ScreenOpener(
    private val owner: LifecycleOwner,
    private val screen: () -> View,
    @IdRes private val above: Int? = null,
) {
    /** When the last one was opened. Null when the user has come back from it. */
    private var openedAt: Long? = null

    init {
        val untilBack = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) openedAt = null }
        owner.lifecycle.addObserver(untilBack)
    }

    private val isOpening: Boolean
        get() {
            val since = SystemClock.elapsedRealtime() - (openedAt ?: return false)
            // What was opened can be in the other half of a split screen. Then this one is never left.
            return !owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) || since < DOUBLE_TAP_MS
        }

    fun open(start: () -> Unit) {
        if (isOpening) return
        try {
            start()
            openedAt = SystemClock.elapsedRealtime()
        } catch (e: ActivityNotFoundException) {
            val view = screen()
            view.lineAtBottom(R.string.no_app, above = above?.let { view.findViewById(it) }).show()
        }
    }
}
