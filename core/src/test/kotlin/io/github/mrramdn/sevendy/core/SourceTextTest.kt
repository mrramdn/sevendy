package io.github.mrramdn.sevendy.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SourceTextTest {
    /** The words the quote was found at, which is easier to read than a range. */
    private fun found(message: String, quote: String): String? =
        SourceText.find(message, quote)?.let { message.substring(it) }

    private fun marked(message: String, vararg quotes: Quotes): List<String> =
        SourceText.marks(message, quotes.map { Marked(it) }).map { message.substring(it.range) }

    /** The marks with the entry they belong to, and a "?" behind the ones that are not sure. */
    private fun marksOf(message: String, vararg entries: Marked): List<String> =
        SourceText.marks(message, entries.toList())
            .map { "${it.entry} ${message.substring(it.range)}${if (it.isSure) "" else "?"}" }

    @Test
    fun theRangeCoversTheWords() {
        assertEquals(5..15, SourceText.find("Kuis Rabu, 6 Jan ya", "Rabu, 6 Jan"))
    }

    @Test
    fun upperCaseAndWhiteSpaceDoNotMatter() {
        assertEquals("JUMAT\n 9  Januari", found("Kuis JUMAT\n 9  Januari ya", " jumat 9 januari "))
        assertEquals("jam\u00A010", found("Kuis jam\u00A010", "jam 10"))
    }

    @Test
    fun onlyAtWordBorders() {
        assertNull(found("Kuis 19 Januari", "9 Jan"))
        assertNull(found("Kuis 9 Januari", "9 Jan"))
        assertEquals("9 Jan", found("Kuis 19 Januari, bukan 9 Jan.", "9 Jan"))
        assertEquals("(10.00)", found("Kuis(10.00)ya", "(10.00)"))
    }

    @Test
    fun signsInAQuoteAreJustText() {
        assertEquals("R.401 (lt. 4)?", found("Di R.401 (lt. 4)?", "R.401 (lt. 4)?"))
        assertNull(found("Di R2401", "R.401"))
    }

    @Test
    fun whatIsNotThereIsNull() {
        assertNull(found("Kuis besok", "lusa"))
        assertNull(found("Kuis besok", ""))
        assertNull(found("Kuis besok", "  "))
        assertNull(found("", "besok"))
    }

    @Test
    fun marksAreSorted() {
        val message = "Kuis pada jam 10 hari Rabu, semula Senin jam 8"
        assertEquals(
            listOf("Kuis", "jam 10", "Rabu", "Senin jam 8"),
            marked(message, Quotes(title = "Kuis", date = "Rabu", time = "jam 10", old = "Senin jam 8")),
        )
    }

    @Test
    fun marksDoNotOverlap() {
        val message = "Rabu jam 10 kuis, laporan juga"
        assertEquals(
            listOf("Rabu jam 10"),
            marked(message, Quotes(date = "Rabu", time = "Rabu jam 10"), Quotes(date = "Rabu jam", time = "jam 10")),
        )
    }

    @Test
    fun quotesThatAreNotThereGiveNoMarks() {
        assertEquals(emptyList<String>(), marked("Kuis besok", Quotes(date = "lusa")))
    }

    @Test
    fun theSameHourIsMarkedForBothItems() {
        val message = "Kuis Jarkom Rabu jam 10, kuis Basdat Kamis jam 10"
        assertEquals(
            listOf("Rabu jam 10", "Kamis jam 10"),
            marked(message, Quotes(date = "Rabu", time = "jam 10"), Quotes(date = "Kamis", time = "jam 10")),
        )
    }

    @Test
    fun aShortQuoteInsideALongOneDoesNotCutTheMark() {
        val message = "Semula Senin jam 8 pagi di 401, jadi Selasa"
        assertEquals(
            listOf("Senin jam 8 pagi", "Selasa"),
            marked(message, Quotes(date = "Selasa", time = "jam 8", old = "Senin jam 8 pagi")),
        )
    }

    @Test
    fun `all six quotes of an entry are marked`() {
        val message = "Kuis, Rabu, jam 10, Lab 3B, laptop, semula Senin"
        val quotes = Quotes("Kuis", "Rabu", "jam 10", "Lab 3B", "laptop", "Senin")
        assertEquals(listOf("Kuis", "Rabu", "jam 10", "Lab 3B", "laptop", "Senin"), marked(message, quotes))
    }

    @Test
    fun `each entry gets the hour that is close to its other words`() {
        val message = "Senin jam 10 kuis Jarkom, Selasa jam 10 kuis PBO"
        val jarkom = Marked(Quotes(title = "kuis Jarkom", date = "Senin", time = "jam 10"))
        val pbo = Marked(Quotes(title = "kuis PBO", date = "Selasa", time = "jam 10"))
        val expected = listOf(Mark(0..23, 0, true), Mark(26..47, 1, true))
        assertEquals(expected, SourceText.marks(message, listOf(jarkom, pbo)))
    }

    @Test
    fun `without other words the first place counts`() {
        assertEquals(listOf("0 jam 10"), marksOf("jam 10 atau jam 10", Marked(Quotes(time = "jam 10"))))
    }

    @Test
    fun `words that two entries share belong to the first one`() {
        val message = "Rabu jam 10 kuis Jarkom dan tugas PBO"
        val jarkom = Marked(Quotes(title = "kuis Jarkom", date = "Rabu", time = "jam 10"))
        val pbo = Marked(Quotes(title = "tugas PBO", date = "Rabu", time = "jam 10"))
        assertEquals(listOf("0 Rabu jam 10 kuis Jarkom", "1 tugas PBO"), marksOf(message, jarkom, pbo))
        val withoutDay = Marked(Quotes(title = "kuis Jarkom"))
        assertEquals(listOf("1 Rabu jam 10", "0 kuis Jarkom", "1 tugas PBO"), marksOf(message, withoutDay, pbo))
        // Only the words that are taken go, the rest of the quote stays.
        val longer = Marked(Quotes(date = "Rabu jam 10 kuis"))
        assertEquals(listOf("0 Rabu", "1 jam 10 kuis"), marksOf(message, Marked(Quotes(date = "Rabu")), longer))
    }

    @Test
    fun `a field that is still open has a dashed line`() {
        val message = "Kuis Rabu jam 7 di Lab"
        val quotes = Quotes(title = "Kuis", date = "Rabu", time = "jam 7", place = "Lab")
        assertEquals(listOf("0 Kuis Rabu", "0 jam 7?", "0 Lab"), marksOf(message, Marked(quotes, setOf(Field.TIME))))
        val dayAndHour = setOf(Field.DATE, Field.TIME)
        assertEquals(listOf("0 Kuis", "0 Rabu jam 7?", "0 Lab"), marksOf(message, Marked(quotes, dayAndHour)))
    }

    @Test
    fun `marks that overlap are unsure when one of them is`() {
        val message = "Kuis Rabu jam 7"
        val quotes = Quotes(date = "Rabu jam", time = "jam 7")
        assertEquals(listOf("0 Rabu jam 7?"), marksOf(message, Marked(quotes, setOf(Field.TIME))))
    }

    @Test
    fun `the words for the old day are always sure`() {
        val message = "Kuis Senin jam 8 jadi Rabu"
        val marked = Marked(Quotes(title = "Kuis", date = "Rabu", old = "Senin jam 8"), Field.entries.toSet())
        assertEquals(listOf("0 Kuis?", "0 Senin jam 8", "0 Rabu?"), marksOf(message, marked))
    }

    @Test
    fun `an entry without quotes keeps its position`() {
        val marks = marksOf("Kuis Rabu", Marked(Quotes()), Marked(Quotes(date = "Rabu")))
        assertEquals(listOf("1 Rabu"), marks)
    }
}
