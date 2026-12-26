package io.github.mrramdn.sevendy.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters

/** What an announcement about a change or a cancellation can be about. */
sealed interface Match {
    data class One(val event: Event) : Match

    /** The user has to choose. This can be a single event, when it may still be the wrong one. */
    data class Several(val events: List<Event>) : Match
    data object None : Match
}

/** Words that say what kind of thing it is. They support a match but do not name anything. */
internal val TYPE_WORDS = setOf(
    "kuis", "ujian", "uts", "uas", "pretest", "responsi", "tugas", "laporan", "presentasi", "praktikum", "asistensi",
    "rapat", "kelas",
)

/** Other words for some of them. "LEC" and "LAB" are what BINUS calls the two parts of a course. */
private val SAME_TYPE = mapOf(
    "quiz" to "kuis", "lab" to "praktikum", "laboratorium" to "praktikum", "lec" to "kelas", "lecture" to "kelas",
)

/**
 * Words that do not name anything either. From "batal" on they are for titles such as "Kelas kosong" and "Pindah
 * ruangan", and for the title a draft gets when the announcement has none ("Tanpa judul").
 */
private val GENERAL_WORDS = TYPE_WORDS + SAME_TYPE.keys + setOf(
    "kuliah", "perkuliahan", "pertemuan", "pengganti", "kumpul", "pengumpulan", "deadline", "batas", "waktu",
    "jadwal", "info", "mata", "matkul", "semua", "dan", "di", "ke", "dari", "yang", "untuk", "the", "of", "and",
    "class",
    "batal", "dibatalkan", "dibatalin", "pembatalan", "ditiadakan", "kosong", "libur", "diliburkan", "cancel",
    "dicancel", "tidak", "ada", "dosen", "pindah", "dipindah", "diundur", "mundur", "dimajukan", "maju", "ditunda",
    "diperpanjang", "digeser", "diganti", "pergantian", "perubahan", "reschedule", "ralat", "online", "offline",
    "daring", "luring", "sinkron", "asinkron", "via", "zoom", "ruang", "ruangan", "jam", "tanpa", "judul",
)

private val NOT_LETTER_OR_DIGIT = Regex("[^\\p{L}\\p{N}]+")

/** Words around the name of a room. "R. 401" and "Ruang 401" are the same place. */
internal val ROOM_WORDS = setOf("ruang", "ruangan", "rg", "r", "di")

/** Below this, an entry has too little in common with the announcement to be offered. */
private const val ENOUGH_POINTS = 3

/** Finds the entry that a change or a cancellation is about, by giving points for everything that agrees. */
object EventMatcher {

    /**
     * [events] may hold what is just over, because a deadline is often extended when it has passed. [now] is when the
     * announcement is read.
     */
    fun find(
        draft: Draft,
        events: List<Event>,
        sentOn: LocalDate,
        now: LocalDateTime = sentOn.atStartOfDay(),
    ): Match {
        val candidates = nearest(draft, events, sentOn, now).associateWith { points(draft, it, sentOn) }
            .filterValues { it >= ENOUGH_POINTS }
        val best = candidates.values.maxOrNull() ?: return Match.None
        // "Semua kelas Kamis libur" names none of them, so a class with fewer points is meant just as well.
        val named = hasName(draft.course, draft.title)
        val only = candidates.filterValues { it >= best - 1 || !named }.keys.singleOrNull()
        val canBePassed = candidates.keys.any { canStillChange(draft, it, sentOn) }
        if (only != null && !canBePassed && isSure(draft, only, sentOn)) return Match.One(only)
        return Match.Several(candidates.keys.sortedWith(compareBy({ it.date }, { it.start ?: LocalTime.MAX })))
    }

    /**
     * Of each weekly class only the sessions on the day that was said, or else the next one. Without this "kelas Jarkom
     * pindah ke Lab 3B" would ask which of sixteen weeks is meant.
     */
    private fun nearest(draft: Draft, events: List<Event>, sentOn: LocalDate, now: LocalDateTime): List<Event> {
        val (sessions, others) = events.partition { it.classId != null }
        return others + sessions.groupBy { it.classId }.values.flatMap { all ->
            all.filter { dayPoints(draft, it, sentOn) > 0 }.ifEmpty {
                val ahead = all.filter { it.date >= sentOn }.sortedBy { it.date }
                // Read in the evening, "kelas basdat pindah ke Lab 2" was sent before the class of today or after it.
                listOfNotNull(ahead.firstOrNull(), ahead.find { !it.isOver(now) }).distinct()
            }
        }
    }

    /** "Jarkom" is "Jaringan Komputer", and "Praktikum Jarkom" belongs to the same course. */
    fun isSameCourse(name: String, other: String): Boolean {
        val words = namingWords(name)
        val others = namingWords(other)
        return words.isNotEmpty() && isCovered(words, others) && isCovered(others, words)
    }

    /** True when [title] says which course it is about: "Tugas 3 Statistika" names "Statistika". */
    fun names(title: String, course: String): Boolean {
        val words = namingWords(course)
        return words.isNotEmpty() && isCovered(words, namingWords(title))
    }

    /** "Praktikum pengganti Jarkom" is about "Praktikum Jarkom", and not about the lecture of that course. */
    internal fun isPractical(text: String): Boolean = "praktikum" in typeWords(Kind.CLASS, text)

    /** True for an exam of the course that has its class in [other]. */
    fun isHeldIn(exam: Event, other: Event): Boolean =
        exam.kind == Kind.EXAM && other.kind == Kind.CLASS &&
            isSameCourse(exam.course.ifEmpty { exam.title }, other.course.ifEmpty { other.title })

    /**
     * The entry that a NEW item repeats, as a reminder or a list of all deadlines does: the same name and the same kind
     * of thing on the same day, without another hour. Otherwise one that was moved away from that day, because an old
     * announcement that arrives late must not bring back the old day.
     */
    fun saved(draft: Draft, events: List<Event>): Event? {
        val day = (draft.date as? DateAnswer.Known)?.date ?: return null
        val same = events.filter { isSameThing(draft, it) }
        return same.find { it.date == day && (draft.start == null || it.start == null || draft.start == it.start) }
            ?: same.find { it.date != day && day in it.daysBefore }
    }

    /** The day it was moved from, and for a session also the one of its class, however often it was moved. */
    private val Event.daysBefore: List<LocalDate> get() = listOfNotNull(movedFrom, classDay)

    private fun isSameThing(draft: Draft, event: Event): Boolean {
        val type = typePoints(draft, event)
        return (type > 0 || type == 0 && draft.kind == event.kind) &&
            // "Rapat kelas" names nothing, so it is not the "Rapat himpunan" of that evening.
            hasName(draft.course, draft.title) == hasName(event.course, event.title) && nameFits(draft, event)
    }

    /** True when [draft] says on which day [event] is. A week or a month is no day. */
    fun namesDay(event: Event, draft: Draft, sentOn: LocalDate): Boolean =
        DateResolver.isDay(draft.oldDate) && fits(event.date, draft.oldDate, sentOn)

    /** True when [draft] names a day that [event] had, and not the one that it has now. */
    fun hasLeft(event: Event, draft: Draft, sentOn: LocalDate): Boolean =
        !fits(event.date, draft.oldDate, sentOn) && event.daysBefore.any { fits(it, draft.oldDate, sentOn) }

    /** The day the entry moves to. */
    fun newDate(event: Event, draft: Draft, sentOn: LocalDate): DateAnswer {
        if (draft.shiftDays != 0) return shiftedDay(event, draft, sentOn)
        if (draft.keepsDay && fits(event.date, draft.oldDate, sentOn)) return keptDay(event, draft)
        val said = draft.date ?: return dayOfNewHour(event, draft, sentOn)
        if (draft.bareWeekday == null || event.date < sentOn) return withoutOldDay(said, event, draft)
        // "Kelas Jumat pindah ke Lab 3B" names the day it already has. "Kelas besok diundur ke Jumat" may not.
        // It has left the old day already when the same news comes from a second group.
        val hasLeft = draft.oldDate.isEmpty || !fits(event.date, draft.oldDate, sentOn)
        if (draft.bareWeekday == event.date.dayOfWeek && hasLeft) return DateAnswer.Known(event.date)
        // "Kelas Jumat pindah ke Rabu" can mean the Wednesday before that Friday or the one after it.
        val after = event.date.with(TemporalAdjusters.next(draft.bareWeekday))
        val before = after.minusWeeks(1)
        return if (before < sentOn) DateAnswer.Known(after) else DateAnswer.Ask(Why.WHICH_WEEK, listOf(before, after))
    }

    /** "Kuis Kamis diundur seminggu" often comes twice, and must not move the quiz another week. */
    private fun shiftedDay(event: Event, draft: Draft, sentOn: LocalDate): DateAnswer {
        val days = draft.shiftDays.toLong()
        val day = event.date.plusDays(days)
        val isNamed = !draft.oldDate.isEmpty
        val left = event.daysBefore.find { isNamed && fits(it, draft.oldDate, sentOn) }
        return when {
            left != null && !fits(event.date, draft.oldDate, sentOn) -> DateAnswer.Known(left.plusDays(days))
            // It has moved by this distance already, and the words fit the old day and the new one.
            event.movedFrom?.plusDays(days) == event.date && (left != null || !isNamed) ->
                DateAnswer.Ask(Why.WHICH_WEEK, listOf(event.date, day).sorted())
            else -> DateAnswer.Known(day)
        }
    }

    /** "Kelas Jumat ini diundur ke Jumat depan" does not mean the Friday it leaves. */
    private fun withoutOldDay(said: DateAnswer, event: Event, draft: Draft): DateAnswer {
        if (said !is DateAnswer.Ask || said.why != Why.WHICH_WEEK || draft.oldDate.isEmpty) return said
        val other = said.options - event.date
        return if (other.size == 1) DateAnswer.Known(other.single()) else said
    }

    /** "Kamis 23.59 jadi Kamis jam 7 pagi" is clear, but in "jadi Kamis jam 2" it can be the night after that day. */
    private fun keptDay(event: Event, draft: Draft): DateAnswer =
        if (isPastMidnight(event.start, draft.start)) {
            DateAnswer.Ask(Why.SAME_DAY_OR_NEXT, listOf(event.date, event.date.plusDays(1)))
        } else {
            DateAnswer.Known(event.date)
        }

    /** True for an hour in the evening that becomes one in the night. */
    private fun isPastMidnight(old: LocalTime?, new: LocalTime?): Boolean =
        old != null && new != null && old.hour >= 18 && new.hour < 5

    /** The day when at most a new hour was said. */
    private fun dayOfNewHour(event: Event, draft: Draft, sentOn: LocalDate): DateAnswer {
        val new = draft.start ?: return DateAnswer.Known(event.date)
        // "Diperpanjang sampai jam 7", sent when yesterday's deadline is over.
        if (event.date < sentOn) return DateAnswer.Known(sentOn)
        val old = event.start ?: return DateAnswer.Known(event.date)
        val dayBefore = event.date.minusDays(1)
        val dayAfter = event.date.plusDays(1)
        return when {
            // "23.59 jadi jam 02.00" means the night that follows, not the one before.
            isPastMidnight(old, new) -> DateAnswer.Known(dayAfter)
            // "23.59 jadi jam 7 pagi" can be a deadline that was extended, or one that was brought forward.
            event.kind == Kind.DEADLINE && old.hour >= 18 && new.hour < 18 ->
                DateAnswer.Ask(Why.SAME_DAY_OR_NEXT, listOf(event.date, dayAfter))
            // An entry that was moved past midnight and gets its evening hour back returns to the day it came from.
            old.hour < 5 && new.hour >= 18 && event.movedFrom == dayBefore && dayBefore >= sentOn ->
                DateAnswer.Known(dayBefore)
            else -> DateAnswer.Known(event.date)
        }
    }

    /**
     * True when nothing in the announcement speaks against this entry, and its name or its day speaks for it. The entry
     * that is meant may not be in the agenda at all, and then the closest one is the wrong one. On a Wednesday "kelas
     * Senin" is the coming one, also when only the last one was saved.
     */
    private fun isSure(draft: Draft, event: Event, sentOn: LocalDate): Boolean =
        !isPast(event, sentOn) && agrees(draft, event, sentOn)

    /**
     * True for an entry that is over but may be the one that is meant: "Kelas Selasa diganti Jumat", sent on Wednesday,
     * can be about the class that did not take place yesterday.
     */
    private fun canStillChange(draft: Draft, event: Event, sentOn: LocalDate): Boolean {
        val getsNewDay = draft.date != null && !draft.keepsDay || draft.shiftDays != 0
        return isPast(event, sentOn) && (getsNewDay || event.state == State.CANCELLED) &&
            dayPoints(draft, event, sentOn) > 0 && agrees(draft, event, sentOn)
    }

    private fun agrees(draft: Draft, event: Event, sentOn: LocalDate): Boolean {
        val day = dayPoints(draft, event, sentOn)
        val name = namePoints(draft, event, sentOn) ?: 0
        return nameFits(draft, event) && kindPoints(draft, event) >= 0 && typePoints(draft, event) >= 0 &&
            day >= 0 && hourPoints(draft, event) >= 0 && (day > 0 || name > 0)
    }

    /** Over before the day of the message. Not a deadline, because that is often extended when it has just passed. */
    private fun isPast(event: Event, sentOn: LocalDate): Boolean =
        event.kind != Kind.DEADLINE && event.isOver(sentOn.atStartOfDay())

    /**
     * True when the names are the same as far as both sides give them. "Basis Data" is not "Basis Data Lanjut", and
     * "Tugas 2" of a course is not its "Tugas 1".
     */
    private fun nameFits(draft: Draft, event: Event): Boolean {
        val said = Name(draft.course, draft.title)
        val known = Name(event.course, event.title)
        if (said.course.isEmpty() || known.course.isEmpty()) {
            return isCovered(said.words, known.words) || isCovered(known.words, said.words)
        }
        return isCovered(said.course, known.words) && isCovered(known.course, said.words) &&
            (isCovered(said.details, known.details) || isCovered(known.details, said.details))
    }

    /** The words that name something, without "kelas", "kuis" and the like. */
    private class Name(courseText: String, titleText: String) {
        val course = namingWords(courseText)
        private val title = namingWords(titleText)
        val words = course + title

        /** What the title adds to the course, such as "2" in "Tugas 2 Jarkom". */
        val details = found(title, course).let { inCourse -> title.filterIndexed { i, _ -> i !in inCourse } }
    }

    private fun points(draft: Draft, event: Event, sentOn: LocalDate): Int {
        val name = namePoints(draft, event, sentOn) ?: return 0
        // Next week's class is more likely than yesterday's, unless the announcement names the day.
        val over = if (isPast(event, sentOn)) -2 else 0
        return name + kindPoints(draft, event) + typePoints(draft, event) +
            dayPoints(draft, event, sentOn) + hourPoints(draft, event) + over
    }

    /** Null when both sides have a name and the names are different. */
    private fun namePoints(draft: Draft, event: Event, sentOn: LocalDate): Int? {
        val said = Name(draft.course, draft.title)
        val known = Name(event.course, event.title)
        if (said.words.isEmpty() || known.words.isEmpty()) return 0

        // "Kuis bab 3" of one course is not "Kuis bab 3" of another, however many other words agree.
        val bothHaveCourse = said.course.isNotEmpty() && known.course.isNotEmpty()
        if (bothHaveCourse && found(said.course, known.words).isEmpty()) return null

        return when (found(said.words, known.words).size) {
            // "Kelas Bu Rina besok kosong" names no course, so the day can still tell which class it is.
            0 -> if (said.course.isEmpty() && dayPoints(draft, event, sentOn) > 0) 0 else null
            said.words.size -> 4
            else -> 2
        }
    }

    private fun kindPoints(draft: Draft, event: Event): Int = when {
        draft.kind == Kind.OTHER || event.kind == Kind.OTHER -> 0
        draft.kind == event.kind -> 2
        else -> -1
    }

    /** A quiz and a UTS are the same kind, only these words tell them apart. So are a lecture and its practical. */
    private fun typePoints(draft: Draft, event: Event): Int {
        val said = typeWords(draft.kind, draft.course + " " + draft.title)
        val known = typeWords(event.kind, event.course + " " + event.title)
        return when {
            said.isEmpty() || known.isEmpty() -> 0
            said.any { it in known } -> 1
            else -> -1
        }
    }

    /** The news of a move often comes twice, and the second one still names the day the entry has left. */
    private fun dayPoints(draft: Draft, event: Event, sentOn: LocalDate): Int = when {
        draft.oldDate.isEmpty -> 0
        (event.daysBefore + event.date).any { fits(it, draft.oldDate, sentOn) } -> 3
        else -> -3
    }

    private fun hourPoints(draft: Draft, event: Event): Int = when {
        draft.oldStart == null || event.start == null -> 0
        draft.oldStart == event.start -> 1
        else -> -1
    }

    /** True when every part of the date that was said agrees with [date]. */
    private fun fits(date: LocalDate, said: SaidDate, sentOn: LocalDate): Boolean {
        val monday = sentOn.monday()
        // On a Sunday "minggu ini" can also be the week that is about to begin, see DateResolver.
        val more = if (sentOn.dayOfWeek == DayOfWeek.SUNDAY) 7L else 0L
        val relativeFits = when (said.relative) {
            Relative.NONE -> isNear(date, said, sentOn)
            Relative.TODAY -> date == sentOn
            Relative.TOMORROW -> date == sentOn.plusDays(1)
            Relative.DAY_AFTER_TOMORROW -> date == sentOn.plusDays(2)
            Relative.IN_DAYS -> date == sentOn.plusDays(said.inDays.toLong())
            Relative.THIS -> date in sentOn..sentOn.plusDays(7)
            // "Jumat depan" is the coming Friday or the one in the next calendar week, so both are accepted.
            Relative.NEXT -> date in sentOn.plusDays(1)..monday.plusDays(13 + more)
            Relative.THIS_WEEK -> date in monday..monday.plusDays(6 + more)
            Relative.NEXT_WEEK -> date in monday.plusDays(7)..monday.plusDays(13 + more)
            Relative.THIS_MONTH -> YearMonth.from(date) == YearMonth.from(sentOn)
            Relative.NEXT_MONTH -> YearMonth.from(date) == YearMonth.from(sentOn).plusMonths(1)
        }
        // NONE stands first in SaidWeekday, so Monday is 1 in both enums.
        val weekdayFits = said.weekday == SaidWeekday.NONE || said.weekday.ordinal == date.dayOfWeek.value
        return relativeFits && weekdayFits &&
            (said.day == 0 || said.day == date.dayOfMonth) &&
            (said.month == 0 || said.month == date.monthValue) &&
            (said.year == 0 || said.year == date.year)
    }

    /** For a day that was said without a word such as "besok". */
    private fun isNear(date: LocalDate, said: SaidDate, sentOn: LocalDate): Boolean = when {
        // "Kelas Senin" is the one close to the message, not every Monday in the agenda.
        said == SaidDate(said.weekday) -> date in sentOn.minusDays(6)..sentOn.plusDays(7)
        said.day == 0 || said.month != 0 -> true
        // "Tanggal 20" is not the 20th of every month either, but the day that a new entry would get.
        else -> when (val day = DateResolver.resolve(SaidDate(day = said.day), sentOn)) {
            is DateAnswer.Known -> date == day.date
            is DateAnswer.Ask -> date in day.options
        }
    }

    /** Without the words that name nothing: "Praktikum Basis Data" has the same two as "Basis Data". */
    internal fun namingWords(text: String): List<String> = words(text).filter { it !in GENERAL_WORDS }

    private fun hasName(course: String, title: String): Boolean = namingWords("$course $title").isNotEmpty()

    /**
     * A class that is only called "Jaringan Komputer" is the lecture, just as "Kelas Jarkom" is. "Kelas lab Jarkom" is
     * the practical all the same.
     */
    private fun typeWords(kind: Kind, text: String): List<String> {
        val types = words(text).map { SAME_TYPE[it] ?: it }.filter { it in TYPE_WORDS }
        val isClass = kind == Kind.CLASS || types.isNotEmpty()
        return types.filter { it != "kelas" }.ifEmpty { if (isClass) listOf("kelas") else emptyList() }
    }

    private fun isCovered(words: List<String>, others: List<String>): Boolean =
        found(words, others).size == words.size

    /** The positions of the [words] that also stand in [others], in full or shortened on either side. */
    private fun found(words: List<String>, others: List<String>): Set<Int> {
        val found = mutableSetOf<Int>()
        for (run in runs(words)) {
            if (others.any { isNameFor(it, words.slice(run)) }) found.addAll(run)
        }
        for (i in words.indices) {
            if (runs(others).any { isNameFor(words[i], others.slice(it)) }) found.add(i)
        }
        return found
    }

    /** Every stretch of successive words, as positions. */
    private fun runs(words: List<String>): List<IntRange> =
        words.indices.flatMap { from -> (from..words.lastIndex).map { to -> from..to } }

    private fun isNameFor(word: String, run: List<String>): Boolean = when {
        // "Jaringan" is not short for "Jaringan Nirkabel", although "jaringa" and "n" begin these words.
        run.size > 1 -> word !in run && isShortFor(word, run)
        word.length < 3 -> word == run.first()
        else -> isBeginningOf(word, run.first())
    }

    /** Students shorten "pemrograman" to "pro" or "prog", as if it were "program". */
    private fun isBeginningOf(piece: String, word: String): Boolean =
        word.startsWith(piece) || (word == "pemrograman" && "program".startsWith(piece))

    /** True when [short] is a beginning of each word, glued together: "mobprog" for "mobile programming". */
    private fun isShortFor(short: String, words: List<String>): Boolean {
        if (words.isEmpty()) return short.isEmpty()
        return (1..short.length).any { size ->
            isBeginningOf(short.take(size), words.first()) && isShortFor(short.drop(size), words.drop(1))
        }
    }
}

internal fun words(text: String): List<String> =
    text.lowercase().split(NOT_LETTER_OR_DIGIT).filter { it.isNotEmpty() }
