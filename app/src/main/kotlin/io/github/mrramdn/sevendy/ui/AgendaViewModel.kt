package io.github.mrramdn.sevendy.ui

import android.app.Application
import android.database.SQLException
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.SevendyApp
import io.github.mrramdn.sevendy.core.Agenda
import io.github.mrramdn.sevendy.core.Changes
import io.github.mrramdn.sevendy.core.Note
import java.time.Duration
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Turning the phone takes less than this, so the agenda is not read again for it. */
private const val KEEP_MS = 5_000L

/** One line at the bottom of the screen. "Urungkan" takes back the write that made version [undo]. */
data class Said(@StringRes val text: Int, val undo: Int? = null)

/** What every screen that shows the agenda needs: the agenda as it is now, and saving with a way back. */
open class AgendaViewModel(app: Application) : AndroidViewModel(app) {

    protected val sevendy = app as SevendyApp

    /** Null until it was read for the first time. */
    val agenda: StateFlow<Agenda?> = sevendy.store.version
        .map { sevendy.store.agenda() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(KEEP_MS), null)

    /** The newest day first. Null until they were read for the first time. */
    val notes: StateFlow<List<Note>?> = sevendy.store.version
        .map { sevendy.store.notes() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(KEEP_MS), null)

    /** Goes on every minute, for as long as a screen looks at it. */
    val now: StateFlow<LocalDateTime> = flow {
        while (true) {
            val now = sevendy.now()
            emit(now)
            delay(Duration.between(now, now.truncatedTo(ChronoUnit.MINUTES).plusMinutes(1)).toMillis())
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(), sevendy.now())

    private val lines = Channel<Said>(Channel.BUFFERED)
    val said: Flow<Said> = lines.receiveAsFlow()

    /** One save at a time, so that a second tap sees what the first one did. */
    private val saving = Mutex()

    /**
     * Saves what [change] makes of the agenda, and says [text] after that. Gives what went wrong, for whoever has to
     * do something about it, or null. Without a [text] nothing is said, also not what went wrong.
     */
    fun save(@StringRes text: Int?, change: (Agenda) -> Changes): Deferred<Int?> {
        val problem = CompletableDeferred<Int?>()
        viewModelScope.launch { problem.complete(write(text, change)) }
        return problem
    }

    private suspend fun write(@StringRes text: Int?, change: (Agenda) -> Changes): Int? = saving.withLock {
        // Not the agenda in memory: a message can have changed it while another screen was in front.
        val changes = change(sevendy.store.agenda())
        if (changes.isEmpty) return null
        val said = try {
            // The screen can be closed right after the tap, and it still has to be saved.
            val written = withContext(NonCancellable) { sevendy.store.apply(changes) }
            if (written == null) Said(R.string.changed_elsewhere) else Said(text ?: R.string.saved, written.version)
        } catch (e: SQLException) {
            Said(R.string.no_room)
        }
        if (text != null) say(said)
        if (said.undo == null) said.text else null
    }

    fun undo(version: Int) {
        viewModelScope.launch {
            try {
                val isUndone = withContext(NonCancellable) { sevendy.store.undo(version) }
                if (!isUndone) say(Said(R.string.cannot_undo))
            } catch (e: SQLException) {
                say(Said(R.string.no_room))
            }
        }
    }

    /** Waits until everything is saved, and said, that a tap began before this. */
    suspend fun untilSaved() = saving.withLock { }

    open fun say(line: Said) {
        lines.trySend(line)
    }
}
