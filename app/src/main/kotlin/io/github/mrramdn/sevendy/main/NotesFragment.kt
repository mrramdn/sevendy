package io.github.mrramdn.sevendy.main

import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.RecyclerView
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.Agenda
import io.github.mrramdn.sevendy.core.Note
import io.github.mrramdn.sevendy.core.search
import io.github.mrramdn.sevendy.note.NoteBlockView
import io.github.mrramdn.sevendy.note.NoteRequest
import io.github.mrramdn.sevendy.note.NoteRow
import io.github.mrramdn.sevendy.note.noteRows
import io.github.mrramdn.sevendy.note.stopTyping
import io.github.mrramdn.sevendy.ui.PageAdapter
import io.github.mrramdn.sevendy.ui.PageRow
import io.github.mrramdn.sevendy.ui.Sentence
import io.github.mrramdn.sevendy.ui.showChanging
import io.github.mrramdn.sevendy.ui.submit
import io.github.mrramdn.sevendy.ui.whileSeen
import java.time.LocalDate
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Between two letters of somebody who is still typing there is less. */
private const val TYPING_MS = 600L

/** Says what this place is for, as long as there is no note. */
private data object NoNotes : PageRow {
    override val key: String get() = "no notes"
    override val layout: Int get() = R.layout.note_none
}

/** "Catatan": all notes, the newest day first, or those that have the words in the field above them. */
class NotesFragment : Fragment(R.layout.note_list) {

    private val model: MainViewModel by activityViewModels()

    /** What the page shows, and what was searched for to get that. */
    private data class Found(val search: String, val hasNotes: Boolean, val rows: List<PageRow>)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val field = view.findViewById<View>(R.id.note_search)
        val words = view.findViewById<EditText>(R.id.note_search_words)
        setUpSearch(words, view.findViewById(R.id.note_search_clear))
        val list = view.findViewById<RecyclerView>(R.id.note_rows)
        list.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                if (newState == RecyclerView.SCROLL_STATE_DRAGGING) words.stopTyping()
            }
        })
        val page = PageAdapter { row, rowView -> show(row, rowView, words) }
        list.showChanging(page)
        val found = combine(
            model.agenda.filterNotNull(), model.notes.filterNotNull(), model.search, model.now,
        ) { agenda, notes, search, now ->
            Found(search, notes.isNotEmpty(), rows(agenda, notes, search, now.toLocalDate()))
        }
        // They also go away without a tap here: "Tulis catatan" takes them out.
        viewLifecycleOwner.whileSeen(model.search) {
            if (words.text.toString() != it) {
                words.setText(it)
                words.setSelection(it.length)
            }
        }
        var last = model.search.value
        viewLifecycleOwner.whileSeen(found) {
            field.isVisible = it.hasNotes
            // Other words are another list, and that begins at its beginning.
            if (it.search == last) list.submit(page, it.rows) else page.submitList(it.rows) { list.scrollToPosition(0) }
            last = it.search
        }
        sayWhatIsFound(list, found.filter { it.hasNotes })
    }

    /** To a screen reader, once somebody has stopped typing for a moment. */
    private fun sayWhatIsFound(list: View, found: Flow<Found>) {
        val counts = found.map { it.search to it.rows.count { row -> row is NoteRow } }.distinctUntilChanged()
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                // What is there already when the page comes in sight is no news.
                counts.drop(1).collectLatest { (search, count) ->
                    delay(TYPING_MS)
                    if (search.isNotBlank()) list.announceForAccessibility(resultOf(count))
                }
            }
        }
    }

    private fun resultOf(count: Int): String =
        if (count == 0) getString(R.string.notes_not_found)
        else resources.getQuantityString(R.plurals.notes_found, count, count)

    private fun rows(agenda: Agenda, notes: List<Note>, search: String, today: LocalDate): List<PageRow> = when {
        notes.isEmpty() -> listOf(NoNotes)
        else -> agenda.timetable.noteRows(notes.search(search), today, search = search)
            .ifEmpty { listOf(Sentence(R.string.notes_not_found)) }
    }

    private fun setUpSearch(words: EditText, clear: View) {
        words.doAfterTextChanged {
            model.search(it.toString())
            clear.isVisible = words.length() > 0
        }
        words.setOnEditorActionListener { _, action, _ ->
            if (action == EditorInfo.IME_ACTION_SEARCH) words.stopTyping()
            action == EditorInfo.IME_ACTION_SEARCH
        }
        clear.setOnClickListener { words.text.clear() }
    }

    private fun show(row: PageRow, view: View, words: View) {
        when (row) {
            is NoteRow -> {
                (view as NoteBlockView).show(row)
                view.setOnClickListener {
                    words.stopTyping()
                    (requireActivity() as MainActivity).openNote(NoteRequest(row.note.id))
                }
            }
            is Sentence -> row.showIn(view)
        }
    }
}
