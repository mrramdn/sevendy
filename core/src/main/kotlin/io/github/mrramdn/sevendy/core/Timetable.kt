@file:UseSerializers(DateAsText::class, TimeAsText::class, MomentAsText::class)

package io.github.mrramdn.sevendy.core

import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers

/** So many courses can have a colour of their own. With more of them the colours are used again. */
const val COURSE_COLORS = 8

/**
 * A class that comes back every week from [firstDay] to [lastDay]. One that changed for good halfway the term is two of
 * these with the same [id], one after the other.
 */
@Serializable
data class WeeklyClass(
    val id: Long = 0,
    /** As the student calls it: "Basis Data", "Praktikum Jarkom". */
    val name: String,
    /** Something else that comes back every week is OTHER: "Latihan futsal". */
    val kind: Kind = Kind.CLASS,
    val weekday: DayOfWeek,
    val start: LocalTime? = null,
    val end: LocalTime? = null,
    val place: String = "",
    val link: String = "",
    /** A time given only in words, such as "jam ke-3". */
    val timeWords: String = "",
    val bring: List<String> = emptyList(),
    val note: String = "",
    /** The announcement that changed it for good. Empty when there was none. */
    val message: String = "",
    /** The announcement that brought it, only to recognise that one when it comes again. */
    val origin: String = "",
    /** Below [COURSE_COLORS]. Null until the class is in the timetable, and for what is no course. */
    val color: Int? = null,
    val firstDay: LocalDate,
    val lastDay: LocalDate,
    val savedAt: LocalDateTime? = null,
) {
    /** False for a training or a meeting of your own. The term and the breaks are only about lectures. */
    val isLecture: Boolean get() = kind == Kind.CLASS
}

/** Somebody who begins with the app may need a few photos for one timetable, but not longer than this. */
private const val DAYS_TO_FILL_IN = 14L

/** The part of the year in which the lectures are held. Both days belong to it. */
data class Term(val firstDay: LocalDate, val lastDay: LocalDate) {

    /** True from the day on which its days are no guess any more, that somebody still has to put right. */
    fun isSettled(today: LocalDate): Boolean = today >= firstDay.plusDays(DAYS_TO_FILL_IN)

    companion object {
        /** Nobody writes the last day in a timetable, so it is this long until the user changes it. */
        private const val WEEKS = 16L

        fun from(day: LocalDate): Term = Term(day, day.plusWeeks(WEEKS).minusDays(1))
    }
}

/** Days on which no lecture is held, such as the weeks of the exams. Both days belong to it. */
@Serializable
data class Break(val from: LocalDate, val to: LocalDate) {
    operator fun contains(day: LocalDate): Boolean = day in from..to
}

/** Every day up to the year 2243 has a smaller number than this. */
private const val DAYS_FOR_ONE_CLASS = 100_000L

/**
 * The number of one session, worked out from its class and its day. Below zero, so it is never that of an ordinary
 * entry, and always the same, so a changed session can stand in for the regular one.
 */
fun sessionId(classId: Long, day: LocalDate): Long = -(classId * DAYS_FOR_ONE_CLASS + day.toEpochDay())

/** The class of the session with the number [id]. Null for an entry that is no session of a weekly class. */
internal fun classIdOf(id: Long): Long? = if (id < 0) -id / DAYS_FOR_ONE_CLASS else null

val Event.classId: Long? get() = classIdOf(id)

/** The day the timetable has for this session, wherever it was moved to since. */
val Event.classDay: LocalDate? get() = if (id < 0) LocalDate.ofEpochDay(-id % DAYS_FOR_ONE_CLASS) else null

/** Each class as it is at the end, by its id. */
fun List<WeeklyClass>.lastParts(): Map<Long, WeeklyClass> =
    groupBy { it.id }.mapValues { (_, parts) -> parts.maxBy { it.firstDay } }

/** From the first day to the last one. A class can begin after its term, see [Timetable.during]. */
internal fun List<WeeklyClass>.days(): Term {
    val lastDay = maxOf { it.lastDay }
    return Term(minOf(lastDay, minOf { it.firstDay }), lastDay)
}

private fun WeeklyClass.days(): Sequence<LocalDate> =
    generateSequence(firstDay.with(TemporalAdjusters.nextOrSame(weekday))) { it.plusWeeks(1) }
        .takeWhile { it <= lastDay }

/** Whether its weekday comes in these days, also when it is not held on them. */
private fun WeeklyClass.fallsIn(from: LocalDate, to: LocalDate): Boolean =
    copy(firstDay = from, lastDay = to).days().any()

/**
 * The parts of one class without those whose weekday does not come before the next one begins. Their days go to the
 * next part or the one before, whichever has no session on them either: a day that no part has would be lost when the
 * class goes to another weekday later. What only waits for a longer term is not empty.
 */
private fun List<WeeklyClass>.withoutEmptyParts(): List<WeeklyClass> {
    val kept = mutableListOf<WeeklyClass>()
    var free: LocalDate? = null
    for ((part, next) in this.zip(drop(1) + null)) {
        val from = free ?: part.firstDay
        val to = next?.firstDay?.minusDays(1)
        free = null
        when {
            to == null || part.fallsIn(from, to) -> kept += part.copy(firstDay = from)
            !next.fallsIn(from, to) -> free = from
            // It was never held in the days before the first change, so the class begins with that.
            kept.isEmpty() -> Unit
            !kept.last().fallsIn(from, to) -> kept += kept.removeAt(kept.lastIndex).copy(lastDay = part.lastDay)
            else -> kept += part.copy(firstDay = from)
        }
    }
    return kept
}

fun WeeklyClass.sessionOn(day: LocalDate): Event = Event(
    id = sessionId(id, day),
    title = name,
    kind = kind,
    course = if (kind == Kind.CLASS) name else "",
    date = day,
    start = start,
    end = end,
    timeWords = timeWords,
    place = place,
    link = link,
    bring = bring,
    note = note,
    message = message,
    savedAt = savedAt,
)

/** This class with everything that [session] says, as it is every week. */
internal fun WeeklyClass.with(session: Event): WeeklyClass = copy(
    name = session.title,
    kind = session.kind,
    weekday = session.date.dayOfWeek,
    start = session.start,
    end = session.end,
    timeWords = session.timeWords,
    place = session.place,
    link = session.link,
    bring = session.bring,
    note = session.note,
)

/**
 * This part of a class after an earlier part went from [old] to [new] for good. It gets what changed there, and keeps
 * what was different here for another reason.
 */
internal fun WeeklyClass.changedLike(old: WeeklyClass, new: WeeklyClass): WeeklyClass {
    val hasSameHours = new.start == old.start && new.end == old.end && new.timeWords == old.timeWords
    return copy(
        name = if (new.name == old.name) name else new.name,
        kind = if (new.kind == old.kind) kind else new.kind,
        weekday = if (new.weekday == old.weekday) weekday else new.weekday,
        start = if (hasSameHours) start else new.start,
        end = if (hasSameHours) end else new.end,
        timeWords = if (hasSameHours) timeWords else new.timeWords,
        place = if (new.place == old.place) place else new.place,
        link = if (new.link == old.link) link else new.link,
        bring = if (new.bring == old.bring) bring else new.bring,
        note = if (new.note == old.note) note else new.note,
    )
}

/**
 * A changed session after its class went from [old] to [new], both on the day of this session. What was as every week
 * is so again, and what is different on this day stays.
 */
private fun Event.following(old: Event, new: Event): Event {
    val named = copy(
        title = if (title == old.title) new.title else title,
        kind = if (kind == old.kind) new.kind else kind,
        course = if (course == old.course) new.course else course,
        link = if (link == old.link) new.link else link,
        bring = if (bring == old.bring) new.bring else bring,
        note = if (note == old.note) new.note else note,
        message = if (message == old.message) new.message else message,
    )
    // On another day the hour and the room were announced or confirmed together with that day.
    if (date != old.date) return named
    val here = named.copy(place = if (place == old.place) new.place else place)
    if (start != old.start || timeWords != old.timeWords) return here
    return here.copy(
        start = new.start,
        timeWords = new.timeWords,
        end = when {
            end == old.end -> new.end
            old.start == null || new.start == null -> end
            // It keeps the length it has on this day.
            else -> end?.plus(Duration.between(old.start, new.start))
        },
    )
}

/** All weekly classes. Their sessions are worked out and not saved, until something happens to one of them. */
@Serializable
data class Timetable(val classes: List<WeeklyClass> = emptyList(), val breaks: List<Break> = emptyList()) {

    /**
     * The lectures that go on until the last day there is, with what they were before a change. Any others are of a
     * term before this one: those stay when a class is added after it.
     */
    val ofLastTerm: List<WeeklyClass>
        get() {
            val lectures = classes.filter { it.isLecture }
            val lastDay = lectures.maxOfOrNull { it.lastDay }
            val ids = lectures.filter { it.lastDay == lastDay }.map { it.id }.toSet()
            return lectures.filter { it.id in ids }
        }

    /** The days of [ofLastTerm]. Null when there are no lectures. */
    val term: Term? get() = ofLastTerm.ifEmpty { return null }.days()

    /** True when the last lecture there is has been held. */
    fun isOver(today: LocalDate): Boolean = term.let { it != null && it.lastDay < today }

    /**
     * When something is held that comes back every week and is added on [day]. A training goes on between two terms,
     * and nobody says until when. After a year it can be added again.
     */
    fun daysFor(kind: Kind, day: LocalDate, weekdays: Collection<DayOfWeek> = emptyList()): Term =
        if (kind == Kind.CLASS) termFrom(day, weekdays) else Term(day, day.plusYears(1))

    /**
     * For classes on [weekdays] that are added on [day]: the term with the weeks before that day, because a class that
     * somebody only adds now was held in them all the same. A new one when it is over or has no session left for one of
     * them.
     */
    fun termFrom(day: LocalDate, weekdays: Collection<DayOfWeek> = emptyList()): Term {
        val now = term
        if (now == null || now.lastDay < day) return Term.from(day)
        val held = generateSequence(maxOf(now.firstDay, day)) { it.plusDays(1) }.takeWhile { it <= now.lastDay }
            .filterNot { isBreak(it) }.map { it.dayOfWeek }.toSet()
        return if (held.containsAll(weekdays)) now else Term.from(day)
    }

    /**
     * With another first and last day of the term. A class that begins later keeps its own first day. Each part of a
     * class goes on until the next one begins, and it stays when that is after the term, so a longer term gives back
     * what a shorter one took away.
     */
    fun during(new: Term): Timetable {
        val old = term ?: return this
        val held = ofLastTerm
        val moved = held.groupBy { it.id }.values.flatMap { parts ->
            parts.mapIndexed { index, part ->
                val next = parts.getOrNull(index + 1)
                val end = if (part.lastDay < old.lastDay) part.lastDay else next?.firstDay?.minusDays(1)
                part.copy(
                    firstDay = if (part.firstDay == old.firstDay) new.firstDay else maxOf(part.firstDay, new.firstDay),
                    lastDay = if (next == null || end == null) new.lastDay else minOf(end, new.lastDay),
                )
            }.filter { it.lastDay >= new.firstDay }
        }
        // In the order of the store, so that the same term once more is no change.
        return copy(classes = (classes - held.toSet() + moved).sortedWith(compareBy({ it.id }, { it.firstDay })))
    }

    /** The lectures once more in the term after theirs, each as it was at the end. The old ones stay. */
    fun again(next: Term): Timetable = ofLastTerm.lastParts().values.fold(this) { table, last ->
        table + last.copy(firstDay = next.firstDay, lastDay = next.lastDay)
    }

    /** Without lectures from [day] on, because another term begins then. */
    fun until(day: LocalDate): Timetable = copy(
        classes = classes.filterNot { it.isLecture && it.firstDay >= day }
            .map { if (it.isLecture) it.copy(lastDay = minOf(it.lastDay, day.minusDays(1))) else it },
    )

    /** The entries in the store together with every regular session, in the order of the agenda. */
    fun agenda(saved: List<Event>): List<Event> {
        val written = saved.map { it.id }.toSet()
        val regular = classes.flatMap { weekly -> weekly.days().map { weekly.sessionOn(it) } }
            .filterNot { it.id in written || isInBreak(it) }
        return (saved.filterNot { isHidden(it) } + regular)
            .sortedWith(compareBy({ it.date }, { it.start ?: LocalTime.MAX }, { it.id }))
    }

    /** The regular session with the number of [event], or null when the timetable has none. */
    fun sessionOf(event: Event): Event? = plannedSession(event)?.takeUnless { isInBreak(it) }

    /** As [sessionOf], but also when there is a break on its day. */
    private fun plannedSession(event: Event): Event? {
        val day = event.classDay ?: return null
        return classes.filter { it.id == event.classId && it.weekday == day.dayOfWeek }
            .find { day in it.firstDay..it.lastDay }
            ?.sessionOn(day)
    }

    /**
     * False for a session that something happened to, and for an entry that is no session. One that somebody missed was
     * held as every week.
     */
    fun isRegular(event: Event): Boolean = isWorkedOut(event) || event.state == State.MISSED &&
        sessionOf(event)?.saysTheSameAs(event.copy(state = State.ACTIVE, movedFrom = null)) == true

    /** True for a session that has no row in the store. */
    private fun isWorkedOut(event: Event): Boolean = sessionOf(event) == event

    fun isBreak(day: LocalDate): Boolean = breaks.any { day in it }

    private fun isInBreak(session: Event): Boolean = session.kind == Kind.CLASS && isBreak(session.date)

    /**
     * True for a changed session while there is a break on its day. When the break was a mistake and is deleted, it is
     * there again as it was, or a cancelled class would come back as an ordinary one.
     */
    fun isHidden(event: Event): Boolean = isInBreak(event) && event.classDay.let { it != null && isBreak(it) }

    /** With one more class. */
    operator fun plus(new: WeeklyClass): Timetable {
        val id = (classes.maxOfOrNull { it.id } ?: 0) + 1
        return copy(classes = classes + withColor(new).copy(id = id))
    }

    /** A lecture always has a colour. */
    private fun withColor(weekly: WeeklyClass): WeeklyClass =
        if (weekly.isLecture && weekly.color == null) weekly.copy(color = colorFor(weekly.name)) else weekly

    /** The part of a class that holds on [day], or else the first one after it, or else the last one. */
    fun classOn(id: Long, day: LocalDate): WeeklyClass? {
        val parts = classes.filter { it.id == id }
        return parts.find { day <= it.lastDay } ?: parts.lastOrNull()
    }

    /** The part of a class that is held next, on [day] or after it. A part can end some days after its last session. */
    fun classFrom(id: Long, day: LocalDate): WeeklyClass? {
        val part = classOn(id, day) ?: return null
        if (part.fallsIn(maxOf(day, part.firstDay), part.lastDay)) return part
        return classes.find { it.id == id && it.firstDay > part.lastDay } ?: part
    }

    /**
     * The first day of [weekly] when it is held on [weekday] from [day] on. On another weekday that is the Monday,
     * because in the week that it moves the old day does not count any more either.
     */
    fun firstDayOf(weekly: WeeklyClass, weekday: DayOfWeek, day: LocalDate): LocalDate {
        if (weekday == weekly.weekday) return day
        return maxOf(day.monday(), classes.filter { it.id == weekly.id }.minOf { it.firstDay })
    }

    /** The same class as [new] is from its first day on, and for good. What it was before that stays. */
    fun changedTo(new: WeeklyClass): Timetable {
        val old = classOn(new.id, new.lastDay) ?: return this
        // The later parts first, because one of them can begin earlier when [new] itself has no session.
        val later = classes.map { if (it.id == new.id && it.firstDay > new.lastDay) it.changedLike(old, new) else it }
        return copy(classes = later).corrected(new)
    }

    /**
     * With [correct] on its days. The other parts of the class stay as they are, on the days that are left. Only the
     * kind and the colour are the same for all of them.
     */
    fun corrected(correct: WeeklyClass): Timetable {
        val new = withColor(correct)
        val (own, others) = classes.partition { it.id == new.id }
        val parts = own.map { it.copy(kind = new.kind, color = new.color) }
        val before = parts.filter { it.firstDay < new.firstDay }
            .map { it.copy(lastDay = minOf(it.lastDay, new.firstDay.minusDays(1))) }
        // The first day of a class that is wholly outside the term is after its last one.
        val after = parts.filter { it.firstDay > maxOf(new.firstDay, new.lastDay) }
        return copy(classes = others + (before + new + after).withoutEmptyParts())
    }

    /** With [weekly] as a lecture or as something else, until [lastDay]. A part still ends when the next one begins. */
    fun withKind(weekly: WeeklyClass, kind: Kind, lastDay: LocalDate): Timetable = copy(
        classes = classes.map { part ->
            if (part.id != weekly.id) return@map part
            val next = classes.filter { it.id == part.id && it.firstDay > part.firstDay }.minOfOrNull { it.firstDay }
            part.copy(kind = kind, lastDay = if (next == null) lastDay else minOf(next.minusDays(1), lastDay))
        },
    )

    fun without(classId: Long): Timetable = copy(classes = classes.filter { it.id != classId })

    /** The colour for a course that is new here: the one of its other class, or else one that is used the least. */
    fun colorFor(name: String): Int {
        val used = classes.filter { it.color != null }.distinctBy { it.id }
        return used.find { EventMatcher.isSameCourse(it.name, name) }?.color
            ?: (0 until COURSE_COLORS).minBy { color -> used.count { it.color == color } }
    }

    /** The lecture that [event] is a session of, or else the one of the course that it names. */
    fun courseOf(event: Event): WeeklyClass? {
        val lectures = classes.filter { it.isLecture }
        if (event.classId != null) return lectures.find { it.id == event.classId }
        // The title says it more often than the name of the course: "Ujian praktikum Jarkom", for "Jarkom".
        val isPractical = EventMatcher.isPractical("${event.course} ${event.title}")
        return lectures
            .filter {
                if (event.course.isEmpty()) {
                    EventMatcher.names(event.title, it.name)
                } else {
                    EventMatcher.isSameCourse(it.name, event.course)
                }
            }
            .maxWithOrNull(
                compareBy(
                    { EventMatcher.isPractical(it.name) == isPractical },
                    { it.name.equals(event.course, ignoreCase = true) },
                    // "Kuis Statistika Lanjut" names "Statistika" as well.
                    { EventMatcher.namingWords(it.name).size },
                    // A course can be taken again in another term.
                    { event.date in it.firstDay..it.lastDay },
                ),
            )
    }

    /** The colour of the course [event] belongs to. Null when it belongs to none. */
    fun colorOf(event: Event): Int? {
        val own = classes.find { it.id == event.classId } ?: courseOf(event)
        return when {
            own != null -> own.color
            event.course.isEmpty() -> null
            // The same name always gives the same colour, also after the entry before it was deleted.
            else -> Math.floorMod(event.course.lowercase().hashCode(), COURSE_COLORS)
        }
    }

    /** The same for a note, which only knows the name of its course. */
    fun colorOf(course: String): Int? = colorOf(Event(title = course, course = course, date = LocalDate.MIN))

    /**
     * Changed sessions in [agenda] that have nothing to replace any more in [after]: their class is gone or is on
     * another weekday, or the term does not reach it. One stays that was moved out of the days that are lost.
     */
    fun leftOver(agenda: List<Event>, after: Timetable): List<Event> = agenda.filter { event ->
        when {
            event.classId == null || isWorkedOut(event) -> false
            after.classes.none { it.id == event.classId } -> true
            // It replaced nothing before either, so [after] is no reason to take it away.
            plannedSession(event) == null -> false
            else -> after.plannedSession(event) == null && !after.isMovedInto(event)
        }
    }

    /**
     * True for a session that was moved to a day in the term from one outside it, or from a week in which its class is
     * on another weekday to a day before that: "Minggu depan maju ke Jumat ini", and then "mulai minggu depan Rabu".
     */
    private fun isMovedInto(event: Event): Boolean {
        val parts = classes.filter { it.id == event.classId }
        val day = event.classDay ?: return false
        val held = parts.find { event.date in it.firstDay..it.lastDay } ?: return false
        val isOutside = day !in parts.minOf { it.firstDay }..parts.maxOf { it.lastDay }
        return (isOutside || held.weekday == day.dayOfWeek) && !isInBreak(event)
    }

    /** What to save to make [after] of this timetable. [agenda] is every entry there is. */
    fun changesTo(after: Timetable, agenda: List<Event>): Changes {
        if (after == this) return Changes()
        val removed = leftOver(agenda, after)
        return Changes(
            changed = following(agenda - removed.toSet(), after) + missedIn(removed, after),
            removed = removed,
            timetable = NewTimetable(this, after),
        )
    }

    /**
     * [event] as it is when its class is as in [after], or null when that has no session in its week. The message stays
     * the one of the session itself, because nothing was said about that one yet.
     */
    internal fun goingAlong(event: Event, after: Timetable): Event? {
        val old = plannedSession(event) ?: return event
        val new = after.plannedSession(event) ?: replacing(event, after) ?: return null
        val date = if (event.date == old.date) new.date else event.date
        return event.following(old, new).copy(date = date, message = event.message)
    }

    /**
     * The session of [after] that is held instead of [event] when its class goes to another day of the week. A week has
     * the class once.
     */
    private fun replacing(event: Event, after: Timetable): Event? {
        val monday = event.classDay?.monday() ?: return null
        return after.classes.filter { it.id == event.classId }.firstNotNullOfOrNull { part ->
            val session = part.sessionOn(monday.with(TemporalAdjusters.nextOrSame(part.weekday)))
            session.takeIf {
                it.date in part.firstDay..part.lastDay && plannedSession(it) == null && !after.isInBreak(it)
            }
        }
    }

    /**
     * [event] with the number that it has in [after]. When its class goes to another day of the week, it takes the
     * place of the session in the same week.
     */
    internal fun numberedIn(after: Timetable, event: Event): Event {
        if (plannedSession(event) == null || after.plannedSession(event) != null) return event
        val usual = replacing(event, after) ?: return event
        // "Besok kosong, seterusnya Rabu": the class of this Wednesday is held.
        if (event.state == State.CANCELLED && event.date != usual.date) return event
        return event.copy(id = usual.id, movedFrom = (event.movedFrom ?: usual.date).takeIf { it != event.date })
    }

    /** Who was not there in a week still was not there when the class of that week turns out to be on another day. */
    private fun missedIn(removed: List<Event>, after: Timetable): List<Changed> =
        removed.filter { it.state == State.MISSED }.mapNotNull { event ->
            val usual = replacing(event, after) ?: return@mapNotNull null
            Changed(usual, usual.copy(state = State.MISSED))
        }

    /** The changed sessions in [agenda] that are different in [after], because their class is. */
    private fun following(agenda: List<Event>, after: Timetable): List<Changed> = agenda.mapNotNull { event ->
        if (event.classId == null || isWorkedOut(event)) return@mapNotNull null
        val old = plannedSession(event) ?: return@mapNotNull null
        val new = after.plannedSession(event) ?: return@mapNotNull null
        Changed(event, event.following(old, new)).takeIf { it.after != event }
    }
}

/** The weekly classes before and after one save. */
data class NewTimetable(val before: Timetable, val after: Timetable)

/**
 * A class for good. The weekday in [said] is the one of the class, the other words tell from when: "mulai minggu depan
 * jadi Rabu". [isSaid] is false when only the user says that it is for good.
 */
internal data class WeeklyWords(val said: SaidDate, val isSaid: Boolean) {
    val weekday: DayOfWeek? get() = said.weekday.toDayOfWeek()

    /** The day from which it counts, for a class on [weekday]. Null when the message does not say one. */
    fun start(weekday: DayOfWeek, sentOn: LocalDate): DateAnswer? {
        val words = said.copy(weekday = SaidWeekday.NONE)
        val isWeek = words.relative == Relative.NEXT_WEEK || words.relative == Relative.NEXT
        return when {
            words.day == 0 && words.namesMonth -> resolve(words.copy(day = 1), sentOn) { maxOf(it, sentOn) }
            // Which week it is can depend on the weekday, see DateResolver. It counts from the Monday of that week.
            words.day == 0 && isWeek ->
                resolve(words.copy(weekday = SaidWeekday.valueOf(weekday.name)), sentOn) { it.monday() }
            else -> DateResolver.resolve(words, sentOn).takeUnless { it is DateAnswer.Ask && it.why == Why.NOT_SAID }
        }
    }

    private fun resolve(words: SaidDate, sentOn: LocalDate, change: (LocalDate) -> LocalDate): DateAnswer =
        when (val day = DateResolver.resolve(words, sentOn)) {
            is DateAnswer.Known -> DateAnswer.Known(change(day.date))
            is DateAnswer.Ask -> day
        }
}
