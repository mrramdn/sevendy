package io.github.mrramdn.sevendy.core

import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeParseException

/** One found item, ready to be checked on the phone. Nothing is saved before the user has seen it. */
data class Draft(
    val action: Action,
    val kind: Kind,
    val title: String,
    val course: String,
    /** Null when a CHANGE or CANCEL does not mention a (new) day. */
    val date: DateAnswer?,
    /** Set when the message gives a weekday for the (new) day and nothing else, such as "Rabu". */
    val bareWeekday: DayOfWeek?,
    val start: LocalTime?,
    val end: LocalTime?,
    val timeWords: String,
    val oldDate: SaidDate,
    /** The new day is said with the same words as the old one: "Kamis 23.59 jadi Kamis jam 7 pagi". */
    val keepsDay: Boolean,
    val oldStart: LocalTime?,
    val shiftDays: Int,
    val shiftMinutes: Int,
    val place: String,
    val link: String,
    val bring: List<String>,
    val note: String,
    val quotes: Quotes,
    /** Fields the user should look at: Claude was unsure, or its quote is not in the message. */
    val check: Set<Field>,
)

private const val NO_TITLE = "Tanpa judul"
private const val END_OF_DAY = "24:00"
private const val MINUTES_A_DAY = 24 * 60

/** Before this hour, "malam" with the name of a day is the night that ends on the next one. */
private val EARLY_MORNING = LocalTime.of(5, 0)

/** [message] is what Claude read: [CleanText.text], or the text from the picture. */
fun draftOf(item: FoundItem, message: String, sentOn: LocalDate): Draft {
    val title = item.title.trim()
    val course = item.course.trim()
    val start = timeOrNull(item.startTime)
    val end = timeOrNull(item.endTime)
    val oldStart = timeOrNull(item.oldStartTime)
    val timeWords = item.timeWords.trim()
    val place = item.place.trim()
    val bring = item.bring.map { it.trim() }.filter { it.isNotEmpty() }
    val keepsDay = item.action == Action.CHANGE && !item.weekly && !item.date.isEmpty && item.date == item.oldDate

    // Only fields with a value are in here, so an empty field is never marked. "Diundur seminggu" is a value too.
    val quotes = buildMap<Field, String> {
        if (title.isNotEmpty()) put(Field.TITLE, item.quotes.title)
        // Without a new day or hour, asNew makes the old ones those of the entry.
        if (!item.oldDate.isEmpty) put(Field.DATE, item.quotes.old)
        if (oldStart != null) put(Field.TIME, item.quotes.old)
        if (!item.date.isEmpty || item.shiftDays != 0) {
            put(Field.DATE, item.quotes.date.ifEmpty { if (keepsDay) item.quotes.old else "" })
        }
        if (start != null || end != null || timeWords.isNotEmpty() || item.shiftMinutes != 0) {
            put(Field.TIME, item.quotes.time)
        }
        if (place.isNotEmpty()) put(Field.PLACE, item.quotes.place)
        if (bring.isNotEmpty()) put(Field.BRING, item.quotes.bring)
    }
    val check = quotes.keys
        .filter { it in item.unsure || SourceText.find(message, quotes.getValue(it)) == null }
        .toMutableSet()
    if (item.startTime.trim() == END_OF_DAY || item.endTime.trim() == END_OF_DAY) check.add(Field.TIME)
    // "Minggu malam jam 02.00" is Monday already, and "Rabu jam 1 malam" can be either night.
    val dayWords = quotes[Field.DATE]
    if (dayWords != null && start != null && start < EARLY_MORNING && saysNight("$dayWords ${item.quotes.time}")) {
        check.add(Field.DATE)
    }
    if (title.isEmpty() && course.isEmpty()) check.add(Field.TITLE)

    val date = when {
        item.action == Action.NEW -> DateResolver.resolve(item.date, sentOn).plusDays(item.shiftDays.toLong())
        item.date.isEmpty -> null
        else -> DateResolver.resolve(item.date, sentOn)
    }
    if (item.action == Action.NEW) {
        // "H-1" counts from another event in the message, and nobody announces something for a day that has passed.
        val hasPassed = date is DateAnswer.Known && date.date < sentOn
        if (item.shiftDays != 0 || hasPassed) check.add(Field.DATE)
    }

    return Draft(
        action = item.action,
        kind = item.kind,
        title = title.ifEmpty { course.ifEmpty { NO_TITLE } },
        course = course,
        date = date,
        bareWeekday = if (item.date == SaidDate(item.date.weekday)) item.date.weekday.toDayOfWeek() else null,
        start = start,
        end = end,
        timeWords = timeWords,
        oldDate = item.oldDate,
        keepsDay = keepsDay,
        oldStart = oldStart,
        // "Diundur 24 jam" is a day, and an entry without an hour can only be moved by days.
        shiftDays = item.shiftDays + item.shiftMinutes / MINUTES_A_DAY,
        shiftMinutes = item.shiftMinutes % MINUTES_A_DAY,
        place = place,
        link = safeLink(item.link.trim(), message),
        bring = bring,
        note = item.note.trim(),
        quotes = item.quotes,
        check = check,
    )
}

/** The user picked the day, so there is nothing left to check about it. */
fun Draft.withDate(date: LocalDate): Draft =
    copy(date = DateAnswer.Known(date), bareWeekday = null, check = check - Field.DATE)

private val NUMBER = Regex("""\d+""")
private val LETTERS = Regex("""\p{L}+""")
private val PARTS_OF_DAY =
    setOf("pagi", "siang", "sore", "petang", "malam", "malem", "subuh", "dini", "am", "pm")

private fun saysNight(words: String): Boolean =
    LETTERS.findAll(words.lowercase()).any { it.value == "malam" || it.value == "malem" }

/** The hour twelve hours away, when the message leaves morning or evening open: 19.00 for "jam 7". */
val Draft.otherStart: LocalTime?
    get() {
        val hour = start ?: return null
        // "Diundur 2 jam" has a number too, but that one is no hour.
        if (Field.TIME !in check || shiftMinutes != 0) return null
        val number = NUMBER.find(quotes.time)?.value?.toIntOrNull() ?: return null
        val saysPartOfDay = LETTERS.findAll(quotes.time.lowercase()).any { it.value in PARTS_OF_DAY }
        // Nobody writes just "jam 12" for midnight.
        val isTwelve = hour.hour % 12 == 0
        return if (number > 12 || saysPartOfDay || isTwelve) null else hour.plusHours(12)
    }

/** The user picked the hour. The end moves along, and there is nothing left to check about the time. */
fun Draft.withStart(hour: LocalTime): Draft = copy(
    start = hour,
    end = if (start == null) end else end?.plus(Duration.between(start, hour)),
    timeWords = "",
    check = check - Field.TIME,
)

/** True when the day depends on the day of sending: "besok", "Rabu", "tgl 5 bulan depan". */
val FoundItem.countsFromSending: Boolean
    get() = listOf(date, oldDate).any {
        // "Senin" in a timetable is every Monday, whenever it was sent.
        val isEveryWeek = weekly && it == SaidDate(it.weekday)
        !it.isEmpty && !isEveryWeek &&
            (it.day == 0 || it.relative == Relative.THIS_MONTH || it.relative == Relative.NEXT_MONTH)
    }

/** Null while the day is still open. */
fun Draft.toEvent(message: String): Event? {
    val known = date as? DateAnswer.Known ?: return null
    return Event(
        title = title,
        kind = kind,
        course = course,
        date = known.date,
        start = start,
        end = end,
        timeWords = timeWords,
        place = place,
        link = link,
        bring = bring,
        note = note,
        message = message,
        quotes = quotes,
    )
}

/** "24:00" becomes the last minute of the day, because 00:00 would land on the wrong date. */
private fun timeOrNull(text: String): LocalTime? {
    val time = text.trim()
    if (time == END_OF_DAY) return LocalTime.of(23, 59)
    return try {
        LocalTime.parse(time)
    } catch (e: DateTimeParseException) {
        null
    }
}

private val WEB_BEFORE = Regex("https?://$", RegexOption.IGNORE_CASE)

/**
 * A tap opens this link, so it has to be a web address that really stands in the message. It is taken from there,
 * because upper and lower case lead to different pages. Claude may write "https://" where the message does not.
 */
private fun safeLink(link: String, message: String): String {
    // The one with the least behind it, because "s.id/tugas" is also the beginning of "s.id/tugas-a".
    val place = SourceText.findAll(message, link.replace(WEB_SCHEME, ""))
        .minByOrNull { restOfLink(message.substring(it.last + 1)).length } ?: return ""
    val address = message.substring(place) + restOfLink(message.substring(place.last + 1))
    val scheme = WEB_BEFORE.find(message.substring(0, place.first))?.value.orEmpty()
    return webAddress(scheme, address).orEmpty()
}

/** The end of a link that Claude cut short: "zoom.us/j/1" without its "?pwd=x" leads to a different page. */
private fun restOfLink(after: String): String {
    val rest = after
        .takeWhile { it.isLetterOrDigit() || it in "-._~/?#&=%+@:" }
        .dropLastWhile { !it.isLetterOrDigit() && it != '/' }
    // "s.id/absen.Jangan lupa" is a link with the next sentence stuck to it.
    return if (rest.startsWith('.') || rest.startsWith(':')) "" else rest
}
