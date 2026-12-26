package io.github.mrramdn.sevendy.core

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChatTextTest {
    private val today = LocalDate.of(2027, 1, 4)

    private fun check(text: String, sentOn: LocalDate?, raw: String) {
        assertEquals(listOf(ChatMessage(text, sentOn)), ChatText.clean(raw, today).messages)
    }

    private fun checkText(text: String, raw: String) = check(text, null, raw)

    private fun january(day: Int): LocalDate = LocalDate.of(2027, 1, day)

    @Test
    fun everyHeaderShape() {
        check("Kuis besok", today, "[4/1 10.32] Budi: Kuis besok")
        check("Kuis besok", today, "[04/01/27 10.32.15] Budi: Kuis besok")
        check("Kuis besok", today, "[04/01/2027 10.32] Budi: Kuis besok")
        check("Kuis besok", today, "[1/4, 10:32 AM] Budi: Kuis besok")
        check("Kuis besok", today, "[1/4/27, 10:32\u202FPM] Budi: Kuis besok")
        check("Kuis besok", today, "[10.32, 4/1/2027] Budi: Kuis besok")
        check("Kuis besok", today, "[10:32 AM, 1/4/2027] Budi: Kuis besok")
        check("Kuis besok", today, "[4/1/27, 10:32:15\u202Fam] Budi: Kuis besok")
        check("Kuis besok", today, "[4/1 10.32] Budi:\nKuis besok")
    }

    @Test
    fun phoneNumberAsName() {
        val sentOn = LocalDate.of(2027, 1, 3)
        check("Kuis besok", sentOn, "[3/1 21.05] +62 812-3456-7890: Kuis besok")
        check("Kuis besok", sentOn, "[3/1 21.05] \u202A+62\u00A0812\u20113456\u20117890\u202C: Kuis besok")
    }

    @Test
    fun aNameMayHaveAColonInIt() {
        check("Kuis besok", january(3), "[3/1 21.05] Rina :): Kuis besok")
        check("Kuis besok", january(3), "[3/1 21.05] PJ:Rina: Kuis besok")
    }

    @Test
    fun everyMessageKeepsItsOwnDay() {
        val raw = "Dari grup sebelah\n[2/1 21.05] Budi: *Kuis* besok\n[3/1 07.10] Ani: Ruang 401\nbawa laptop\n"
        val clean = ChatText.clean(raw, today)
        val messages = listOf(
            ChatMessage("Dari grup sebelah", null),
            ChatMessage("Kuis besok", january(2)),
            ChatMessage("Ruang 401\nbawa laptop", january(3)),
        )
        assertEquals(messages, clean.messages)
        assertEquals("Dari grup sebelah\nKuis besok\nRuang 401\nbawa laptop", clean.text)
    }

    @Test
    fun aCopiedMessageInsideACopiedMessageHasTheDayOfTheFirstSender() {
        val phone = "[3/1 21.05] Ani: "
        val computer = "[21.05, 3/1/2027] Ani: "
        check("Kuis besok", january(3), "[4/1 10.32] Budi: ${phone}Kuis besok")
        check("Kuis besok", january(3), "[4/1 10.32] Budi: ${computer}Kuis besok")
        check("Kuis besok", january(3), "[10.32, 4/1/2027] Budi: ${phone}Kuis besok")
    }

    @Test
    fun anItemCountsFromTheMessageWithItsWords() {
        val clean = ChatText.clean(
            "[2/1 21.05] Budi: Kuis Jarkom besok di 401\n[4/1 07.10] Ani: Kuis Basdat besok jam 10\n",
            today,
        )
        fun sentOn(quotes: Quotes): LocalDate? = clean.sentOn(FoundItem(quotes = quotes))

        // "besok" stands in both, so the other words decide.
        assertEquals(january(2), sentOn(Quotes(title = "Kuis Jarkom", date = "besok", place = "401")))
        assertEquals(today, sentOn(Quotes(title = "Kuis Basdat", date = "besok", time = "jam 10")))
        // The words for the day count more than all the others.
        assertEquals(today, sentOn(Quotes(title = "Kuis Jarkom", date = "besok jam 10", place = "401")))
        // The last message holds when nothing decides.
        assertEquals(today, sentOn(Quotes(date = "besok")))
        assertEquals(today, sentOn(Quotes()))
        assertNull(ChatText.clean("Kuis besok", today).sentOn(FoundItem()))
        assertNull(ChatText.clean("", today).sentOn(FoundItem()))
    }

    @Test
    fun theLatestReadingOfAHeaderCounts() {
        fun sentOn(raw: String): LocalDate? = ChatText.clean(raw, LocalDate.of(2027, 3, 10)).messages.single().sentOn

        assertEquals(LocalDate.of(2027, 3, 2), sentOn("[3/2, 10:32 AM] Budi: Kuis"))
        assertEquals(LocalDate.of(2027, 3, 9), sentOn("[9/3 10.32] Budi: Kuis"))
        // With a full stop in the hour it is an Indonesian phone, and that writes the day first.
        assertEquals(LocalDate.of(2027, 2, 3), sentOn("[3/2 10.32] Budi: Kuis"))
        check("Kuis", LocalDate.of(2026, 11, 13), "[11/13/26, 10:32 AM] Budi: Kuis")
        check("Kuis", LocalDate.of(2026, 12, 11), "[11/12/26, 10:32 AM] Budi: Kuis")
    }

    @Test
    fun aHeaderWithoutYearIsNeverInTheFuture() {
        check("Kuis", LocalDate.of(2026, 12, 28), "[28/12 10.32] Budi: Kuis")
        check("Kuis", LocalDate.of(2026, 12, 5), "[5/12 10.32] Budi: Kuis")
    }

    @Test
    fun aLineOfATimetableIsNotAHeader() {
        checkText("[11/1 08.00] Jarkom: Ruang 401", "[11/1 08.00] Jarkom: Ruang 401")
        checkText("[11/01/27 08.00] Jarkom: Ruang 401", "[11/01/27 08.00] Jarkom: Ruang 401")
        // Half a year back it is still taken for a message, further back it is not.
        check("Kuis", LocalDate.of(2026, 7, 5), "[5/7 10.32] Budi: Kuis")
        checkText("[4/7 10.32] Budi: Kuis", "[4/7 10.32] Budi: Kuis")
        check("[11/1 08.00] Jarkom: Ruang 401", today, "[4/1 10.32] Budi: [11/1 08.00] Jarkom: Ruang 401")
    }

    @Test
    fun onlyRealHeadersAreRemoved() {
        checkText("Kuis [4/1 10.32] Budi: oke", "Kuis [4/1 10.32] Budi: oke")
        checkText("[4/1 10.32] Kuis jam 10:00 di 401", "[4/1 10.32] Kuis jam 10:00 di 401")
        checkText("Catatan: kuis besok", "Catatan: kuis besok")
    }

    @Test
    fun invisibleCharactersAndLineEnds() {
        checkText("Kuis besok", "\u200E\uFEFFKuis\u00A0be\u200Bsok\u2069 ")
        checkText("Kuis besok jam 10", "Kuis\u2007besok\u202Fjam 10")
        checkText("a\n\nb\nc", "\r\na\r\n\r\n\r\n  \r\nb\r\nc\r\n")
    }

    @Test
    fun marksAroundWordsGo() {
        checkText("Kuis di Ruang 401 bawa KTM", "*Kuis* di _Ruang 401_ ```bawa KTM```")
        checkText("Kuis dan UTS", "_*Kuis*_ dan *_UTS_*")
        checkText("Senin/Selasa (cek).", "Senin/*Selasa* (_cek_).")
        check("Kuis besok", today, "[4/1 10.32] Budi: *Kuis* besok")
    }

    @Test
    fun struckTextKeepsItsMarks() {
        checkText("~Senin~ Selasa", "~Senin~ *Selasa*")
    }

    @Test
    fun otherStarsAndUnderscoresStay() {
        checkText("https://s.id/_abc_/a_b_c", "https://s.id/_abc_/a_b_c")
        checkText("file_kuis_1 3*4*5", "file_kuis_1 3*4*5")
        checkText("* satu\n* dua", "* satu\n* dua")
    }

    @Test
    fun aChangeCountsFromTheMessageWithTheDayItHad() {
        val clean = ChatText.clean(
            "[2/1 19.00] Ani: Kelas Jarkom besok pindah ya, jamnya nyusul\n[3/1 06.30] Ani: Jam 13.00 di Ruang 402\n",
            today,
        )
        val tomorrow = SaidDate(relative = Relative.TOMORROW)
        val quotes = Quotes(title = "Kelas Jarkom", time = "Jam 13.00", place = "Ruang 402", old = "besok")
        assertEquals(january(2), clean.sentOn(FoundItem(Action.CHANGE, oldDate = tomorrow, quotes = quotes)))

        // The words for a distance are no day, so the message with "besok" still counts.
        val later = ChatText.clean("[2/1 19.00] Ani: Besok jadi kuis?\n[3/1 06.30] Bu Rina: Diundur seminggu ya", today)
        val distance = Quotes(title = "kuis", date = "Diundur seminggu", old = "Besok")
        val item = FoundItem(Action.CHANGE, oldDate = tomorrow, shiftDays = 7, quotes = distance)
        assertEquals(january(2), later.sentOn(item))
    }

    @Test
    fun aFullStopInTheNameSaysNothingAboutTheDate() {
        val clean = ChatText.clean("[3/2, 10:32 AM] Bu Rina S.Kom.: Kuis", LocalDate.of(2027, 3, 10))
        assertEquals(LocalDate.of(2027, 3, 2), clean.messages.single().sentOn)
    }

    @Test
    fun anEmptyMessageGoes() {
        check("Kuis", today, "[4/1 10.32] Budi: \n[4/1 10.33] Budi: Kuis")
    }

    @Test
    fun `an hour before four is from the night`() {
        val headers = mapOf(
            "[5/1 00.15]" to true, "[03.59, 5/1/2027]" to true, "[1/5, 12:15 AM]" to true, "[1/5, 3:59 AM]" to true,
            "[5/1 04.00]" to false, "[1/5, 12:15 PM]" to false, "[1/5, 3:59 PM]" to false,
            "[05/01/27 23.01.15]" to false,
        )
        for ((header, isFromNight) in headers) {
            val message = ChatText.clean("$header Budi 01.00: Kuis besok", LocalDate.of(2027, 1, 6)).messages.single()
            assertEquals(header, isFromNight, message.isFromNight)
        }
    }
}
