package io.github.mrramdn.sevendy.widget

import android.app.Application
import android.os.Build
import android.os.SystemClock
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import io.github.mrramdn.sevendy.ui.AgendaViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** What the page "Widget" says about the home screen of the phone. */
data class Offers(
    /** False when it does not let an app offer its widgets. Then only the user can put one there. */
    val areTaken: Boolean,
    val placed: Set<WidgetKind>,
    /** The one that the user tapped, when the phone did nothing at all with that. */
    val blocked: WidgetKind?,
)

/** After this long without a question of the home screen there will not be one any more. */
private const val WAIT_MS = 4_000L

private const val DOUBLE_TAP_MS = 1_000L

private val XIAOMI = setOf("xiaomi", "redmi", "poco")

class WidgetViewModel(app: Application, private val saved: SavedStateHandle) : AgendaViewModel(app) {

    private val widgets = sevendy.widgets
    private val areTaken = MutableStateFlow(widgets.canBeOffered)
    private val counts = MutableStateFlow(count())
    private val blocked: StateFlow<WidgetKind?> = saved.getStateFlow("blocked", null)

    val offers: Flow<Offers> = combine(areTaken, counts, blocked) { areTaken, counts, blocked ->
        Offers(areTaken, counts.filterValues { it > 0 }.keys, blocked)
    }

    private var waiting: Job? = null
    private var offeredAt: Long? = null

    init {
        sevendy.choices.knowsWidgets = true
        viewModelScope.launch { widgets.placed.collect { lookAgain() } }
    }

    private fun count(): Map<WidgetKind, Int> = WidgetKind.entries.associateWith { widgets.countOf(it) }

    /** Only Android knows whether a widget is there, so nothing is said before it does. */
    fun lookAgain() {
        val before = counts.value
        counts.value = count()
        if (counts.value.any { (kind, count) -> count > before.getValue(kind) }) stopWaiting()
    }

    fun offer(kind: WidgetKind) {
        val now = SystemClock.elapsedRealtime()
        // The second of two quick taps would make the home screen ask twice.
        if (offeredAt?.let { now - it < DOUBLE_TAP_MS } == true) return
        offeredAt = now
        stopWaiting()
        areTaken.value = widgets.offer(kind)
        if (!areTaken.value || Build.MANUFACTURER.lowercase() !in XIAOMI) return
        // There Android says that it asks the user, and nothing happens as long as the app may not add shortcuts.
        waiting = viewModelScope.launch {
            delay(WAIT_MS)
            saved["blocked"] = kind
        }
    }

    /** The home screen asks its question over this page, so nothing stands in the way. */
    fun onCovered() {
        waiting?.cancel()
    }

    private fun stopWaiting() {
        waiting?.cancel()
        saved["blocked"] = null
    }
}
