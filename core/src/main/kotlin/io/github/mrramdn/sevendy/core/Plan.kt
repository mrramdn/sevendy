package io.github.mrramdn.sevendy.core

import java.time.LocalDate

/** "Mundur 30 menit", which says nothing without the hour that it had. */
private val Draft.shiftsHour: Boolean get() = shiftMinutes != 0 && start == null

/** Gives a day or an hour that does not depend on the one from before. */
private val Draft.setsTime: Boolean get() = shiftDays == 0 && !shiftsHour && (date != null || start != null)

/** With the class of [row] for good. A lecture ends with the term, so every part of the class becomes one at once. */
internal fun Timetable.with(row: Row.ClassChanged): Timetable =
    Agenda(timetable = this).withKind(row.before, row.after.kind, row.after.firstDay).changedTo(row.after)

/**
 * The agenda while the rows of a message are worked out, one after the other. A message is about the agenda as its
 * reader has it, so that is where the entry of a row is looked up. What the row says is then put on that entry
 * [asItWillBe]. Every entry keeps the id that it has in the agenda, also when its class goes to another day.
 */
internal data class Plan(
    /** With what the rows so far say about single entries, but not with what they change for good. */
    val entries: List<Event>,
    /** As it is now. */
    private val saved: Timetable,
    /** With what the rows so far change for good. */
    val timetable: Timetable = saved,
    /** Without what only shifts a class. */
    private val unshifted: Timetable = saved,
    /** By the id of each entry that one of the rows so far is about: the one from which a shift counts. */
    private val origins: Map<Long, Event> = emptyMap(),
    /** The ids of those that went to another day. */
    private val moved: Set<Long> = emptySet(),
) {
    /** The entries that one of the rows so far is about. */
    val news: List<Event> get() = entries.filter { hasNews(it) }

    /** The entries as they will be, and the sessions that are not in the agenda yet. */
    val later: List<Event> by lazy {
        if (timetable == saved) return@lazy entries
        val along = entries.mapNotNull { if (hasNews(it)) it else saved.goingAlong(it, timetable) }
        val there = along.map { saved.numberedIn(timetable, it).id }.toSet()
        along + timetable.agenda(emptyList()).filterNot { it.id in there }
    }

    /** True when one of the rows so far is about [event]. */
    fun hasNews(event: Event): Boolean = event.id in origins

    /** True when one of them put it on another day. */
    fun hasNewDay(event: Event): Boolean = event.id in moved

    /** [event] with what this message changes for good. What a row says about [event] itself stays. */
    fun asItWillBe(event: Event): Event =
        if (hasNews(event)) event else saved.goingAlong(event, timetable) ?: event

    /**
     * What the news in [draft] is put on: [event] as it will be. But "besok" is the day that it has now, so it stays
     * there when that [isNamed]. And a shift counts from before the other shifts in this message: "besok mundur 30
     * menit, seterusnya juga" is not an hour in all.
     */
    fun startFor(event: Event, draft: Draft, isNamed: Boolean): Event {
        val later = asItWillBe(event)
        val unshifted = withoutShifts(event)
        val day = if (isNamed) event else if (draft.shiftDays != 0) unshifted else later
        val hours = if (draft.shiftsHour) unshifted else later
        return later.copy(date = day.date, start = hours.start, end = hours.end, timeWords = hours.timeWords)
    }

    /** The same for a class: [weekly] with the weekday and the hours from which a shift counts. */
    fun startFor(weekly: WeeklyClass, draft: Draft, day: LocalDate): WeeklyClass {
        val unshifted = unshifted.classOn(weekly.id, day) ?: weekly
        val hours = if (draft.shiftsHour) unshifted else weekly
        val weekday = if (draft.shiftDays != 0) unshifted.weekday else weekly.weekday
        return weekly.copy(weekday = weekday, start = hours.start, end = hours.end, timeWords = hours.timeWords)
    }

    private fun withoutShifts(event: Event): Event =
        origins[event.id] ?: saved.goingAlong(event, unshifted) ?: event

    /** What the rows after [row] go on with. */
    fun after(row: Row): Plan {
        if (!row.isIncluded) return this
        val setsTime = row.draft.setsTime
        if (row is Row.ClassChanged) {
            return copy(timetable = timetable.with(row), unshifted = if (setsTime) unshifted.with(row) else unshifted)
        }
        val news = row.news()
        val changed = news.associate { it.before.id to it.after }
        val new = news.map { it.after }.filter { event -> entries.none { it.id == event.id } }
        val from = news.associate { it.before.id to if (setsTime) it.after else withoutShifts(it.before) }
        return copy(
            entries = entries.map { changed[it.id] ?: it } + new,
            origins = origins + from,
            moved = moved + news.filter { it.before.date != it.after.date }.map { it.before.id },
        )
    }
}
