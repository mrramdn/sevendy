package io.github.mrramdn.sevendy.core

/** What to mark for one entry. [unsure] are the fields the user still has to settle or look at. */
data class Marked(val quotes: Quotes, val unsure: Set<Field> = emptySet())

/** A stretch of the message. [entry] is the position in the list that was given, [isSure] false for a dashed line. */
data class Mark(val range: IntRange, val entry: Int, val isSure: Boolean)

/** Finds Claude's quotes back in the message, to mark them and to see that they are not made up. */
object SourceText {
    private const val SPACE = """[\s\p{Z}]+"""
    private val WORD = Regex("""[^\s\p{Z}]+""")

    /** Any place except between two letters or digits: "9 Jan" must not be found inside "19 Januari". */
    private const val BORDER = """(?:(?<![\p{L}\p{N}])|(?![\p{L}\p{N}]))"""

    /**
     * Where [quote] stands in [message], ignoring upper case and white space differences.
     * Null when it is not there.
     */
    fun find(message: String, quote: String): IntRange? = findAll(message, quote).firstOrNull()

    /** Every place where [quote] stands, in order. */
    fun findAll(message: String, quote: String): List<IntRange> {
        if (quote.isBlank()) return emptyList()
        val words = quote.trim().split(Regex(SPACE)).joinToString(SPACE) { Regex.escape(it) }
        return Regex(BORDER + words + BORDER, RegexOption.IGNORE_CASE).findAll(message).map { it.range }.toList()
    }

    /** The words that became part of an entry, sorted, without overlaps. */
    fun marks(message: String, entries: List<Marked>): List<Mark> {
        val marks = mutableListOf<Mark>()
        entries.forEachIndexed { entry, marked ->
            val quoted = places(message, marked.quotes)
                .map { (place, field) -> Mark(place, entry, isSure = field == null || field !in marked.unsure) }
            val words = join(quoted) { before, after -> after.range.first <= before.range.last }
                .flatMap { mark -> wordsIn(message, mark.range).map { mark.copy(range = it) } }
                // A word can be marked for one entry only, so what two of them share stays with the first.
                .filter { word -> marks.none { distance(it.range, word.range) == 0 } }
            marks += join(words) { before, after ->
                before.isSure == after.isSure &&
                    message.substring(before.range.last + 1, after.range.first).isBlank()
            }
        }
        return marks.sortedBy { it.range.first }
    }

    /**
     * The one place that counts for each quote of an entry, with its field. The words for the old day have no field. In
     * "Senin jam 10 kuis Jarkom, Selasa jam 10 kuis PBO" each quiz has the "jam 10" that is close to its other words.
     */
    private fun places(message: String, quotes: Quotes): List<Pair<IntRange, Field?>> {
        val fields = with(quotes) {
            listOf(
                title to Field.TITLE, date to Field.DATE, time to Field.TIME, place to Field.PLACE,
                bring to Field.BRING, old to null,
            )
        }
        val found = fields.map { (quote, field) -> findAll(message, quote) to field }.filter { it.first.isNotEmpty() }
        val certain = found.filter { it.first.size == 1 }.map { it.first.single() }
        return found.map { (places, field) -> places.minBy { place -> certain.sumOf { distance(place, it) } } to field }
    }

    /** How many characters apart, 0 when they overlap. */
    private fun distance(a: IntRange, b: IntRange): Int = maxOf(0, a.first - b.last, b.first - a.last)

    private fun wordsIn(message: String, range: IntRange): List<IntRange> =
        WORD.findAll(message.substring(range))
            .map { range.first + it.range.first..range.first + it.range.last }
            .toList()

    /** Makes one mark of those that [belong] together. It is sure only when all of them are. */
    private fun join(marks: List<Mark>, belong: (Mark, Mark) -> Boolean): List<Mark> {
        val joined = mutableListOf<Mark>()
        for (mark in marks.sortedBy { it.range.first }) {
            val last = joined.lastOrNull()
            if (last != null && belong(last, mark)) {
                val range = last.range.first..maxOf(last.range.last, mark.range.last)
                joined[joined.lastIndex] = last.copy(range = range, isSure = last.isSure && mark.isSure)
            } else {
                joined.add(mark)
            }
        }
        return joined
    }
}
