package io.github.mrramdn.sevendy.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit

/** An announcement about a deadline that has just passed can still extend it. */
private const val DAYS_BACK = 3L

/** "Kelas Selasa diganti Jumat ini" can come at the end of the week in which that class did not take place. */
private const val DAYS_BACK_FOR_CLASS = 6L

/** How many days of weekly classes "Pilih jadwal lain" shows. */
private const val DAYS_AHEAD = 14L

/** So many weekly classes in one message are a whole timetable, and not something that was forgotten. */
private const val WHOLE_TIMETABLE = 3

/**
 * One message on its way into the agenda, with everything the user decided about it so far. It writes nothing. Every
 * decision gives a new sheet whose rows are worked out from the start, so nothing is left over from an earlier choice.
 */
class MessageSheet private constructor(
    private val clean: CleanText,
    val items: List<FoundItem>,
    /** Everything in the agenda, and the timetable as it is saved. */
    private val savedAgenda: List<Event>,
    private val savedTimetable: Timetable,
    private val now: LocalDateTime,
    private val chosenDay: LocalDate?,
    private val chosenTerm: Term?,
    /** Whether the classes in this message are those of a new term. Null as long as the user did not say so. */
    val isNewTerm: Boolean?,
    private val answers: Map<Int, Answer>,
) {
    /**
     * [agenda] is every entry there is, also those that are done, cancelled or past, with the sessions of [timetable].
     */
    constructor(
        message: CleanText,
        items: List<FoundItem>,
        agenda: List<Event>,
        now: LocalDateTime,
        timetable: Timetable = Timetable(),
    ) : this(
        message, items.map { it.withDaysInPlace() }, agenda, timetable, now,
        chosenDay = null, chosenTerm = null, isNewTerm = null, answers = emptyMap(),
    )

    val message: String = clean.text

    /** The messages for which a header does not settle from which day "besok" counts. */
    private val open: List<ChatMessage?> =
        items.filter { it.countsFromSending }.map { clean.messageOf(it) }.filter { isOpen(it) }

    /** The first of the days in the headers of [open]. */
    private val dayInHeader: LocalDate? = open.firstNotNullOfOrNull { it?.sentOn }

    /**
     * The day "besok" counts from in a message without a header, or with one from the night: today or the day in that
     * header, or what the user chose.
     */
    val sendingDay: LocalDate = chosenDay ?: dayInHeader ?: now.toLocalDate()

    /** The two days to choose from first: today or the day in the header, and the day before. */
    val likelyDays: List<LocalDate> = (dayInHeader ?: now.toLocalDate()).let { listOf(it, it.minusDays(1)) }

    /** True when that day matters for one of the items, so the sheet has to show it. */
    val showsSendingDay: Boolean = open.isNotEmpty()

    /** True when a header does tell the day, but "besok" may still count from the day before. */
    val isFromNight: Boolean = open.any { it?.isFromNight == true }

    /** True when it has to be chosen first: at night, unless the rows are the same for both of the [likelyDays]. */
    val needsSendingDay: Boolean by lazy {
        val isNight = isFromNight || open.isNotEmpty() && now.toLocalTime() < END_OF_NIGHT
        // As long as nobody chose, these rows count from the first of the two days.
        chosenDay == null && isNight && countFrom(likelyDays.last()).rows != rows
    }

    /** The term that goes on, or else a new one of which only the first day is a guess. */
    private val foundTerm: Term = savedTimetable.termFrom(sendingDay, weekdays())

    /** When the new lectures are held, unless they begin after that. */
    private val usualTerm: Term =
        chosenTerm ?: foundTerm.copy(firstDay = maxOf(foundTerm.firstDay, sendingDay))

    /**
     * From when they are saved. A single class that is announced begins now, but a whole timetable was already that of
     * the weeks before.
     */
    private val firstDay: LocalDate =
        if (chosenTerm == null && weekdays().size >= WHOLE_TIMETABLE) foundTerm.firstDay else usualTerm.firstDay

    /** What the message is compared with. The lectures of the term before a new one have no sessions in it any more. */
    private val timetable: Timetable =
        if (isNewTerm == true) savedTimetable.until(usualTerm.firstDay) else savedTimetable
    private val agenda: List<Event> =
        if (isNewTerm == true) savedAgenda.filterNot { it.isLectureFrom(usualTerm.firstDay) } else savedAgenda

    private val worked: Worked = workOut()

    /** One row for each item, in the order of the message. */
    val rows: List<Row> = finished(worked)

    /** The entries that got news from this message before. */
    private val knownBefore: Set<Long> = savedAgenda.filter { it.knows(message) }.map { it.id }.toSet()

    /**
     * True when what happened in the agenda since [earlier] makes no difference. The rows alone do not tell: a class
     * that changes for good takes its changed sessions along.
     */
    fun isStill(earlier: MessageSheet): Boolean = rows == earlier.rows && knownBefore == earlier.knownBefore &&
        isReady == earlier.isReady && (!isReady || changes() == earlier.changes())

    /** When the new lectures of this message are held. */
    val term: Term = rows.filter { it.isNewLecture }.map { (it as Row.NewClass).new }
        .filter { it.lastDay > usualTerm.lastDay }
        .let { later ->
            if (later.isEmpty()) {
                Term(firstDay, usualTerm.lastDay)
            } else {
                Term(later.minOf { it.firstDay }, later.maxOf { it.lastDay })
            }
        }

    /** True when the [term] only begins today because nobody said when. */
    val isTermGuessed: Boolean = chosenTerm == null && foundTerm != savedTimetable.term &&
        rows.any { it is Row.NewClass && it.isNewLecture && it.new.firstDay == firstDay }

    /** False when nothing in this message has to do with the [term]. */
    val showsTerm: Boolean get() = !needsTerm && rows.any { it.isNewLecture && it.isIncluded }

    /**
     * True when these can be the classes of a new term while those of the old one still go on. Only the user knows, and
     * says it with [inNewTerm] or [inThisTerm].
     */
    val needsTerm: Boolean = isNewTerm == null && isPerhapsNewTerm()

    /** The last day of the lectures that are in the timetable now. In a new term that is the day before it begins. */
    val lastDayOfOldClasses: LocalDate? = timetable.term?.lastDay

    /** False while something waits for an answer. */
    val isReady: Boolean get() = !needsSendingDay && !needsTerm && rows.none { it is Row.Question && it.isIncluded }

    private fun isPerhapsNewTerm(): Boolean {
        val old = savedTimetable.term ?: return false
        if (!old.isSettled(sendingDay) || sendingDay > old.lastDay) return false
        val lectures = rows.filter { items[it.item].weekly && it.draft.action == Action.NEW }
            .filter { it.draft.kind == Kind.CLASS && (it.isIncluded || it is Row.Known) }
        // With a new room for one of them it is still the timetable of this term.
        val isMostlyNew = lectures.count { it is Row.NewClass && it.new.firstDay <= old.lastDay } * 2 > lectures.size
        return lectures.size >= WHOLE_TIMETABLE && isMostlyNew
    }

    private val Row.isNewLecture: Boolean get() = this is Row.NewClass && new.isLecture

    private fun Event.isLectureFrom(day: LocalDate): Boolean =
        kind == Kind.CLASS && classDay.let { it != null && it >= day }

    /** The days of the lectures in this message, without those that begin on a day of their own. */
    private fun weekdays(): List<DayOfWeek> = items.mapIndexedNotNull { item, found ->
        val answer = answerTo(item)
        val form = answer.typed.lastOrNull()?.form
        val isLecture = (answer.isForGood ?: found.weekly) && (form?.kind ?: found.kind) == Kind.CLASS
        val beginsNow = found.date.copy(weekday = SaidWeekday.NONE).isEmpty
        val said = if (beginsNow) found.date.weekday.toDayOfWeek() else null
        if (isLecture) answer.weekday ?: said ?: form?.weekdays?.firstOrNull() else null
    }

    /** The rows by their item, in the order in which they build on each other, and what they make of the agenda. */
    private class Worked(val rows: Map<Int, Row>, val plan: Plan)

    /**
     * What changes a class for good goes before everything else, the earliest week first: a later change and what the
     * message says about one session start from that. Something NEW goes last, so that it is recognised when it repeats
     * a change.
     */
    private fun workOut(): Worked {
        val (good, once) = items.indices.sortedBy { items[it].action == Action.NEW }.partition { isForGood(it) }
        val weeks = weeksForGood(workOut(good).rows)
        return workOut(good.sortedBy { weeks.getValue(it) } + once)
    }

    /** The week from which each of these [rows] counts, by its item. A class is held once in a week. */
    private fun weeksForGood(rows: Map<Int, Row>): Map<Int, LocalDate> {
        var last = LocalDate.MIN
        return rows.mapValues { (_, row) ->
            when (row) {
                is Row.ClassChanged -> row.after.firstDay.monday().also { last = it }
                // When the class is like this already, it can be because of the change before it.
                is Row.Known -> last
                else -> LocalDate.MAX
            }
        }
    }

    private fun workOut(order: List<Int>): Worked {
        var plan = Plan(agenda, timetable)
        val rows = mutableMapOf<Int, Row>()
        for (item in order) {
            val row = rowFor(item, plan)
            rows[item] = row
            plan = plan.after(row)
        }
        return Worked(rows, plan)
    }

    /** The rows in the order of the message, with what only shows when all of them are there. */
    private fun finished(worked: Worked): List<Row> {
        val rows = items.indices.map { withClash(worked.rows.getValue(it), worked.plan.later, worked.rows.values) }
        var table = timetable
        return rows.map { row ->
            if (row !is Row.NewClass) return@map row
            val beginsNow = row.new.isLecture && row.new.firstDay == usualTerm.firstDay
            val new = if (beginsNow) row.new.copy(firstDay = firstDay) else row.new
            table += new
            row.copy(new = new.copy(color = table.classes.last().color))
        }
    }

    /** The row of one item, after the ones that made this [plan]. */
    private fun rowFor(item: Int, plan: Plan): Row {
        val sentOn = sentOn(item)
        val draft = draftOf(items[item], message, sentOn)
        val readClasses = timetable.classes.filter {
            it.message.isNotEmpty() && it.message == message || clean.hasSaid(draft.quotes, it.message, it.savedAt)
        }.map { it.id }
        val read = agenda.filter {
            it.knows(message) || it.classId in readClasses || clean.hasSaid(draft.quotes, it.message, it.savedAt)
        }
        // It can have another name or day by now, because the user knew better.
        val fromNote = read.find { clean.writtenOn != null && it.quotes == draft.quotes }
        val answer = answerTo(item)
        // A cancellation has its day in the old date.
        val said = if (draft.action == Action.CANCEL) items[item].oldDate else items[item].date
        val weekly = if (isForGood(item)) WeeklyWords(said, isSaid = items[item].weekly) else null
        val entries = recent(plan.entries, sentOn)
        val later = recent(plan.later, sentOn)
        return RowMaker(
            item, draft, message, sentOn, now, plan, entries, later, read.map { it.id }.toSet(), fromNote, answer,
            weekly, usualTerm,
        ).row()
    }

    private fun isForGood(item: Int): Boolean {
        // An exam or a deadline comes once, whatever the message says.
        val comesOnce = items[item].kind == Kind.EXAM || items[item].kind == Kind.DEADLINE
        return answerTo(item).isForGood ?: (items[item].weekly && !comesOnce)
    }

    private fun isOpen(message: ChatMessage?): Boolean = message?.sentOn == null || message.isFromNight

    /** Whether the day of [item] is only a guess until the sending day is chosen. */
    fun isDayOpen(item: Int): Boolean =
        needsSendingDay && items[item].countsFromSending && isOpen(clean.messageOf(items[item]))

    private fun sentOn(item: Int): LocalDate {
        val message = clean.messageOf(items[item])
        val day = message?.sentOn ?: return sendingDay
        // The day before for the first one is the day before for one from another night too.
        val chosen = if (isOpen(message)) dayInHeader?.until(sendingDay, ChronoUnit.DAYS) else null
        return day.plusDays(chosen ?: 0)
    }

    private fun recent(events: List<Event>, sentOn: LocalDate): List<Event> = events.filterNot {
        val days = if (it.classId == null) DAYS_BACK else DAYS_BACK_FOR_CLASS
        it.isOver(sentOn.minusDays(days).atStartOfDay())
    }

    /** [current] is the agenda as saving would leave it, without the new entries of this message. */
    private fun withClash(row: Row, current: List<Event>, rows: Collection<Row>): Row {
        val added = rows.filterIsInstance<Row.New>().filter { it.isIncluded && it.item != row.item }.map { it.event }
        fun clash(event: Event): Clash? {
            // What a later row changes about the same entry shows there.
            val isLastWord = current.all { it.id != event.id || it == event }
            return if (isLastWord) event.clashIn(current.filter { it.id != event.id } + added) else null
        }
        // The first week tells enough. What stands in its way in a later one shows there.
        fun firstOf(weekly: WeeklyClass) = Timetable(listOf(weekly)).agenda(emptyList()).firstOrNull()
        return when (row) {
            is Row.New -> row.copy(clash = clash(row.event))
            is Row.Moved -> row.copy(clash = clash(row.after))
            is Row.Completed -> row.copy(clash = clash(row.after))
            is Row.NewClass -> row.copy(clash = firstOf(row.new)?.let { clash(it) })
            is Row.ClassChanged -> {
                val others = current.filter { it.classId != row.after.id } + added
                row.copy(clash = firstOf(row.after)?.clashIn(others))
            }
            else -> row
        }
    }

    /** The weekly classes as saving would leave them. */
    val timetableAfter: Timetable by lazy {
        // In the order in which they build on each other.
        val chosen = worked.rows.keys.map { rows[it] }.filter { it.isIncluded }
        // Without a new lecture there is no new term either.
        val before = if (chosen.any { it.isNewLecture }) timetable else savedTimetable
        val changed = chosen.filterIsInstance<Row.ClassChanged>().fold(before) { table, row -> table.with(row) }
        rows.filterIsInstance<Row.NewClass>().filter { it.isIncluded }.fold(changed) { table, row -> table + row.new }
    }

    /** What the save button does. Fails while something waits for an answer. */
    fun changes(): Changes {
        check(isReady) { "Something still waits for an answer" }
        val after = timetableAfter
        // A row about one session began with its class as it will be, so what it shows is what is saved.
        val news = worked.plan.news.map { savedTimetable.numberedIn(after, it) }.map { event ->
            Changed(savedAgenda.find { it.id == event.id } ?: checkNotNull(after.sessionOf(event)), event)
        }
        val shown = news.map { it.after.id }.toSet()
        val names = rows.filterIsInstance<Row.ClassChanged>().filter { it.isIncluded && it.before.isLecture }
            .map { Renamed(it.before.name, it.after.name) }
        val timetableChanges = Agenda(savedAgenda, savedTimetable).changesTo(after, names)
        val courses = timetableChanges.changed.filter { it.before.classId == null }
            .associate { it.before.id to it.after.course }
        return timetableChanges.copy(
            added = rows.filterIsInstance<Row.New>().filter { it.isIncluded }.map { it.event },
            changed = news.map { (before, event) ->
                val renamed = courses[event.id].takeIf { event.course == before.course }
                Changed(before, if (renamed == null) event else event.copy(course = renamed))
            } + timetableChanges.changed.filter { it.before.id !in shown },
            // What the message says about one session holds, also when its class goes to another day.
            removed = timetableChanges.removed.filter { it.id !in shown },
        )
    }

    /** The words of the message to mark, with a dashed line under what the user has to settle or look at. */
    fun marks(): List<Mark> = SourceText.marks(message, rows.map { marked(it) })

    private fun marked(row: Row): Marked {
        if (!row.isIncluded) return Marked(Quotes())
        val day = if (row is Row.WhichDay) setOf(Field.DATE) else emptySet()
        val picked = if (answerTo(row.item).hour == null) emptySet() else setOf(Field.TIME)
        return Marked(row.draft.quotes, row.draft.check + day - picked)
    }

    /** For "Pilih jadwal lain": every entry that a change or a cancellation could be about, in date order. */
    fun choices(item: Int): List<Event> = recent(agenda, sentOn(item))
        .filterNot { it.knows(message) }
        // A whole term of classes is no list to choose from.
        .filterNot { it.classId != null && it.date > sentOn(item).plusDays(DAYS_AHEAD) }
        .sortedWith(compareBy({ it.date }, { it.start ?: LocalTime.MAX }))

    fun countFrom(day: LocalDate): MessageSheet = copy(chosenDay = day)

    fun during(term: Term): MessageSheet = copy(chosenTerm = term)

    /** The classes in this message are for a new term, and those of the old one stop the day before [firstDay]. */
    fun inNewTerm(firstDay: LocalDate): MessageSheet = copy(chosenTerm = Term.from(firstDay), isNewTerm = true)

    /** The classes in this message come next to the ones there are. */
    fun inThisTerm(): MessageSheet = copy(chosenTerm = null, isNewTerm = false)

    /** The same decisions on the agenda as it is now. "Besok" stays the same day, also when midnight has passed. */
    fun withAgenda(agenda: List<Event>, now: LocalDateTime, timetable: Timetable = savedTimetable): MessageSheet =
        copy(items, agenda, timetable, now, chosenDay = if (needsSendingDay) null else sendingDay)

    /** "Kali ini saja" or "Seterusnya", for a change of one session of a weekly class. */
    fun forGood(item: Int, isForGood: Boolean): MessageSheet =
        decide(item) { copy(about = entryIn(item), isForGood = isForGood) }

    /**
     * No ids: none of them. A change then becomes an entry of its own. Several are cancelled in one row, but a change
     * becomes an item for each of them, because each can have its own form and its own questions.
     */
    fun pickEntries(item: Int, ids: Set<Long>): MessageSheet {
        val answer = answerTo(item)
        val inRow = entryIn(item)
        if (ids.size < 2 || items[item].action == Action.CANCEL) return decide(item) { pick(ids, inRow) }
        val others = (answers - item).mapKeys { (other, _) -> if (other > item) other + ids.size - 1 else other }
        return copy(
            items = items.take(item) + ids.map { items[item] } + items.drop(item + 1),
            answers = others + ids.mapIndexed { n, id -> item + n to answer.pick(setOf(id), inRow) },
        )
    }

    /** One of the options answers the same question in every row. Another day counts for this item only. */
    fun pickDay(item: Int, day: LocalDate): MessageSheet {
        val ask = (rows[item] as? Row.WhichDay)?.ask
        val same = when {
            ask == null || day !in ask.options -> listOf(item)
            else -> items.indices.filter { (rows[it] as? Row.WhichDay)?.ask == ask }
        }
        return same.fold(this) { sheet, other ->
            // For good it is the day on which the class begins, and not the day of the week.
            val weekday = if (isForGood(other)) answerTo(other).weekday else null
            sheet.onDay(other, day, weekday)
        }
    }

    /** Null is "Belum tahu", for an entry that has no hour yet. */
    fun pickHour(item: Int, hour: LocalTime?): MessageSheet =
        decide(item) { copy(about = entryIn(item), hour = hour, isHourUnknown = hour == null) }

    fun include(item: Int, isIncluded: Boolean): MessageSheet {
        val undecided = decide(item) { copy(isIncluded = null) }
        // Off and on again is no "Simpan juga", when the row turns out to be in the agenda after another answer.
        if (undecided.rows[item].isIncluded == isIncluded) return undecided
        return decide(item) { copy(isIncluded = isIncluded) }
    }

    /**
     * What came back from the form of the row, and what that form [opened] with. A day counts only when it was changed
     * there, so that [countFrom] still works. Nothing happens while there are mistakes in it.
     */
    fun edit(item: Int, form: EventForm, opened: EventForm? = rows[item].toForm()): MessageSheet {
        if (opened == null || form.mistakes.isNotEmpty()) return this
        val row = rows[item]
        val id = entryIn(item)
        val typed = decide(item) { copy(about = id, typed = typed + Typed(id, opened, form)) }
        // Only something new can be switched between once and every week in the form.
        val switched = if (id == NEW_ENTRY) typed.onItsOwn(item, row).forGood(item, form.comesBack) else typed
        // A day that was picked before the switch to every week is the first one then.
        val day = form.date.takeIf { it != opened.date && (!form.comesBack || row is Row.New) }
        // For "Seterusnya" it is the day of the week.
        val dated = if (day == null) switched else switched.onDay(item, day, day.dayOfWeek, id)
        return if (form.comesBack) dated.onWeekday(item, form.weekdays.first(), opened) else dated
    }

    /** After "Simpan juga" the form is about an entry of its own, so the item is not compared with the agenda again. */
    private fun onItsOwn(item: Int, row: Row): MessageSheet {
        if (answerTo(item).isIncluded != true) return this
        val isThere = row is Row.New && !row.wasNotFound
        return decide(item) { copy(entries = emptySet(), isRepeat = isRepeat || isThere) }
    }

    private fun onDay(item: Int, day: LocalDate, weekday: DayOfWeek?, id: Long = entryIn(item)): MessageSheet =
        decide(item) { onDay(day, weekday, isNew = id == NEW_ENTRY).copy(about = id) }

    /** The [weekday] in the form of something weekly, when it is another one than without the form. */
    private fun onWeekday(item: Int, weekday: DayOfWeek, opened: EventForm): MessageSheet {
        val before = if (opened.isWeekly) opened.weekdays else setOf((rows[item] as? Row.NewClass)?.new?.weekday)
        return if (weekday in before) this else decide(item) { copy(weekday = weekday) }
    }

    /** The entry that an answer in the row of [item] is about. */
    private fun entryIn(item: Int): Long = when (val row = rows[item]) {
        is Row.WhichDay -> row.event?.id ?: NEW_ENTRY
        is Row.WhichHour -> row.event.id
        is Row.Moved -> row.before.id
        is Row.Completed -> row.before.id
        is Row.Cancelled -> row.changed.first().before.id
        // Any session of the class will do, but a day that was given belongs to one of them.
        is Row.ClassChanged -> answerTo(item).about.takeIf { classIdOf(it) == row.before.id }
            ?: sessionId(row.before.id, row.before.firstDay)
        is Row.New, is Row.NewClass -> NEW_ENTRY
        is Row.Known, is Row.NotThere, is Row.WhichEntry -> answerTo(item).about
    }

    private fun answerTo(item: Int): Answer = answers[item] ?: Answer()

    private fun decide(item: Int, change: Answer.() -> Answer): MessageSheet =
        copy(answers = answers + (item to answerTo(item).change()))

    /** The same message with something else about it. */
    private fun copy(
        items: List<FoundItem> = this.items,
        agenda: List<Event> = savedAgenda,
        timetable: Timetable = savedTimetable,
        now: LocalDateTime = this.now,
        chosenDay: LocalDate? = this.chosenDay,
        chosenTerm: Term? = this.chosenTerm,
        isNewTerm: Boolean? = this.isNewTerm,
        answers: Map<Int, Answer> = this.answers,
    ) = MessageSheet(clean, items, agenda, timetable, now, chosenDay, chosenTerm, isNewTerm, answers)
}
