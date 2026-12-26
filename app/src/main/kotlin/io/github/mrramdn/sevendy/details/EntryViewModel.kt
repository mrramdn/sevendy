package io.github.mrramdn.sevendy.details

import android.app.Application
import androidx.annotation.StringRes
import androidx.lifecycle.viewModelScope
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.Agenda
import io.github.mrramdn.sevendy.core.Changes
import io.github.mrramdn.sevendy.core.Event
import io.github.mrramdn.sevendy.core.State
import io.github.mrramdn.sevendy.ui.AgendaViewModel
import io.github.mrramdn.sevendy.ui.Said
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

/** A screen with entries. [DetailsSheet] can lie over it, and works on the same model. */
interface ShowsEntries {
    val model: EntryViewModel
}

/** What such a screen needs besides the agenda: opening an entry, and changing one with a tap. */
open class EntryViewModel(app: Application) : AgendaViewModel(app) {

    private val opened = Channel<Long>(Channel.BUFFERED)

    /** The entries to show everything about, by their id. */
    val toOpen: Flow<Long> = opened.receiveAsFlow()

    /** Shows everything about an entry. One from a notification or the widget can be gone by now. */
    fun open(eventId: Long) {
        viewModelScope.launch {
            // Not from the flow: right after the screen comes back it still has the agenda from before.
            val isThere = sevendy.store.agenda().events.any { it.id == eventId }
            if (isThere) opened.send(eventId) else say(Said(R.string.entry_gone))
        }
    }

    /**
     * Saves what [change] makes of an entry. It can be gone by now, and then nothing of it is saved. For [text] see
     * [save].
     */
    fun saveEntry(eventId: Long, @StringRes text: Int?, change: (Agenda, Event) -> Changes) = save(text) { agenda ->
        val event = agenda.events.find { it.id == eventId }
        if (event == null) say(Said(R.string.entry_gone))
        event?.let { change(agenda, it) } ?: Changes()
    }

    /** A tap on the round check of a deadline. */
    fun check(event: Event) {
        if (event.state == State.DONE) reopen(event) else finish(event)
    }

    fun finish(event: Event) = save(R.string.finished) {
        if (it.has(event, State.DONE)) Changes() else it.finishing(event)
    }

    fun reopen(event: Event) = save(R.string.reopened) {
        if (it.has(event, State.ACTIVE)) Changes() else it.reopening(event)
    }

    /** After a quick second tap on the same check, and then there is nothing left to save. */
    private fun Agenda.has(event: Event, state: State) = events.any { it.id == event.id && it.state == state }

    /** A note was deleted on its own page by the write that made [version], and can still come back. */
    fun sayNoteIsDeleted(version: Int) = say(Said(R.string.note_deleted, version))
}
