package io.github.mrramdn.sevendy.main

import android.app.Application
import androidx.lifecycle.SavedStateHandle
import io.github.mrramdn.sevendy.core.Agenda
import io.github.mrramdn.sevendy.core.about
import io.github.mrramdn.sevendy.core.courseNameOf
import io.github.mrramdn.sevendy.core.lectureToNote
import io.github.mrramdn.sevendy.core.monday
import io.github.mrramdn.sevendy.details.EntryViewModel
import io.github.mrramdn.sevendy.note.NoteRequest
import io.github.mrramdn.sevendy.remind.ReminderStatus
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map

/** What the main screen looks at. [day] is the one that is picked in the month, and the week is the week of it. */
data class Shown(
    val agenda: Agenda,
    val place: Place,
    val range: Range,
    val day: LocalDate,
    val today: LocalDate,
    /** False as long as there is nothing at all. Then there is only one thing to do: bring something in. */
    val hasBegun: Boolean = true,
) {
    /** The Monday of the week to begin with. */
    val firstWeek: LocalDate = agenda.firstWeek(today)

    /** The day that decides which week is shown. */
    val weekDay: LocalDate get() = if (day == today) maxOf(today, firstWeek) else day
}

class MainViewModel(app: Application, private val saved: SavedStateHandle) : EntryViewModel(app) {

    private val place: StateFlow<Place> = saved.getStateFlow("place", Place.HOME)
    private val range: StateFlow<Range> = saved.getStateFlow("range", Range.DAYS)

    /** Null for today. An app that is still there tomorrow would show yesterday otherwise. */
    private val day: StateFlow<LocalDate?> = saved.getStateFlow("day", null)

    /** What is searched for in the notes. Empty when all of them are shown. */
    val search: StateFlow<String> = saved.getStateFlow("search", "")

    private val hasNotes: Flow<Boolean> = notes.filterNotNull().map { it.isNotEmpty() }

    val shown: Flow<Shown> = combine(
        agenda.filterNotNull(), hasNotes, combine(place, range, ::Pair), day, now,
    ) { agenda, hasNotes, (place, range), day, now ->
        val today = now.toLocalDate()
        Shown(agenda, place, range, day ?: today, today, hasBegun = !agenda.isEmpty || hasNotes)
    }.distinctUntilChanged()

    private val home = MutableStateFlow(HomeState())
    val homeState: StateFlow<HomeState> = home.asStateFlow()

    /**
     * What can be another thing each time the screen is back: the user can turn reminders on or off in the settings of
     * the phone, or has opened a course, or put a widget on the home screen. One kind of reminder that is off is only
     * told in the settings.
     */
    fun lookAtPhone() {
        val areOff = ReminderStatus.of(sevendy) == ReminderStatus.NOTIFICATIONS_OFF
        home.value = home.value.copy(
            areRemindersOff = areOff && !sevendy.choices.wantsNoReminders,
            knowsCourses = sevendy.choices.knowsCourses,
            offersWidgets = !sevendy.choices.knowsWidgets && sevendy.widgets.areMissing(),
        )
    }

    fun leaveRemindersOff() {
        sevendy.choices.wantsNoReminders = true
        lookAtPhone()
    }

    fun openLater() {
        home.value = home.value.copy(isLaterOpen = true)
    }

    fun goTo(place: Place) {
        saved["place"] = place
    }

    fun search(words: String) {
        saved["search"] = words
    }

    fun show(range: Range) {
        saved["range"] = range
    }

    private val today: LocalDate get() = sevendy.now().toLocalDate()

    fun goTo(day: LocalDate) {
        saved["day"] = day.takeIf { it != today }
    }

    fun goToToday() = goTo(today)

    /**
     * To the week of [day]. The one to begin with is saved as today when it is the coming one, so that the month stays
     * at today, and the week is still the right one tomorrow. A week that is over then begins on Monday, because today
     * would lead to the coming one.
     */
    fun goToWeekOf(day: LocalDate) {
        val first = agenda.value?.firstWeek(today) ?: today.monday()
        when {
            first <= today -> goTo(day)
            day.monday() == first -> goToToday()
            else -> goTo(if (day == today) day.monday() else day)
        }
    }

    /** One week or month back or ahead. */
    fun move(steps: Long) {
        val shown = Shown(agenda.value ?: Agenda(), place.value, range.value, day.value ?: today, today)
        when (shown.range) {
            Range.WEEK -> goToWeekOf(shown.weekDay.plusWeeks(steps))
            else -> goTo(shown.range.move(shown.day, steps, today))
        }
    }

    /** For a new note: the class that goes on or has just ended. None when that has its note already. */
    fun newNote(): NoteRequest {
        val now = sevendy.now()
        val ofNoCourse = NoteRequest(date = now.toLocalDate())
        val lecture = agenda.value?.lectureToNote(now) ?: return ofNoCourse
        val course = agenda.value?.courseNameOf(lecture).orEmpty()
        val hasNote = notes.value.orEmpty().about(course, lecture.date) != null
        return if (hasNote) ofNoCourse else NoteRequest(course = course, date = lecture.date)
    }
}
