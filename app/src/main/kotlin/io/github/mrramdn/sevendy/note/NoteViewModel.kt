package io.github.mrramdn.sevendy.note

import android.app.Application
import android.database.SQLException
import android.os.Bundle
import androidx.core.os.bundleOf
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import io.github.mrramdn.sevendy.core.Note
import io.github.mrramdn.sevendy.core.about
import io.github.mrramdn.sevendy.ui.AgendaViewModel
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** So long after the last letter it is saved. */
private const val PAUSE_MS = 1_000L

// In the SavedStateHandle. The extras of the intent are in there as well, so this has another name than those.
private const val KEPT = "kept"
private const val ID = "id"
private const val COURSE = "course"
private const val DATE = "date"
private const val TEXT = "text"

/** What the page shows. */
data class ShownNote(
    val note: Note,
    /** Goes up when the text did not come from the keyboard, so that the field has to take it over. */
    val reading: Int = 0,
    /** It was saved at least once while it was open. */
    val isSaved: Boolean = false,
    /** The last change could not be saved, because the phone has no free space. */
    val hasNoRoom: Boolean = false,
)

/** Why the page can go, or not yet. */
sealed interface Closing {
    /** Everything is saved. [undo] is the version for "Urungkan" when the note was deleted. */
    data class Done(val undo: Int? = null) : Closing

    /** The user has to decide, because the phone has no free space. */
    data object NoRoom : Closing

    /** Somebody deleted the note on another page while this one was below that. */
    data object Gone : Closing
}

/** One note that saves itself. Everything runs on the main thread, and one write waits for the other. */
class NoteViewModel(app: Application, saved: SavedStateHandle, private val request: NoteRequest) :
    AgendaViewModel(app) {

    private val current = MutableStateFlow<ShownNote?>(null)

    /** Null until it was read. */
    val shown: StateFlow<ShownNote?> = current.asStateFlow()

    private val end = MutableStateFlow<Closing?>(null)

    /** Null as long as nobody wants to close the page. */
    val closing: StateFlow<Closing?> = end.asStateFlow()

    /** As it is in the store. Null as long as it is not in there. */
    private var stored: Note? = null

    /** What was typed before a new note was even here. The keyboard is open at once. */
    private var early = ""

    /** Whoever deletes the text letter by letter and leaves gets this back with "Urungkan", and not the last letter. */
    private var longest = ""

    /** From here on nothing is saved any more. */
    private var isClosed = false
    private var pause: Job? = null
    private var leaving: Job? = null
    private val writing = Mutex()

    /** From before Android ended the app. With the text only when that was not saved yet. */
    private val kept: Bundle? = saved.get<Bundle>(KEPT)?.takeIf { it.containsKey(DATE) }

    init {
        saved.setSavedStateProvider(KEPT) { keep() }
    }

    private fun keep(): Bundle {
        val note = current.value?.note ?: return kept ?: Bundle()
        val unsaved = note.text.takeIf { note.isNewsAfter(stored) }
        return bundleOf(ID to note.id, COURSE to note.course, DATE to note.date.toString(), TEXT to unsaved)
    }

    /**
     * Takes the note from the store, each time the page comes in sight: it can have been changed or deleted on another
     * one that lay above this. What is typed here and not saved yet stays.
     */
    fun read() {
        viewModelScope.launch {
            writing.withLock { if (!isClosed) show(sevendy.store.notes()) }
            save()
        }
    }

    private fun show(notes: List<Note>) {
        val open = current.value
        val note = open?.note ?: kept?.toNote() ?: Note(request.id, text = "", request.course, request.date)
        val before = stored
        val hasNews = if (open == null) kept?.getString(TEXT) != null else note.isNewsAfter(before)
        val found = when {
            note.id != 0L -> notes.find { it.id == note.id }
            // Android ended the app while it was being saved, and nobody was left to keep the number.
            hasNews -> notes.find { it.copy(id = 0) == note }
            // A course has one note a day. Another page can have begun it in the meantime.
            note.course.isNotEmpty() && note.course == request.course -> notes.about(note.course, note.date)
            else -> null
        }
        val isUnsaved = hasNews && (note.id != 0L || found == null)
        when {
            // Written on, so it becomes a new one when it is not there any more.
            isUnsaved -> current.value = open ?: ShownNote(note, reading = 1)
            found != null -> if (found != open?.note) current.value = ShownNote(found, (open?.reading ?: 0) + 1)
            note.id != 0L -> {
                isClosed = true
                end.value = Closing.Gone
            }
            open == null -> current.value = ShownNote(note.copy(text = early), reading = 1)
        }
        if (!isUnsaved || found?.id == note.id) stored = found
        if (!isUnsaved || open == null) {
            longest = longer(current.value?.note?.text.orEmpty(), found?.text.orEmpty())
        }
    }

    private fun Bundle.toNote() = Note(
        id = getLong(ID),
        text = getString(TEXT).orEmpty(),
        course = getString(COURSE).orEmpty(),
        date = getString(DATE)?.let { LocalDate.parse(it) } ?: request.date,
    )

    /** A note without a word in it that was never saved is nothing yet. */
    private fun Note.isNewsAfter(before: Note?): Boolean = this != before && (before != null || text.isNotBlank())

    fun type(text: String) {
        val open = current.value
        if (open == null) {
            early = text
            return
        }
        if (text == open.note.text) return
        current.value = open.copy(note = open.note.copy(text = text))
        longest = longer(longest, text)
        pause?.cancel()
        pause = viewModelScope.launch {
            delay(PAUSE_MS)
            save()
        }
    }

    /** Spaces and empty lines are not worth more than a few letters. */
    private fun longer(text: String, other: String): String =
        if (other.isNotBlank() && other.length > text.length) other else text

    fun moveTo(course: String) {
        val open = current.value ?: return
        current.value = open.copy(note = open.note.copy(course = course))
        save()
    }

    /** Also when the page is closed right after this. */
    fun save() {
        sevendy.scope.launch(Dispatchers.Main.immediate) { write() }
    }

    /** Gives false when there is something that could not be saved. */
    private suspend fun write(): Boolean = writing.withLock {
        val open = current.value ?: return true
        val note = open.note
        // Without words the last ones stay in the store, until it is clear that nothing takes their place.
        if (isClosed || note.text.isBlank() || note == stored) {
            current.value = open.copy(hasNoRoom = false)
            return true
        }
        val written = store(note)
        // It can have been written on in the meantime.
        val now = checkNotNull(current.value)
        current.value = if (written == null) {
            now.copy(hasNoRoom = true)
        } else {
            now.copy(note = now.note.copy(id = written.id), isSaved = true, hasNoRoom = false)
        }
        written != null
    }

    /** Null when the phone has no free space. One that was deleted elsewhere comes back, because it was written on. */
    private suspend fun store(note: Note): Note? = try {
        val written = withContext(NonCancellable) {
            sevendy.store.save(note) ?: sevendy.store.save(note.copy(id = 0))
        }
        written.also { stored = it }
    } catch (e: SQLException) {
        null
    }

    /** The user goes back. A note that was left without a word is deleted. */
    fun leave() = close {
        val isEmptied = current.value?.note?.text?.isBlank() == true && stored != null
        if (isEmptied) remove() else if (write()) Closing.Done() else Closing.NoRoom
    }

    /** "Hapus catatan". When that cannot be written the page stays, and says why. */
    fun delete() = close { remove().takeIf { it != Closing.NoRoom } }

    /** "Lanjut menulis" */
    fun stay() {
        end.value = null
    }

    /** "Buang" */
    fun discard() {
        isClosed = true
        end.value = Closing.Done()
    }

    /** Only once, also after two quick taps. When [way] gives null the page stays open. */
    private fun close(way: suspend () -> Closing?) {
        if (leaving?.isActive == true || end.value != null) return
        leaving = viewModelScope.launch { end.value = way() }
    }

    private suspend fun remove(): Closing = writing.withLock {
        pause?.cancel()
        val note = current.value?.note
        // One that was not saved yet can come back as well.
        val row = stored ?: note?.takeIf { it.text.isNotBlank() }?.let { store(it) }
        isClosed = true
        if (note == null || row == null) return Closing.Done()
        val asItWas = note.copy(id = row.id, text = note.text.ifBlank { longest })
        try {
            Closing.Done(undo = withContext(NonCancellable) { sevendy.store.delete(row, asItWas) })
        } catch (e: SQLException) {
            isClosed = false
            current.value = current.value?.copy(hasNoRoom = true)
            Closing.NoRoom
        }
    }
}
