package io.github.mrramdn.sevendy.form

import android.app.Application
import androidx.lifecycle.SavedStateHandle
import io.github.mrramdn.sevendy.core.EventForm
import io.github.mrramdn.sevendy.core.Kind
import io.github.mrramdn.sevendy.core.Mistake
import io.github.mrramdn.sevendy.core.sevendyJson
import io.github.mrramdn.sevendy.ui.AgendaViewModel
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map

// The extras of the intent are in the SavedStateHandle as well, so these have other names than those of FormContract.
private const val TYPED = "typed"
private const val IS_CHECKED = "is_checked"
private const val HAS_EXTRAS = "has_extras"
private const val IS_WEEKLY_CHOSEN = "is_weekly_chosen"
private const val IS_MESSAGE_OPEN = "is_message_open"

/** What the form shows. */
data class ShownForm(
    val form: EventForm,
    /** Empty until "Simpan" was tapped. */
    val mistakes: Set<Mistake>,
    val notes: TimeNotes,
    /** When the app would remind of a task. */
    val reminders: String,
    /** The user asked for what to bring, the link and the note. */
    val hasExtras: Boolean,
    /** Only for a session of a class: from when "Seterusnya" counts. */
    val firstDay: LocalDate?,
    /** Only for something new: until when "Setiap minggu" goes on. */
    val lastDay: LocalDate?,
    val today: LocalDate,
)

/** Keeps what is typed, also when the phone is turned or when the system stops the app for a while. */
class FormViewModel(app: Application, private val saved: SavedStateHandle, val request: FormRequest) :
    AgendaViewModel(app) {

    private val typed = MutableStateFlow(
        saved.get<String>(TYPED)?.let { sevendyJson.decodeFromString(EventForm.serializer(), it) }
            ?: request.typed ?: request.form,
    )
    private val isChecked = saved.getStateFlow(IS_CHECKED, false)
    private val hasExtras = saved.getStateFlow(HAS_EXTRAS, request.typed != null)

    val form: EventForm get() = typed.value
    val isChanged: Boolean get() = form != request.form

    val shown: Flow<ShownForm> = combine(typed, isChecked, hasExtras, agenda, now) { form, checked, more, agenda, now ->
        ShownForm(
            form = form,
            mistakes = if (checked) form.mistakes else emptySet(),
            notes = agenda?.let { form.timeNotes(it, now, request.entryId, request.classId) } ?: TimeNotes(),
            reminders = form.reminders(agenda?.events?.find { it.id == request.entryId }, now),
            hasExtras = more,
            firstDay = form.weekdays.singleOrNull()?.takeIf { request.weekly == Weekly.SESSION }
                ?.let { agenda?.firstDayOf(request.form, it) },
            lastDay = agenda?.takeIf { request.isNew && form.comesBack }?.timetable
                ?.daysFor(form.kind, now.toLocalDate(), form.weekdays)?.lastDay,
            today = now.toLocalDate(),
        )
    }.distinctUntilChanged()

    /** The names in the timetable, to pick one while typing. */
    val courses: Flow<List<String>> = agenda.filterNotNull()
        .map { agenda -> agenda.timetable.classes.filter { it.kind == Kind.CLASS }.map { it.name }.distinct().sorted() }
        .distinctUntilChanged()

    var isMessageOpen: Boolean
        get() = saved[IS_MESSAGE_OPEN] ?: false
        set(value) {
            saved[IS_MESSAGE_OPEN] = value
        }

    fun change(edit: EventForm.() -> EventForm) {
        typed.value = form.edit()
        saved[TYPED] = sevendyJson.encodeToString(EventForm.serializer(), form)
    }

    fun pickKind(kind: Kind) {
        val isUntouched = saved.get<Boolean>(IS_WEEKLY_CHOSEN) != true
        change { withKind(kind, setsWeekly = request.isNew && request.weekly == Weekly.CHOICE && isUntouched) }
    }

    fun pickWeekly(isWeekly: Boolean) {
        saved[IS_WEEKLY_CHOSEN] = true
        change { withWeekly(isWeekly) }
    }

    fun pickStart(start: LocalTime) = change { withStart(start, request.minutes) }

    fun showExtras() {
        saved[HAS_EXTRAS] = true
    }

    /** From now on every field says what is wrong with it. Gives the first mistake from above, or null. */
    fun check(): Mistake? {
        saved[IS_CHECKED] = true
        return form.mistakes.minOrNull()
    }
}
