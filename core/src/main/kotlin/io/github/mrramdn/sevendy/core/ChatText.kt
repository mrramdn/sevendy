package io.github.mrramdn.sevendy.core

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** Until then, "besok" in a message was usually said the day before. */
internal val END_OF_NIGHT: LocalTime = LocalTime.of(4, 0)

/**
 * One copied message. [sentOn] is the day in its WhatsApp header, or null when it has none. [isFromNight]: the hour in
 * the header is before [END_OF_NIGHT], so "besok" may count from the day before.
 */
data class ChatMessage(val text: String, val sentOn: LocalDate?, val isFromNight: Boolean = false)

/** What was pasted, without the things WhatsApp adds to it. [writtenOn] is only there for a note: the day of that. */
data class CleanText(val messages: List<ChatMessage>, val writtenOn: LocalDate? = null) {

    /** What Claude reads, and where its quotes are looked up. */
    val text: String = messages.joinToString("\n") { it.text }

    /** The day the words of [item] were sent, or null when no header tells. */
    fun sentOn(item: FoundItem): LocalDate? = messageOf(item)?.sentOn

    /**
     * "Besok" in one message is another day than "besok" in a reply two days later, so an item counts from the message
     * with its day and most of its other words.
     */
    internal fun messageOf(item: FoundItem): ChatMessage? {
        val quotes = with(item.quotes) { listOf(title, date, time, place, bring, old) }
        // "Kelas besok kosong" names only the day it had, and "diundur seminggu" is a date quote without a day.
        val day = if (item.date.isEmpty && !item.oldDate.isEmpty) item.quotes.old else item.quotes.date
        val byWords = compareBy<ChatMessage>(
            { SourceText.find(it.text, day) != null },
            { message -> quotes.count { SourceText.find(message.text, it) != null } },
        )
        // The last one when they are equal, because a later message says what holds now.
        return messages.sortedWith(byWords).lastOrNull()
    }

    /**
     * A note goes on after it was searched, and is then searched again. True when these [quotes] were in it already the
     * last time: in [earlier], the text of an entry that was saved at [savedAt]. In another note the same words are
     * news.
     */
    internal fun hasSaid(quotes: Quotes, earlier: String, savedAt: LocalDateTime?): Boolean {
        if (writtenOn == null || savedAt == null || savedAt.toLocalDate() < writtenOn) return false
        val said = with(quotes) { listOf(title, date, time, place, bring, old) }.filter { it.isNotBlank() }
        return said.isNotEmpty() && said.all { SourceText.find(earlier, it) != null } && goesOnAfter(earlier)
    }

    /**
     * Whether most lines of [earlier] are still here. The first one is not counted when both have it: that can be the
     * course, and all notes of a course have that.
     */
    private fun goesOnAfter(earlier: String): Boolean {
        val first = text.substringBefore('\n')
        val lines = earlier.lines().filterIndexed { index, line -> line.isNotBlank() && (index > 0 || line != first) }
        return lines.isEmpty() || lines.count { it in text } * 2 > lines.size
    }
}

/** Takes away what WhatsApp adds to copied messages and keeps the day they were sent. */
object ChatText {
    private val INVISIBLE = Regex("""[\u200B-\u200F\u202A-\u202E\u2060-\u2069\uFEFF]""")
    private val NO_BREAK_SPACE = Regex("""[\u00A0\u2007\u202F]""")

    private const val DATE = """(\d{1,2})/(\d{1,2})(?:/(\d{4}|\d{2}))?"""
    private val HOUR = Regex("""(\d{1,2})[.:]\d{2}(?:[.:]\d{2})?(?: ?([AP])M)?""", RegexOption.IGNORE_CASE)
    private const val TIME = """\d{1,2}[.:]\d{2}(?:[.:]\d{2})?(?: ?[AP]M)?"""

    /**
     * "[4/1 10.32] Budi: ", "[04/01/27 10.32.15] Budi: " or "[1/4, 10:32 AM] Budi: " from a phone, and
     * "[10.32, 4/1/2027] Budi: " from WhatsApp on a computer. The name ends at a colon with a space behind it, because
     * "Rina :)" is a name too.
     */
    private val HEADERS = listOf("$DATE,? $TIME", "$TIME, $DATE").map {
        Regex("""\[$it\] [^\n]+?:(?: |$)""", RegexOption.IGNORE_CASE)
    }

    private val CODE = Regex("""```([\s\S]+?)```""")
    private val BOLD = Regex("""(?<![\p{L}\p{N}*])\*(?=\S)([^*\n]+)(?<=\S)\*(?![\p{L}\p{N}*])""")

    /** Stricter than bold about what stands around it, because links are full of underscores. */
    private val ITALIC = Regex("""(?<![^\s("':*~])_(?=\S)([^_\n]+)(?<=\S)_(?![^\s)"'.,:;!?*~])""")
    private val EMPTY_LINES = Regex("""\n\s*\n""")

    /** Nobody copies an older message. "[11/1 08.00] Jarkom: Ruang 401" on 4 January is a line of a timetable. */
    private const val MONTHS_BACK = 6L

    private class Header(val sentOn: LocalDate, val isFromNight: Boolean, val end: Int)

    /**
     * [writtenOn] is the day of a note. "Besok" in it counts from there, except in a message that was pasted into it
     * and has a day of its own.
     */
    fun clean(raw: String, today: LocalDate, writtenOn: LocalDate? = null): CleanText {
        val lines = raw.replace(INVISIBLE, "").replace(NO_BREAK_SPACE, " ").replace("\r\n", "\n").split("\n")
        val parts = mutableListOf<Pair<Header?, MutableList<String>>>()
        for (line in lines) {
            val header = headerOf(line, today)
            if (header != null || parts.isEmpty()) parts.add(header to mutableListOf())
            parts.last().second.add(line.substring(header?.end ?: 0))
        }
        val messages = parts.map { (header, own) ->
            val sentOn = header?.sentOn ?: writtenOn
            ChatMessage(withoutMarks(own.joinToString("\n")), sentOn, header?.isFromNight == true)
        }
        return CleanText(messages.filter { it.text.isNotEmpty() }, writtenOn)
    }

    /**
     * What stands in front of a line. A message that was copied into the group has its own header behind the first one.
     * Its words come from there, so the last header counts.
     */
    private fun headerOf(line: String, today: LocalDate): Header? {
        var found: Header? = null
        while (true) {
            val next = HEADERS.firstNotNullOfOrNull { it.matchAt(line, found?.end ?: 0) } ?: return found
            val sentOn = dayIn(next, today) ?: return found
            found = Header(sentOn, isFromNight(next.value), next.range.last + 1)
        }
    }

    private fun isFromNight(header: String): Boolean {
        val (hour, half) = checkNotNull(HOUR.find(header)).destructured
        val hours = when (half.uppercase()) {
            "" -> hour.toInt()
            "A" -> hour.toInt() % 12
            else -> hour.toInt() % 12 + 12
        }
        return hours < END_OF_NIGHT.hour
    }

    /**
     * The day in a header, or null when this is no header. Messages are copied soon after they were sent, so of all
     * ways to read the date the latest one that is not in the future counts.
     */
    private fun dayIn(header: MatchResult, today: LocalDate): LocalDate? {
        val (first, second, year) = header.destructured
        // Some phones write the month first, but none of those writes the hour with a full stop.
        val dayFirst = '.' in header.value.substringBefore(']')
        val years = when (year.length) {
            0 -> listOf(today.year - 1, today.year)
            2 -> listOf(2000 + year.toInt())
            else -> listOf(year.toInt())
        }
        val readings = years.flatMap {
            val monthFirst = if (dayFirst) null else dateOrNull(it, first.toInt(), second.toInt())
            listOfNotNull(dateOrNull(it, second.toInt(), first.toInt()), monthFirst)
        }
        return readings.filter { it <= today && it > today.minusMonths(MONTHS_BACK) }.maxOrNull()
    }

    private fun withoutMarks(text: String): String = text
        .replace(CODE, "$1")
        .replace(BOLD, "$1")
        .replace(ITALIC, "$1")
        .replace(EMPTY_LINES, "\n\n")
        .trim()
}
