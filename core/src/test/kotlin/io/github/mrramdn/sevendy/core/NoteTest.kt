package io.github.mrramdn.sevendy.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NoteTest {

    @Test
    fun `the first line is the title`() {
        val note = Note(text = "\n  ERD \n\nentitas\n- atribut\n", date = feb(1))
        assertEquals("ERD", note.title)
        assertEquals("entitas - atribut", note.excerpt().text)
        assertEquals("" to "", Note(text = " \n", date = feb(1)).let { it.title to it.excerpt().text })
    }

    @Test
    fun `a search finds every word in the text or in the name of the course`() {
        val erd = Note(1, "ERD\nkardinalitas satu ke banyak", "Basis Data", feb(1))
        val mean = Note(2, "Rata-rata dan median", "Statistika", feb(1))
        val shop = Note(3, "Beli map dan data kuota", date = feb(2))
        val notes = listOf(erd, mean, shop)

        assertEquals(notes, notes.search("  "))
        assertEquals(listOf(erd), notes.search("Kardinal"))
        assertEquals(listOf(erd, shop), notes.search("data"))
        assertEquals(listOf(erd), notes.search("banyak basis"))
        assertEquals(emptyList<Note>(), notes.search("erd median"))
    }

    @Test
    fun `a class has the note of its course and its day`() {
        val old = Note(1, "Normalisasi", "Basis Data", jan(25))
        val erd = Note(2, "ERD", "Basis Data", feb(1))
        val notes = listOf(erd, old)
        assertEquals(old, notes.about("Basis Data", jan(25)))
        assertNull(notes.about("Basis Data", feb(8)))
        assertNull(notes.about("Statistika", feb(1)))
    }

    private val hypothesis = Note(
        1, "Bab 4: uji hipotesis\nH0 ditolak kalau p < 0,05.\n\nKuis minggu depan, bab 3 dan 4, boleh bawa kalkulator.",
        "Statistika", feb(1),
    )

    /** What stands in semibold in a list. */
    private fun Note.found(search: String) = excerpt(search).run { found.map { text.substring(it) } }

    @Test
    fun `a list shows what comes after the title`() {
        assertEquals(
            Excerpt("H0 ditolak kalau p < 0,05. Kuis minggu depan, bab 3 dan 4, boleh bawa kalkulator."),
            hypothesis.excerpt(),
        )
        assertEquals("", Note(text = "Beli map", date = feb(1)).excerpt().text)
        assertEquals(300, Note(text = "ERD\n" + "entitas ".repeat(5_000), date = feb(1)).excerpt().text.length)
    }

    @Test
    fun `a note that was found further down shows the line where it was found`() {
        assertEquals(
            "Kuis minggu depan, bab 3 dan 4, boleh bawa kalkulator.", hypothesis.excerpt("kuis").text,
        )
        assertEquals(listOf("Kuis", "minggu"), hypothesis.found("minggu KUIS"))
        // Of several lines the one with most of the words.
        val exam = Note(text = "UTS\nbab 1 sampai 5\nbab 4 dibuka, bawa kalkulator", date = feb(1))
        assertEquals("bab 4 dibuka, bawa kalkulator", exam.excerpt("bab kalkulator").text)
    }

    @Test
    fun `a word that the title or the course has already leaves the beginning in sight`() {
        assertEquals(hypothesis.excerpt().text, hypothesis.excerpt("hipotesis").text)
        assertEquals(hypothesis.excerpt().text, hypothesis.excerpt("statistika bab").text)
        assertEquals(listOf("bab"), hypothesis.found("statistika bab"))
        assertEquals("Kuis minggu depan", hypothesis.excerpt("statistika kuis").text.take(17))
    }

    @Test
    fun `a word at the end of a long line comes with the words before it`() {
        val long = Note(text = "Catatan\n" + "kata ".repeat(200) + "lalu bawa kalkulator dan map", date = feb(1))
        assertEquals("… kata lalu bawa kalkulator dan map", long.excerpt("kalkulator").text)
        assertEquals(listOf("kalkulator"), long.found("kalkulator"))
        val link = Note(text = "Tautan\nhttps://kampus.example/" + "a".repeat(60) + "kuis", date = feb(1))
        assertEquals(listOf("kuis"), link.found("kuis"))
    }

    @Test
    fun `signs in a search are looked for as they are`() {
        assertEquals(listOf("<", "0,05."), hypothesis.found("0,05. <").sorted().reversed())
        assertEquals(emptyList<String>(), hypothesis.found("(.*"))
    }

    @Test
    fun `the title ends at the end of the first line that says something`() {
        assertEquals(3, endOfTitle("ERD\nentitas\n"))
        assertEquals(3, endOfTitle("ERD"))
        assertEquals(6, endOfTitle("\n \nERD\nentitas"))
        assertEquals(2, endOfTitle("\n\n"))
        assertEquals(0, endOfTitle(""))
    }

    @Test
    fun `Claude reads the course above the note`() {
        val note = Note(text = "Kuis bab 3", course = "Statistika", date = feb(1))
        assertEquals("Statistika\nKuis bab 3", note.asMessage)
        assertEquals("Beli map", Note(text = "Beli map", date = feb(1)).asMessage)
    }
}
