@file:UseSerializers(DateAsText::class)

package io.github.mrramdn.sevendy.core

import java.time.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers

/** Something that the user wrote down, during a lecture or at another moment. */
@Serializable
data class Note(
    val id: Long = 0,
    /** As it was typed. The first line is the title. */
    val text: String,
    /** The name of the course it belongs to. Empty when it belongs to none. */
    val course: String = "",
    /** The day of the lecture it is about, or else the day on which it was begun. */
    val date: LocalDate,
) {
    val title: String get() = lines.firstOrNull().orEmpty()

    /** What Claude reads. The name of the course tells what "kuis minggu depan" is about. */
    val asMessage: String get() = if (course.isEmpty()) text else "$course\n$text"

    internal val lines: List<String> get() = text.lines().map { it.trim() }.filter { it.isNotEmpty() }

    companion object {
        /** More than twenty pages. Android cannot read a row of two megabytes back from the database. */
        const val MOST_LETTERS = 50_000
    }
}

/** So much of the text is enough for a list, also on a tablet. */
private const val EXCERPT = 300

/** A word that was found after so many letters could be cut off in a list, on a small phone with large text. */
private const val IN_SIGHT = 40

/** What then still stands in front of it. */
private const val BEFORE_FOUND = 20

private val SPACES = Regex("""\s+""")

/** What a list shows of a note below its title, in one line. [found] is what was searched for in it. */
data class Excerpt(val text: String, val found: List<IntRange> = emptyList())

/** The note about the lecture of [course] on [day]. The last one, when there are more. */
fun List<Note>.about(course: String, day: LocalDate): Note? = find { it.course == course && it.date == day }

/** The notes with all [words] in them or in the name of their course, in any order. All notes without a word. */
fun List<Note>.search(words: String): List<Note> {
    val wanted = wordsIn(words)
    return filter { note ->
        val all = "${note.course}\n${note.text}".lowercase()
        wanted.all { it in all }
    }
}

private fun wordsIn(search: String): List<String> = search.lowercase().split(SPACES).filter { it.isNotEmpty() }

/** Every place in [text] of the words in [search]. */
fun placesOf(search: String, text: String): List<IntRange> = wordsIn(search).distinct()
    .flatMap { Regex(Regex.escape(it), RegexOption.IGNORE_CASE).findAll(text) }
    .map { it.range }
    .sortedBy { it.first }

/**
 * What comes after the title. When the words in [search] are not all in the title or in the course, it begins with the
 * line that has most of the others, so that it is in sight why the note was found.
 */
fun Note.excerpt(search: String = ""): Excerpt {
    val lines = lines.drop(1)
    val others = wordsIn(search).filter { !"$course\n$title".contains(it, ignoreCase = true) }
    val best = lines.indices.maxByOrNull { index -> others.count { lines[index].contains(it, ignoreCase = true) } }
    val text = lines.drop(best ?: 0).joinToString(" ")
    val first = others.map { text.indexOf(it, ignoreCase = true) }.filter { it >= 0 }.minOrNull() ?: 0
    // From the beginning of a word, unless that is a very long one.
    val from = (text.indexOf(' ', first - BEFORE_FOUND) + 1).takeIf { it in 1..first } ?: (first - BEFORE_FOUND)
    val shown = if (first <= IN_SIGHT) text else "… " + text.drop(from)
    return shown.take(EXCERPT).let { Excerpt(it, placesOf(search, it)) }
}

/** Where the title ends in the [text] of a note that is being written. Empty lines above it belong to it. */
fun endOfTitle(text: CharSequence): Int {
    val begin = text.indexOfFirst { !it.isWhitespace() }
    val end = if (begin < 0) -1 else text.indexOf('\n', begin)
    return if (end < 0) text.length else end
}
