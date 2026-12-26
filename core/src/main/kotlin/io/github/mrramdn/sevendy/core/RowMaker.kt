package io.github.mrramdn.sevendy.core

import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters

/** An entry that is not in the agenda yet has no id of its own. */
internal const val NEW_ENTRY = 0L

/**
 * What the user decided about one item. All of it holds after every other answer, also when the item then turns out to
 * be about another entry or about something new. Of two answers to the same question the last one counts. Only another
 * entry that the user picks ends them, see [pick].
 */
internal data class Answer(
    /** Null when the user did not pick. */
    val entries: Set<Long>? = null,
    /** Null as long as the default is right. */
    val isIncluded: Boolean? = null,
    /** It was changed after "Simpan juga", so it stays an entry of its own next to the one that is there. */
    val isRepeat: Boolean = false,
    /** The entry that was in the row at the last of the answers below. */
    val about: Long = NEW_ENTRY,
    val day: LocalDate? = null,
    /** The last [day] that was given while the row was something new. Only that one tells which entry it is. */
    val dayOfNew: LocalDate? = null,
    val hour: LocalTime? = null,
    /** "Belum tahu". */
    val isHourUnknown: Boolean = false,
    /** What came back from the form, from the first time to the last. */
    val typed: List<Typed> = emptyList(),
    /** Null as long as what the message says is right. */
    val isForGood: Boolean? = null,
    /** The day of the week, only when it was changed in the form. Otherwise it still is the one of the message. */
    val weekday: DayOfWeek? = null,
) {
    /** "Simpan juga", or none of the entries in the agenda. */
    val wantsNewEntry: Boolean get() = isIncluded == true || entries?.isEmpty() == true

    val isTyped: Boolean get() = typed.isNotEmpty()

    /**
     * The class that was found before anything was typed, so all of that is about this one. Null when there is none. In
     * something new a wrong weekday can lead to a class for a moment.
     */
    val classInForm: Long? get() = typed.firstOrNull()?.let { classIdOf(it.entry) }

    /** Null when no other one was picked in the form. */
    val color: Int? get() = typed.lastOrNull { it.form.color != it.opened.color }?.form?.color

    /**
     * What helps to find the item in the agenda. An answer about an entry that was found changes that one, and does not
     * make it another one.
     */
    val asNew: Answer get() = copy(day = dayOfNew, weekday = null, typed = typed.filter { it.entry == NEW_ENTRY })

    /**
     * The entries [ids] were picked. The same one again, or another session of the same class, is no other entry. That
     * can be the one [inRow] now, or the one that the answers were about.
     */
    fun pick(ids: Set<Long>, inRow: Long): Answer {
        val isSame = ids.ifEmpty { setOf(NEW_ENTRY) }.any { it == inRow || it == about }
        val isSameClass = classIdOf(about).let { it != null && it in ids.map(::classIdOf) }
        if (!isSame && !isSameClass) return Answer(entries = ids)
        val same = copy(entries = ids, isIncluded = null, isRepeat = false)
        // The day was for that one session. A weekday that was typed without one is about all of them.
        return if (isSame) same else same.copy(day = null, dayOfNew = null, weekday = weekday.takeIf { day == null })
    }

    fun onDay(day: LocalDate, weekday: DayOfWeek?, isNew: Boolean): Answer =
        copy(day = day, dayOfNew = if (isNew) day else dayOfNew, weekday = weekday)

    /** The day that was given, or else the one [said] in the message. A weekday is the first one from there on. */
    fun dayFor(said: LocalDate): LocalDate {
        val from = day ?: said
        return if (weekday == null) from else from.with(TemporalAdjusters.nextOrSame(weekday))
    }

    /** [draft] with the day and the hour that were picked. */
    fun settle(draft: Draft): Draft {
        val dated = day?.let { draft.withDate(it) } ?: draft
        val timed = hour?.let { dated.withStart(it) } ?: dated
        // The row keeps showing both hours, and otherStart is only there while TIME is in check.
        return seen(if (dated.otherStart == null) timed else timed.copy(check = dated.check))
    }

    /** Nothing is left to look at after the user had the entry in the form. */
    fun seen(draft: Draft): Draft = if (isTyped) draft.copy(check = emptySet()) else draft

    /**
     * [event] with everything that was changed in the form, except for the day. [isWeekly]: it comes back every week.
     * It can have been made an exam for one time, and that is never weekly.
     */
    fun correct(event: Event, isWeekly: Boolean = false): Event {
        if (!isTyped) return event
        val form = typed.fold(event.toForm()) { now, typed -> typed.onto(now) }
        val kind = if (isWeekly && !form.canBeWeekly) event.kind else form.kind
        return form.copy(kind = kind).toEvent(event) ?: event
    }

    /** [event] on [date], with everything that was changed in the form. */
    fun applyTo(event: Event, date: LocalDate = dayFor(event.date)): Event =
        correct(event).copy(date = date, movedFrom = event.movedFrom.takeIf { it != date }, state = event.state)
}

/**
 * What came back from the form of a row with this [entry], and what that form [opened] with. Only what was changed in
 * it counts.
 */
internal data class Typed(val entry: Long, val opened: EventForm, val form: EventForm) {

    /** [now] with those changes. Its day stays, because an answer about the day stands on its own. */
    fun onto(now: EventForm): EventForm {
        fun EventForm.onThatDay() = copy(date = now.date, isWeekly = false, weekdays = emptySet())
        val after = form.onThatDay().onto(now, opened.onThatDay())
        // The form of a deadline shows no end, so the one from before goes along with the start.
        val isEndHidden = form.isDeadline && opened.end == null && form.end == null
        if (!isEndHidden || now.start == null || after.start == null) return after
        return after.copy(end = now.end?.plus(Duration.between(now.start, after.start)))
    }
}

/** Works out the row of one item, on what the rows before it made of the agenda. */
internal class RowMaker(
    private val item: Int,
    private val said: Draft,
    private val message: String,
    private val sentOn: LocalDate,
    private val now: LocalDateTime,
    private val plan: Plan,
    /** The entries that it can be about. */
    private val agenda: List<Event>,
    /** The same ones as they will be, see [Plan.later]. */
    private val later: List<Event>,
    /** The entries that got their news from this message before, when it was read and saved already. */
    private val isRead: Set<Long>,
    /** What this item became when the same note was searched before. Null for a message. */
    private val fromNote: Event?,
    private val answer: Answer,
    /** Null when it is about one day only. */
    private val weekly: WeeklyWords?,
    /** When a new class is held, unless it begins after that. */
    private val term: Term,
) {
    private val isIncluded = answer.isIncluded ?: true
    private val timetable = plan.timetable

    fun row(): Row = if (said.action == Action.NEW) newClassRow(said) ?: newRow(said) else changeRow()

    /** For a CHANGE or a CANCEL: first the entry it is about, then what happens to that. */
    private fun changeRow(): Row {
        val isCancel = said.action == Action.CANCEL
        // What was picked and then deleted elsewhere is not replaced by the next best one.
        val picked = answer.entries?.let { ids -> agenda.filter { it.id in ids } }
        val match = if (picked == null) find() else null
        val found = picked ?: when (match) {
            is Match.One -> listOf(match.event)
            is Match.Several -> match.events
            else -> emptyList()
        }
        // The same news twice must not move an entry twice. This comes after matching, because without an entry that
        // knows it already the next best one would look like the right one.
        val left = found.filterNot {
            it.id in isRead || picked == null && isSettled(it, isSure = match !is Match.Several)
        }
        val read = found.filter { it.id in isRead }
        return when {
            found.isEmpty() && isCancel -> Row.NotThere(item, said)
            found.isEmpty() ->
                said.asNew(sentOn).let { newClassRow(it) ?: newRow(it, wasNotFound = !answer.isRepeat) }
            left.isEmpty() -> knownRow(said, found)
            // Asking which of the others is meant would only offer the wrong ones.
            picked == null && read.isNotEmpty() -> knownRow(said, read)
            match is Match.Several -> Row.WhichEntry(item, said, isIncluded, left)
            isCancel -> cancelRow(left)
            else -> classRow(left.first()) ?: moveRow(left.first())
        }
    }

    /** True when nothing is left to say about [event]. [isSure]: this row is about it. */
    private fun isSettled(event: Event, isSure: Boolean): Boolean = when {
        // "Diganti Kamis, jadi besok batal", or the same in a message that comes late: the class has left that day, and
        // is held on the other one.
        weekly == null && said.action == Action.CANCEL && EventMatcher.hasLeft(event, said, sentOn) -> true
        // Another row says everything about it already.
        else -> plan.hasNews(event) && !isSure
    }

    private fun find(): Match {
        // When it is read once more, a class that it moved is perhaps not the next one any more.
        val again = if (said.oldDate.isEmpty) agenda.filter { it.id in isRead && !it.isOver(now) } else emptyList()
        val match = find(again).takeIf { it != Match.None } ?: find(agenda)
        // What the message names is as it is now, or else as it will be: "Mulai sekarang Rabu. Rabu ini di Lab 2".
        return if (match is Match.One) match else find(later).takeIf { it is Match.One } ?: match
    }

    private fun find(events: List<Event>): Match {
        // For good it is about what comes, so a session that is over is not meant.
        val isAhead = weekly?.isSaid == true
        val possible = events.filterNot { it.classId != null && (isAhead && it.isOver(now) || hasItsDay(it)) }
        val match = EventMatcher.find(said, possible, sentOn, now)
        return if (match is Match.One) orOfItsNewWeek(match, possible) else match
    }

    /**
     * "Minggu depan basdat hari Kamis" can be about the class of that week, and not about the one of tomorrow, which
     * would be held in the same week then. Only the user knows.
     */
    private fun orOfItsNewWeek(match: Match.One, events: List<Event>): Match {
        val isNewDay = weekly == null && said.oldDate.isEmpty && said.bareWeekday == null
        if (match.event.classId == null || !isNewDay) return match
        val others = events.filter { it.classId == match.event.classId && it != match.event }.filter { session ->
            when (val day = said.date) {
                is DateAnswer.Known -> session.date.monday() == day.date.monday()
                // The day is asked as well, so only when it is one of those days.
                is DateAnswer.Ask -> session.date in day.options
                null -> false
            }
        }
        return if (others.isEmpty()) match else Match.Several((others + match.event).sortedBy { it.date })
    }

    /** "Minggu ini Kamis, minggu depan Jumat" is about two sessions, and the first one has its new day already. */
    private fun hasItsDay(session: Event): Boolean = plan.hasNewDay(session) && said.date != null &&
        said.oldDate.isEmpty && EventMatcher.newDate(session, said, sentOn) != DateAnswer.Known(session.date)

    /** Null when the message does not make it a weekly class, or a change does not say which day of the week. */
    private fun newClassRow(news: Draft): Row? {
        if (weekly == null) return null
        val weekday = answer.weekday ?: weekly.weekday ?: answer.dayOfNew?.dayOfWeek
            // "Besok rapat" that was made weekly in the form.
            ?: (news.date as? DateAnswer.Known)?.date?.dayOfWeek.takeIf { answer.asNew.isTyped }
        if (weekday == null) {
            // "Mulai 11 Januari" is no answer to that, although it is a day.
            val ask = DateAnswer.Ask(Why.NOT_SAID, emptyList())
            val isLine = weekly.isSaid && said.action == Action.NEW
            return if (isLine) Row.WhichDay(item, said, isIncluded, event = null, ask, isWeekly = true) else null
        }
        val picked = answer.day
        val start = weekly.start(weekday, sentOn)
        val from = when {
            // The message is about one day, and the user knows better which one.
            !weekly.isSaid && picked != null -> picked
            start is DateAnswer.Ask ->
                picked ?: return Row.WhichDay(item, said, isIncluded, null, start, isWeekly = true)
            start is DateAnswer.Known -> start.date
            else -> sentOn
        }
        val draft = answer.settle(news)
        val read = checkNotNull(draft.withDate(from).toEvent(message))
        val session = answer.correct(read, isWeekly = true)
        val days = if (session.kind == Kind.CLASS) term else timetable.daysFor(session.kind, from)
        // "Mulai minggu depan" is more exact than the term.
        val firstDay = if (from == sentOn) days.firstDay else from
        val firstSession = firstDay.with(TemporalAdjusters.nextOrSame(weekday))
        if (!answer.wantsNewEntry) {
            val line = draft.copy(start = answer.asNew.correct(read).start)
            val saved = savedClass(line, firstSession, firstDay)
            if (saved != null) return classRow(saved) ?: knownRow(said, listOf(saved))
            val old = savedSession(line, agenda, firstSession)
            // A list with the old hour above "mulai sekarang jam 10" is no second class.
            if (old?.movedBy(line, old.date, message)?.saysTheSameAs(old) == true) return knownRow(said, listOf(old))
        }
        val lastDay = if (firstSession > days.lastDay) Term.from(firstDay).lastDay else days.lastDay
        val new = WeeklyClass(name = session.title, weekday = weekday, firstDay = firstDay, lastDay = lastDay)
            .with(session.copy(date = firstSession))
            .copy(color = answer.color, origin = message)
        // Without an hour it has no place in the week and no reminder.
        val checked = if (new.start == null) draft.copy(check = draft.check + Field.TIME) else draft
        return Row.NewClass(item, answer.seen(checked), isIncluded, new)
    }

    /** A session of the class that [draft] repeats. */
    private fun savedClass(draft: Draft, firstSession: LocalDate, firstDay: LocalDate): Event? {
        val held = timetable.classes.filter { it.lastDay >= firstDay }
            .map { it.sessionOn(maxOf(firstDay, it.firstDay).with(TemporalAdjusters.nextOrSame(it.weekday))) }
        // Another weekday in the form is a change of the class that was there, and does not make it another one.
        return held.find { it.classId == answer.classInForm }
            ?: savedSession(draft, later, firstSession)
            // There may be no session on that day: in a break, or before the class begins.
            ?: held.find { it.date.dayOfWeek == firstSession.dayOfWeek && savedSession(draft, held, it.date) == it }
    }

    private fun savedSession(draft: Draft, events: List<Event>, day: LocalDate): Event? =
        EventMatcher.saved(draft.copy(date = DateAnswer.Known(day)), events.filter { it.classId != null })

    /** The class of [event] with the news, for good. Null when it is about one day, or [event] is no class. */
    private fun classRow(event: Event): Row? {
        val held = event.classId?.let { timetable.classOn(it, event.date) }
        if (weekly == null || held == null) return null
        if (event.id in isRead) return knownRow(said, listOf(event))
        val start = startFor(event)
        if (held.start == null && asksForHour(start)) return Row.WhichHour(item, said, isIncluded, start)
        val draft = settle(start)

        val day = newDay(start, plan.startFor(held, draft, event.date).weekday, draft)
        // "Rabu" can be the one before or after the class. For every week that makes no difference.
        if (answer.weekday == null && day is DateAnswer.Ask && day.options.distinctBy { it.dayOfWeek }.size != 1) {
            return Row.WhichDay(item, draft, isIncluded, start, day)
        }
        val saidDay = answer.weekday ?: when (day) {
            is DateAnswer.Known -> day.date.dayOfWeek
            is DateAnswer.Ask -> day.options.first().dayOfWeek
        }
        val named = when (val first = if (weekly.isSaid) weekly.start(saidDay, sentOn) else null) {
            is DateAnswer.Ask -> answer.day ?: return Row.WhichDay(item, draft, isIncluded, start, first)
            is DateAnswer.Known -> first.date
            null -> null
        }
        val from = named ?: maxOf(sentOn, event.classDay ?: sentOn)

        // The class may have changed for good before, and then it is another one from that day on.
        val next = timetable.classFrom(held.id, from) ?: held
        // "Mulai 25 Januari jadi Selasa" can take it back to the weekday that it has until then.
        val isSaidDay = saidDay != held.weekday || weekly.isSaid && weekly.weekday != null || answer.weekday != null
        val weekday = if (isSaidDay) saidDay else next.weekday
        val firstDay = firstDay(next, weekday, from, isNamed = named != null)
        // On another weekday it can be held for the first time when a later change of the class counts already.
        val before = timetable.classFrom(held.id, firstDay.with(TemporalAdjusters.nextOrSame(weekday))) ?: next
        val session = plan.startFor(before, draft, from).sessionOn(from)
        val moved = answer.correct(session.movedBy(draft, from, message), isWeekly = true)
        val after = before.with(moved).copy(
            weekday = weekday,
            message = message,
            color = answer.color ?: before.color,
            firstDay = firstDay,
            lastDay = lastDay(before, moved.kind, from),
        )
        if (after.copy(message = before.message, firstDay = before.firstDay) == before) {
            // "Diundur seminggu" can only be about one of its sessions.
            val isWeeks = draft.shiftDays != 0 && draft.shiftDays % 7 == 0
            return if (isWeeks && !answer.isTyped) null else knownRow(said, listOf(event))
        }
        val checked = draft.copy(check = draft.check + doubtful(draft, before, after))
        return Row.ClassChanged(item, answer.seen(checked), isIncluded, before, after)
    }

    /** A day of the week on which the class of [event] is from now on. It is on [weekday] now. */
    private fun newDay(event: Event, weekday: DayOfWeek, draft: Draft): DateAnswer {
        val usual = event.date.with(TemporalAdjusters.nextOrSame(weekday))
        val picked = answer.day
        return when {
            weekly?.isSaid == true -> {
                val named = weekly.weekday?.let { usual.with(TemporalAdjusters.nextOrSame(it)) }
                DateAnswer.Known(named ?: usual.plusDays(draft.shiftDays.toLong()))
            }
            picked != null -> DateAnswer.Known(picked)
            draft.date == null && draft.shiftDays == 0 -> DateAnswer.Known(usual)
            else -> EventMatcher.newDate(event, draft, sentOn)
        }
    }

    /** The first day of the class as it is from now on. [isNamed]: the message says that it begins on [from]. */
    private fun firstDay(before: WeeklyClass, weekday: DayOfWeek, from: LocalDate, isNamed: Boolean): LocalDate {
        val first = maxOf(from, before.firstDay)
        // "Mulai 1 April jadi Rabu" does not mean the Wednesday before it.
        val isLater = isNamed && from.monday().with(TemporalAdjusters.nextOrSame(weekday)) < from
        if (weekday == before.weekday || isLater) return first
        return maxOf(timetable.firstDayOf(before, weekday, first), sentOn)
    }

    /** Until when the class goes on when the form makes it one of this [kind]. */
    private fun lastDay(before: WeeklyClass, kind: Kind, from: LocalDate): LocalDate =
        Agenda(timetable = timetable).withKind(before, kind, from).classes
            .find { it.id == before.id && it.firstDay == before.firstDay }?.lastDay ?: before.lastDay

    /** What the user has to look at in a class that changes for good. */
    private fun doubtful(draft: Draft, before: WeeklyClass, after: WeeklyClass): Set<Field> = setOfNotNull(
        // Without an hour it has no reminder either.
        Field.TIME.takeIf { after.start == null && draft.timeWords.isNotEmpty() },
        Field.TIME.takeIf { draft.mayRepeat(before.message) },
        Field.DATE.takeIf { before.message.isNotEmpty() && weekly?.weekday == null && draft.shiftDays != 0 },
    )

    private fun cancelRow(events: List<Event>): Row {
        // "Minggu depan libur" is no day, so the class of that week is off wherever it goes.
        val isWholeWeek = !said.oldDate.isEmpty && !DateResolver.isDay(said.oldDate)
        val changed = events.flatMap { withLaterOnes(it) }.distinct().mapNotNull { event ->
            // Otherwise it is off on the day that it has now, also when its class goes to another one.
            val later = plan.asItWillBe(event).takeIf { isWholeWeek || it.date == event.date } ?: event
            Changed(event, later.cancelledBy(said, message)).takeUnless { it.after.saysTheSameAs(later) }
        }
        if (changed.isEmpty()) return knownRow(said, events)
        val isForGood = weekly != null && events.all { it.classId != null }
        return Row.Cancelled(item, said, isIncluded, changed, isForGood)
    }

    /** A weekly class that is cancelled for good is off on every day that is left. */
    private fun withLaterOnes(event: Event): List<Event> {
        if (weekly == null || event.classId == null) return listOf(event)
        // "Mulai tanggal 20" is more exact than the session that was found.
        val start = weekly.start(event.date.dayOfWeek, sentOn) as? DateAnswer.Known
        val first = start?.date ?: event.date
        return agenda.filter { it.classId == event.classId && it.date >= first }
    }

    private fun startFor(event: Event): Event =
        plan.startFor(event, said, isNamed = EventMatcher.namesDay(event, said, sentOn))

    private fun moveRow(event: Event): Row {
        val start = startFor(event)
        if (asksForHour(start)) return Row.WhichHour(item, said, isIncluded, start)
        val settled = settle(start)
        val isAgain = event.classId != null && !answer.isTyped && settled.mayRepeat(event.message)
        val draft = if (isAgain) settled.copy(check = settled.check + Field.TIME) else settled

        val picked = answer.day?.let { DateAnswer.Known(it) }
        val day = when (val found = picked ?: EventMatcher.newDate(start, draft, sentOn)) {
            is DateAnswer.Ask -> return Row.WhichDay(item, draft, isIncluded, start, found)
            is DateAnswer.Known -> answer.dayFor(found.date)
        }
        // The hour and the room were announced for the other day. On its own day a class is as every week again.
        val usual = if (day == event.classDay && day != event.date) timetable.sessionOf(event) else null
        val moved = (usual ?: start).movedBy(draft, day, message)
        // "Mundur sejam" can go past midnight, but not away from a day that the user chose.
        val isChosen = answer.day != null || answer.weekday != null
        val after = answer.applyTo(moved, if (isChosen) day else moved.date)
        // Next to "mulai sekarang jam 10" it is news that next week's class stays at 8.
        val isAsNow = after.saysTheSameAs(event) && plan.asItWillBe(event).saysTheSameAs(event)
        return if (isAsNow) knownRow(draft, listOf(event)) else Row.Moved(item, draft, isIncluded, event, after)
    }

    private fun asksForHour(event: Event): Boolean =
        event.needsHour(said) && answer.hour == null && !answer.isHourUnknown && answer.correct(event).start == null

    private fun settle(event: Event): Draft {
        val settled = answer.settle(said)
        // "Belum tahu" keeps the news in words: "ba'da Isya diundur 1 jam".
        val words = "${event.timeWords} ${said.quotes.time}".trim()
        return if (event.needsHour(settled)) settled.copy(timeWords = words) else settled
    }

    /**
     * "Mundur 30 menit" often comes from two groups in other words. True when a class has the hour it has because of
     * [earlier], so this can be the same half hour.
     */
    private fun Draft.mayRepeat(earlier: String): Boolean =
        earlier.isNotEmpty() && shiftMinutes != 0 && start == null

    /** For a NEW item, and for a CHANGE that is an entry of its own. */
    private fun newRow(news: Draft, wasNotFound: Boolean = false): Row {
        val draft = answer.settle(news)
        if (fromNote != null && !answer.wantsNewEntry) return knownRow(draft, listOf(fromNote))
        val ask = draft.date as? DateAnswer.Ask
        if (ask != null) return Row.WhichDay(item, draft, isIncluded, event = null, ask)
        val event = answer.applyTo(checkNotNull(draft.toEvent(message)))
        val repeat = if (answer.wantsNewEntry) null else repeatRow(news, draft)
        if (repeat != null) return repeat
        val isOver = event.isOver(now)
        return Row.New(item, draft, answer.isIncluded ?: !isOver, event, isOver, wasNotFound)
    }

    /** The row of the entry in the agenda that [news] repeats, or null when there is none. */
    private fun repeatRow(news: Draft, draft: Draft): Row? {
        val new = answer.asNew.settle(news)
        val event = new.toEvent(message)?.let { answer.asNew.applyTo(it) } ?: return null
        // With the hour that was typed in the form, it is another entry than the one at the hour of the message.
        val named = new.copy(start = event.start)
        val saved = EventMatcher.saved(named, agenda) ?: EventMatcher.saved(named, later) ?: return null
        // It was moved away from this day since, so the announcement has nothing to add.
        if (saved.date != event.date) return Row.Known(item, draft, listOf(saved))
        // "1. Basis Data 08.00 (batal)" can be read as a class and as its cancellation.
        val isOff = saved.state == State.CANCELLED && plan.hasNews(saved)
        if (saved.id in isRead || isOff) return knownRow(draft, listOf(saved))
        val will = plan.asItWillBe(saved)
        // The message names the day, and maybe the hour as well.
        val hours = if (named.start == null) will else saved
        val here = will.copy(date = saved.date, start = hours.start, end = hours.end, timeWords = hours.timeWords)
        val after = answer.applyTo(here.completedBy(draft, message))
        if (after.saysTheSameAs(will)) return knownRow(draft, listOf(saved))
        return Row.Completed(item, answer.seen(draft), isIncluded, saved, after)
    }

    /** The message changes nothing about [events]. What the user changed in the form still counts. */
    private fun knownRow(draft: Draft, events: List<Event>): Row {
        // For good it was typed for the class, and not for this session of it.
        val edited = events.filter { answer.isTyped && (weekly == null || it.classId == null) }
            .map { Changed(it, answer.applyTo(plan.asItWillBe(it))) }
            .find { !it.after.saysTheSameAs(plan.asItWillBe(it.before)) }
        return when {
            edited != null ->
                Row.Completed(item, answer.seen(draft), isIncluded, edited.before, edited.after)
            // "Simpan juga"
            answer.isIncluded == true && draft.action == Action.CHANGE -> newRow(said.asNew(sentOn))
            else -> Row.Known(item, draft, events.map { plan.asItWillBe(it) })
        }
    }
}
