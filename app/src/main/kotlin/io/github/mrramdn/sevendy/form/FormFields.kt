package io.github.mrramdn.sevendy.form

import android.graphics.Rect
import android.text.InputType
import android.view.View
import android.widget.ArrayAdapter
import android.widget.TextView
import androidx.annotation.IdRes
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.chip.ChipGroup
import com.google.android.material.textfield.MaterialAutoCompleteTextView
import com.google.android.material.textfield.TextInputLayout
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.EventForm
import io.github.mrramdn.sevendy.core.Kind
import io.github.mrramdn.sevendy.core.Mistake
import io.github.mrramdn.sevendy.core.Wording
import io.github.mrramdn.sevendy.remind.ReminderStatus
import io.github.mrramdn.sevendy.ui.ChoiceGroup
import io.github.mrramdn.sevendy.ui.OptionRow
import io.github.mrramdn.sevendy.ui.PriorityGroup

private val KINDS = mapOf(
    R.id.form_kind_event to Kind.OTHER,
    R.id.form_kind_class to Kind.CLASS,
    R.id.form_kind_exam to Kind.EXAM,
    R.id.form_kind_deadline to Kind.DEADLINE,
)

/** The fields of the form: shows what is in it, and passes on what is typed and tapped. */
class FormFields(private val screen: View, private val model: FormViewModel, pickers: FormPickers) {

    private val request = model.request
    private val opened = request.form

    private val session: ChoiceGroup = find(R.id.form_session)
    private val sessionNote: TextView = find(R.id.form_session_note)
    private val kinds: ChipGroup = find(R.id.form_kinds)
    private val title: TextInputLayout = find(R.id.form_title)
    private val course: TextInputLayout = find(R.id.form_course)
    private val date: PickField = find(R.id.form_date)
    private val weekdaysLabel: TextView = find(R.id.form_weekdays_label)
    private val weekdays: WeekdayPicker = find(R.id.form_weekdays)
    private val weekdaysMistake: TextView = find(R.id.form_weekdays_mistake)
    private val start: PickField = find(R.id.form_start)
    private val end: PickField = find(R.id.form_end)
    private val timeNotes: TextView = find(R.id.form_time_notes)
    private val priorityLabel: TextView = find(R.id.form_priority_label)
    private val priority: PriorityGroup = find(R.id.form_priority)
    private val reminders: TextView = find(R.id.form_reminders)
    private val place: TextInputLayout = find(R.id.form_place)
    private val colorsLabel: TextView = find(R.id.form_colors_label)
    private val colors: ColorPicker = find(R.id.form_colors)
    private val weekly: OptionRow = find(R.id.form_weekly)
    private val more: TextView = find(R.id.form_more)
    private val bring: TextInputLayout = find(R.id.form_bring)
    private val link: TextInputLayout = find(R.id.form_link)
    private val note: TextInputLayout = find(R.id.form_note)

    private fun <T : View> find(@IdRes id: Int): T = screen.findViewById(id)

    init {
        val form = model.form
        title.setUp(form.title) { copy(title = it) }
        course.setUp(form.course) { copy(course = it) }
        place.setUp(form.place) { copy(place = it) }
        bring.setUp(form.bring) { copy(bring = it) }
        link.setUp(form.link) { copy(link = it) }
        note.setUp(form.note) { copy(note = it) }
        // Not the listener of the group: that one also hears what the app itself chooses.
        for ((id, kind) in KINDS) find<View>(id).setOnClickListener { model.pickKind(kind) }
        date.onPick { pickers.pickDate() }
        start.onPick { pickers.pickStart() }
        end.onPick { pickers.pickEnd() }
        weekdays.onChange = { model.change { copy(weekdays = it) } }
        colors.onChoose = { model.change { copy(color = it) } }
        weekly.setOnClickListener { model.pickWeekly(!model.form.isWeekly) }
        more.setOnClickListener { model.showExtras() }
    }

    /** Puts [words] in it only now: later the user types here, and nothing may write over that. */
    private fun TextInputLayout.setUp(words: String, edit: EventForm.(String) -> EventForm) {
        val input = checkNotNull(editText)
        // The keyboard keeps its button to go on, but a long text goes on in the next line instead of out of sight.
        input.setHorizontallyScrolling(false)
        input.maxLines = Int.MAX_VALUE
        makeRoomForLabel()
        input.setText(words)
        input.doAfterTextChanged { model.change { edit(it.toString()) } }
    }

    fun suggest(courses: List<String>) {
        val input = course.editText as MaterialAutoCompleteTextView
        input.setAdapter(ArrayAdapter(input.context, R.layout.form_suggestion, courses))
    }

    fun show(shown: ShownForm) {
        val form = shown.form
        showKind(form)
        showWeekly(shown)
        showSession(shown)
        showNames(form)
        showDay(shown)
        showTime(form, shown.notes)
        showPriority(shown)
        showColors(form)
        showExtras(shown.hasExtras)
        showMistakes(form, shown.mistakes)
    }

    private fun showKind(form: EventForm) {
        val isAlwaysWeekly = request.weekly == Weekly.ALWAYS
        kinds.isVisible = !(isAlwaysWeekly && opened.kind == Kind.CLASS)
        kinds.check(KINDS.entries.first { it.value == form.kind.asPicked }.key)
        // These come once, and this is something of every week.
        find<View>(R.id.form_kind_exam).isVisible = !isAlwaysWeekly
        find<View>(R.id.form_kind_deadline).isVisible = !isAlwaysWeekly
    }

    private fun showWeekly(shown: ShownForm) {
        weekly.isVisible = request.weekly == Weekly.CHOICE && shown.form.canBeWeekly
        weekly.isOn = shown.form.isWeekly
        weekly.showNote(shown.lastDay?.let { text(R.string.form_until, Wording.fullDate(it)) })
    }

    private fun showSession(shown: ShownForm) {
        val form = shown.form
        session.isVisible = request.weekly == Weekly.SESSION && form.canBeWeekly
        sessionNote.isVisible = session.isVisible
        if (!session.isVisible) return
        val choices = listOf(R.string.only_this_time, R.string.from_now_on).map { text(it) }
        session.show(choices, chosen = if (form.isWeekly) 1 else 0) { model.pickWeekly(it == 1) }
        sessionNote.showChanged(
            if (form.isWeekly) {
                shown.firstDay?.let { text(R.string.form_counts_from, Wording.date(it, shown.today)) }.orEmpty()
            } else {
                val others = if (opened.kind == Kind.CLASS) R.string.form_other_classes else R.string.form_other_days
                opened.weekdays.firstOrNull()?.let { text(others, Wording.day(it)) }.orEmpty()
            },
        )
    }

    private fun showNames(form: EventForm) {
        val isCourse = form.isWeeklyClass
        title.hint = text(if (isCourse) R.string.form_course else R.string.form_title)
        title.placeholderText = text(form.exampleOfTitle())
        val capitals = if (isCourse) InputType.TYPE_TEXT_FLAG_CAP_WORDS else InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        val inputType = InputType.TYPE_CLASS_TEXT or capitals
        title.editText?.let { if (it.inputType != inputType) it.inputType = inputType }
        course.isVisible = !form.comesBack && form.kind.asPicked != Kind.OTHER
    }

    /** Its title is the name of a course, and it has a colour. */
    private val EventForm.isWeeklyClass: Boolean get() = comesBack && kind == Kind.CLASS

    private fun EventForm.exampleOfTitle(): Int = when (kind) {
        Kind.CLASS -> if (comesBack) R.string.form_example_course else R.string.form_example_class
        Kind.EXAM -> R.string.form_example_exam
        Kind.DEADLINE -> R.string.form_example_deadline
        Kind.MEETING, Kind.OTHER -> if (comesBack) R.string.form_example_weekly else R.string.form_example_event
    }

    private fun showDay(shown: ShownForm) {
        val form = shown.form
        date.isVisible = !form.comesBack
        date.show(form.date?.let { Wording.date(it, shown.today) }.orEmpty())
        weekdaysLabel.isVisible = form.comesBack
        weekdaysLabel.setText(if (request.isNew) R.string.form_weekdays else R.string.form_weekday)
        weekdays.isVisible = form.comesBack
        weekdays.show(form.weekdays, isMultiple = request.isNew)
    }

    private fun showTime(form: EventForm, notes: TimeNotes) {
        start.hint = text(if (form.isDeadline) R.string.form_deadline else R.string.form_start)
        start.placeholderText = text(if (form.comesBack) R.string.pick_hour else R.string.form_optional)
        val canBeEmpty = !form.comesBack && (form.start != null || form.timeWords.isNotEmpty())
        start.show(
            words = form.start?.let { Wording.time(it) } ?: form.timeWords,
            onClear = if (canBeEmpty) ({ model.change { copy(start = null, timeWords = "") } }) else null,
        )
        end.isVisible = !form.isDeadline
        end.show(
            words = form.end?.let { Wording.time(it) }.orEmpty(),
            onClear = if (form.end != null) ({ model.change { copy(end = null) } }) else null,
        )
        val clash = notes.clash
        val hour = clash?.event?.start?.let { Wording.time(it) }
        val clashText = if (clash?.isSure == true) R.string.form_clash else R.string.form_clash_unsure
        val lines = listOfNotNull(
            if (notes.endsNextDay) text(R.string.form_ends_next_day) else null,
            if (notes.isOver) text(R.string.form_is_over) else null,
            clash?.let { text(clashText, it.event.title, hour) },
        )
        timeNotes.showChanged(lines.joinToString("\n"))
    }

    private fun showPriority(shown: ShownForm) {
        val form = shown.form
        priorityLabel.isVisible = form.isDeadline
        priority.isVisible = form.isDeadline
        priority.show(form.priority) { model.change { copy(priority = it) } }
        // What the choice does. No hours while the phone keeps notifications back, because nothing may come then.
        val isSilent = shown.reminders.isEmpty() || ReminderStatus.of(screen.context)?.isOff == true
        reminders.showChanged(if (isSilent) "" else text(R.string.form_reminders, shown.reminders))
    }

    private fun showColors(form: EventForm) {
        val hasColor = form.isWeeklyClass
        colorsLabel.isVisible = hasColor
        colorsLabel.setText(if (form.color == null) R.string.form_color_automatic else R.string.form_color)
        colors.isVisible = hasColor
        colors.show(form.color)
    }

    /** What is filled in when the form opens is in sight at once. */
    private fun showExtras(isAsked: Boolean) {
        bring.isVisible = isAsked || opened.bring.isNotBlank()
        link.isVisible = isAsked || opened.link.isNotBlank()
        note.isVisible = isAsked || opened.note.isNotBlank()
        more.isVisible = !(bring.isVisible && link.isVisible && note.isVisible)
    }

    private fun showMistakes(form: EventForm, mistakes: Set<Mistake>) {
        val noTitle = if (form.isWeeklyClass) R.string.form_no_course else R.string.form_no_title
        fun wordsFor(mistake: Mistake, words: Int) = if (mistake in mistakes) text(words) else null
        title.showMistake(wordsFor(Mistake.NO_TITLE, noTitle))
        date.showMistake(wordsFor(Mistake.NO_DATE, R.string.form_no_date))
        weekdaysMistake.isVisible = Mistake.NO_WEEKDAY in mistakes
        start.showMistake(wordsFor(Mistake.NO_START, R.string.form_no_start))
        link.showMistake(wordsFor(Mistake.NOT_A_LINK, R.string.form_not_a_link))
    }

    /** Brings the field with [mistake] into sight, with the cursor in it. */
    fun goTo(mistake: Mistake) {
        val (field, target) = when (mistake) {
            Mistake.NO_TITLE -> title to title.editText
            Mistake.NO_DATE -> date to date.editText
            Mistake.NO_WEEKDAY -> weekdaysLabel to weekdays.first
            Mistake.NO_START -> start to start.editText
            Mistake.NOT_A_LINK -> link to link.editText
        }
        // The words about the mistake are only in their place after the next layout.
        field.post {
            target?.takeFocus()
            field.requestRectangleOnScreen(Rect(0, 0, field.width, field.height))
        }
    }

    /** While the phone is used by touch only a field to type in takes the focus by itself. */
    private fun View.takeFocus() {
        val isPicker = !isFocusableInTouchMode
        if (isPicker) isFocusableInTouchMode = true
        requestFocus()
        if (isPicker) isFocusableInTouchMode = false
    }

    /** Set only when it changes, because a screen reader says it each time. */
    private fun TextView.showChanged(words: String) {
        isVisible = words.isNotEmpty()
        if (text.toString() != words) text = words
    }

    private fun text(id: Int, vararg parts: Any?): String = screen.context.getString(id, *parts)
}
