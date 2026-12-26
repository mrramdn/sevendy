package io.github.mrramdn.sevendy.ui

import android.view.View
import androidx.annotation.StringRes
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.withStarted
import com.google.android.material.R as MaterialR
import com.google.android.material.snackbar.Snackbar
import io.github.mrramdn.sevendy.R
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/** Runs [show] with every value of [flow], but only while the screen can be seen. In a fragment: of its view. */
fun <T> LifecycleOwner.whileSeen(flow: Flow<T>, show: suspend (T) -> Unit) {
    lifecycleScope.launch {
        repeatOnLifecycle(Lifecycle.State.STARTED) { flow.collect { show(it) } }
    }
}

/** Runs [act] with what went wrong, or null, once [saving] is over and the screen can be seen. */
fun LifecycleOwner.after(saving: Deferred<Int?>, act: (Int?) -> Unit) {
    lifecycleScope.launch {
        val problem = saving.await()
        withStarted { act(problem) }
    }
}

/** Long enough to read the line, see that it was the wrong entry, and reach the button. */
private const val UNDO_MS = 8_000

/** So much a sentence needs in the largest text on a small phone. Material cuts it after two lines. */
private const val MOST_LINES = 5

/** One line with [text] at the bottom of the window that this view is in, or over [above]. */
fun View.lineAtBottom(@StringRes text: Int, above: View?): Snackbar {
    val bar = Snackbar.make(this, text, Snackbar.LENGTH_LONG).setAnchorView(above).setTextMaxLines(MOST_LINES)
    // The buttons below it can still come into sight, after the very first entry.
    bar.isAnchorViewLayoutListenerEnabled = true
    // While it waits until the line before it has slid away, the library itself does not hold on to it.
    setTag(MaterialR.id.snackbar_text, bar)
    return bar
}

/** Shows what [model] says at the bottom of the screen, over [above], with "Urungkan" when that is possible. */
fun LifecycleOwner.showWhatIsSaid(model: AgendaViewModel, above: View) = whileSeen(model.said) { line ->
    val bar = above.lineAtBottom(line.text, above)
    if (line.undo != null) bar.setAction(R.string.undo) { model.undo(line.undo) }.setDuration(UNDO_MS)
    bar.show()
}
