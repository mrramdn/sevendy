package io.github.mrramdn.sevendy.details

import android.content.Intent
import android.graphics.Outline
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.os.bundleOf
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnLayout
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.fragment.app.FragmentManager
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.SevendyApp
import io.github.mrramdn.sevendy.core.ATTENDED
import io.github.mrramdn.sevendy.core.Agenda
import io.github.mrramdn.sevendy.core.Changes
import io.github.mrramdn.sevendy.core.Event
import io.github.mrramdn.sevendy.core.Look
import io.github.mrramdn.sevendy.core.MISSED
import io.github.mrramdn.sevendy.core.Marked
import io.github.mrramdn.sevendy.core.Quotes
import io.github.mrramdn.sevendy.core.SourceText
import io.github.mrramdn.sevendy.core.State
import io.github.mrramdn.sevendy.core.classId
import io.github.mrramdn.sevendy.core.onto
import io.github.mrramdn.sevendy.course.CourseContract
import io.github.mrramdn.sevendy.form.FormContract
import io.github.mrramdn.sevendy.form.FormEnd
import io.github.mrramdn.sevendy.form.FormRequest
import io.github.mrramdn.sevendy.form.FormResult
import io.github.mrramdn.sevendy.form.Weekly
import io.github.mrramdn.sevendy.form.changeWords
import io.github.mrramdn.sevendy.form.deleteWords
import io.github.mrramdn.sevendy.note.NoteContract
import io.github.mrramdn.sevendy.ui.BottomSheet
import io.github.mrramdn.sevendy.ui.ChoiceGroup
import io.github.mrramdn.sevendy.ui.MarkedWords
import io.github.mrramdn.sevendy.ui.MessageView
import io.github.mrramdn.sevendy.ui.PriorityGroup
import io.github.mrramdn.sevendy.ui.ScreenOpener
import io.github.mrramdn.sevendy.ui.after
import io.github.mrramdn.sevendy.ui.hasLargeText
import io.github.mrramdn.sevendy.ui.lineAtBottom
import io.github.mrramdn.sevendy.ui.whileSeen
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map

private const val EVENT_ID = "event_id"
private const val HAS_COURSE = "has_course"

/** "Rincian": everything there is to know about one entry, and what to do with it. */
class DetailsSheet : BottomSheet(R.layout.details_sheet) {

    private val model: EntryViewModel get() = (requireActivity() as ShowsEntries).model
    private val eventId: Long get() = requireArguments().getLong(EVENT_ID)

    private val screens = ScreenOpener(this, ::requireView, above = R.id.details_buttons)
    private val form = registerForActivityResult(FormContract()) { if (it != null) save(it) }
    // The line with "Urungkan" stands below the sheet, so that has to go.
    private val course = registerForActivityResult(CourseContract()) {
        if (it != null) {
            model.say(it)
            dismiss()
        }
    }
    private val note = registerForActivityResult(NoteContract()) {
        if (it != null) {
            model.sayNoteIsDeleted(it)
            dismiss()
        }
    }

    /** What is shown now. */
    private var shown: Details? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        view.clipToSheet()
        view.keepBelowStatusBar()
        view.findViewById<View>(R.id.details_close).setOnClickListener { dismiss() }
        view.findViewById<View>(R.id.details_change).setOnClickListener {
            screens.open { formForIt()?.let { request -> form.launch(request) } }
        }
        viewLifecycleOwner.whileSeen(details()) { if (it == null) dismiss() else show(view, it) }
    }

    /** Null as soon as the entry is gone. */
    private fun details(): Flow<Details?> {
        val sevendy = requireActivity().application as SevendyApp
        val read = model.agenda.filterNotNull().map { it to sevendy.store.history(eventId) }
        return combine(read, model.notes.filterNotNull(), model.now) { (agenda, history), notes, now ->
            val rules = sevendy.choices.rules(agenda.timetable)
            agenda.entry()?.let { agenda.detailsOf(it, history, now, rules, sevendy.choices.campus, notes) }
        }.distinctUntilChanged()
    }

    private fun Agenda.entry(): Event? = events.find { it.id == eventId }

    /** The coloured head goes up when somebody scrolls, and must not stick out at the round corners then. */
    private fun View.clipToSheet() {
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                val corner = resources.getDimensionPixelSize(R.dimen.details_corner)
                outline.setRoundRect(0, 0, view.width, view.height + corner, corner.toFloat())
            }
        }
        clipToOutline = true
    }

    /** Otherwise the white of the sheet would stand above the coloured head when there is much to show. */
    private fun View.keepBelowStatusBar() = ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
        val top = insets.getInsets(WindowInsetsCompat.Type.systemBars()).top
        // The window of the app itself, because this one has no size yet.
        requireActivity().window.decorView.doOnLayout {
            (dialog as? BottomSheetDialog)?.behavior?.maxHeight = it.height - top
            requestLayout()
        }
        insets
    }

    private fun show(view: View, details: Details) {
        shown = details
        ViewCompat.setAccessibilityPaneTitle(view, details.event.title)
        view.findViewById<DetailsHead>(R.id.details_head).show(details)
        showChoices(view, details)
        val rows: LinearLayout = view.findViewById(R.id.details_rows)
        val hasCourse = requireArguments().getBoolean(HAS_COURSE)
        rows.show(details.rows(requireContext(), hasCourse)) { screens.open { open(it) } }
        // The head of a cancelled entry has no colour, so there it is a line that ends it.
        val lines = LinearLayout.SHOW_DIVIDER_MIDDLE
        rows.showDividers = if (details.look == Look.OFF) lines or LinearLayout.SHOW_DIVIDER_BEGINNING else lines
        showMessages(view.findViewById(R.id.details_messages), details)
        showAction(view, details.action)
    }

    /** What is saved at the tap. The sheet stays open, so that it can be seen and changed again. */
    private fun showChoices(view: View, details: Details) {
        view.findViewById<View>(R.id.details_presence_part).isVisible = details.canBeMissed
        view.findViewById<View>(R.id.details_priority_part).isVisible = details.hasPriority
        val isMissed = details.event.state == State.MISSED
        view.findViewById<ChoiceGroup>(R.id.details_presence).show(listOf(ATTENDED, MISSED), if (isMissed) 1 else 0) {
            choose(if (it == 1) Agenda::missing else Agenda::reopening)
        }
        view.findViewById<PriorityGroup>(R.id.details_priority).show(details.event.priority) { priority ->
            choose { agenda, event -> agenda.prioritizing(event, priority) }
        }
    }

    /** Nothing is said about it, because the choice itself shows that it was made. */
    private fun choose(change: (Agenda, Event) -> Changes) = after(model.saveEntry(eventId, null, change)) { problem ->
        val view = view
        val details = shown
        if (problem == null || view == null || details == null) return@after
        // The tap has moved the choice already.
        show(view, details)
        view.lineAtBottom(problem, above = view.findViewById(R.id.details_buttons)).show()
    }

    private fun open(target: Target) = when (target) {
        is Target.Address -> startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target.address)))
        is Target.OneNote -> note.launch(target.request)
        is Target.OneCourse -> course.launch(target.classId)
    }

    /** The announcement it came from, and below that the ones that were changed by it. */
    private fun showMessages(list: LinearLayout, details: Details) {
        val event = details.event
        list.removeAllViews()
        if (event.message.isNotEmpty()) {
            list.addMessage(getString(R.string.details_message), event.message, event.quotes, details.color)
        }
        details.earlier.forEachIndexed { index, change ->
            val name = if (index == 0) getString(R.string.details_earlier) else ""
            list.addMessage(name, change.message, change.quotes, details.color)
        }
    }

    private fun LinearLayout.addMessage(name: String, message: String, quotes: Quotes, color: Int?) {
        val tray = layoutInflater.inflate(R.layout.details_message, this, false)
        tray.findViewById<TextView>(R.id.details_message_name).apply {
            text = name
            isVisible = name.isNotEmpty()
        }
        val marks = SourceText.marks(message, listOf(Marked(quotes))).map { MarkedWords(it.range, color, it.isSure) }
        tray.findViewById<MessageView>(R.id.details_message_text).show(message, marks)
        addView(tray)
    }

    private fun showAction(view: View, action: DetailsAction?) {
        val button: MaterialButton = view.findViewById(R.id.details_action)
        button.isVisible = action != null
        if (action == null) return
        button.setText(action.label)
        button.setOnClickListener {
            // Once is enough: another tap before the sheet is gone would find an entry that has changed.
            button.setOnClickListener(null)
            model.saveEntry(eventId, action.said) { agenda, event -> action.change(agenda, event) }
            dismiss()
        }
        if (requireContext().hasLargeText) return
        // These words are so long that the button next to it has to give way.
        val share = if (action == DetailsAction.RESTORE) 0.42f else 1f
        view.findViewById<View>(R.id.details_change).updateLayoutParams<LinearLayout.LayoutParams> { weight = share }
    }

    /** Null when the entry is gone. */
    private fun formForIt(): FormRequest? {
        val agenda = model.agenda.value ?: return null
        val event = agenda.entry() ?: return null
        val isSession = agenda.classOf(event) != null
        return FormRequest(
            form = agenda.formFor(event),
            title = event.kind.changeWords,
            weekly = if (isSession) Weekly.SESSION else Weekly.NEVER,
            isNew = false,
            entryId = event.id,
            classId = event.classId ?: 0,
            delete = if (isSession) null else event.kind.deleteWords,
        )
    }

    /** Looks the entry up again, because the app can have been closed behind the form. */
    private fun save(result: FormResult) {
        val isDeleted = result.end == FormEnd.DELETE
        val saving = model.saveEntry(eventId, if (isDeleted) R.string.deleted else R.string.saved) { agenda, event ->
            if (isDeleted) {
                agenda.deleting(event)
            } else {
                agenda.changing(event, result.form.onto(agenda.formFor(event), result.opened))
            }
        }
        after(saving) { problem ->
            val request = if (problem == null || isDeleted) null else formForIt()
            // The sheet stays below the form, because it saves what comes back from it.
            if (request == null) dismiss() else form.launch(request.again(result, getString(checkNotNull(problem))))
        }
    }

    companion object {
        const val TAG = "details"

        /** Without [hasCourse] it has no row that leads to the course, for the page of that course itself. */
        fun open(manager: FragmentManager, eventId: Long, hasCourse: Boolean = true) {
            // It can still be open for another entry when a notification is tapped.
            (manager.findFragmentByTag(TAG) as? DetailsSheet)?.dismiss()
            val sheet = DetailsSheet()
            sheet.arguments = bundleOf(EVENT_ID to eventId, HAS_COURSE to hasCourse)
            sheet.show(manager, TAG)
        }
    }
}
