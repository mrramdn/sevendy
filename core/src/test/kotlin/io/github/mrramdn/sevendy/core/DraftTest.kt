package io.github.mrramdn.sevendy.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DraftTest {
    /** 4 January 2027, a Monday. */
    private val monday = LocalDate.of(2027, 1, 4)

    private val message = "Kuis Jarkom Rabu jam 10.00 di Ruang 401, bawa laptop. Zoom: zoom.us/j/123"

    private val quiz = FoundItem(
        kind = Kind.EXAM,
        title = "Kuis Jarkom",
        course = "Jarkom",
        date = SaidDate(weekday = SaidWeekday.WEDNESDAY),
        startTime = "10:00",
        place = "Ruang 401",
        link = "zoom.us/j/123",
        bring = listOf("laptop"),
        quotes = Quotes(
            title = "Kuis Jarkom",
            date = "Rabu",
            time = "jam 10.00",
            place = "Ruang 401",
            bring = "bawa laptop",
        ),
    )

    private fun read(item: FoundItem): Draft = draftOf(item, message, monday)

    @Test
    fun everythingInTheMessageNeedsNoCheck() {
        val draft = read(quiz)
        assertEquals(DateAnswer.Known(LocalDate.of(2027, 1, 6)), draft.date)
        assertEquals(LocalTime.of(10, 0), draft.start)
        assertNull(draft.end)
        assertEquals(listOf("laptop"), draft.bring)
        assertEquals(emptySet<Field>(), draft.check)
    }

    @Test
    fun aQuoteThatIsNotInTheMessageIsChecked() {
        val quotes = quiz.quotes.copy(place = "Ruang 402", date = "")
        assertEquals(setOf(Field.PLACE, Field.DATE), read(quiz.copy(quotes = quotes)).check)
    }

    @Test
    fun whatClaudeIsUnsureAboutIsChecked() {
        assertEquals(setOf(Field.TIME), read(quiz.copy(unsure = listOf(Field.TIME))).check)
    }

    @Test
    fun anEmptyFieldIsNeverChecked() {
        val item = FoundItem(title = "Kuis Jarkom", quotes = Quotes(title = "Kuis Jarkom"), unsure = Field.entries)
        assertEquals(setOf(Field.TITLE), read(item).check)
        assertEquals(emptySet<Field>(), read(item.copy(unsure = emptyList())).check)
    }

    @Test
    fun timesThatDoNotParseAreEmpty() {
        val draft = read(quiz.copy(startTime = "25:00", endTime = "jam 10", oldStartTime = "9.30"))
        assertNull(draft.start)
        assertNull(draft.end)
        assertNull(draft.oldStart)
        assertEquals(emptySet<Field>(), draft.check)
    }

    @Test
    fun midnightAsTwentyFourBecomesTheLastMinute() {
        val draft = read(quiz.copy(startTime = "24:00"))
        assertEquals(LocalTime.of(23, 59), draft.start)
        assertEquals(setOf(Field.TIME), draft.check)
    }

    @Test
    fun `an hour after midnight said with malam leaves the day to be checked`() {
        fun check(start: String, day: String, hour: String): Set<Field> {
            val quotes = Quotes(title = "Nobar", date = day, time = hour)
            val item = FoundItem(
                title = "Nobar", date = SaidDate(weekday = SaidWeekday.SUNDAY), startTime = start, quotes = quotes,
            )
            return draftOf(item, "Nobar $day $hour", monday).check
        }

        assertEquals(setOf(Field.DATE), check("02:00", "Minggu malam", "jam 02.00"))
        assertEquals(setOf(Field.DATE), check("00:00", "Minggu Malem", "jam 00.00"))
        assertEquals(setOf(Field.DATE), check("01:00", "Minggu", "jam 1 malam"))
        assertEquals(emptySet<Field>(), check("19:00", "Minggu malam", "jam 7"))
        assertEquals(emptySet<Field>(), check("03:00", "Minggu", "jam 3 dini hari"))

        // A change of the hour only has its day in the old date.
        val change = FoundItem(
            action = Action.CHANGE, title = "Nobar", oldDate = SaidDate(weekday = SaidWeekday.SUNDAY),
            startTime = "01:00", quotes = Quotes(title = "Nobar", time = "jam 01.00", old = "Minggu malam"),
        )
        assertEquals(setOf(Field.DATE), draftOf(change, "Nobar Minggu malam jadi jam 01.00", monday).check)
    }

    @Test
    fun aTimeInWordsNeedsItsQuoteToo() {
        val item = quiz.copy(startTime = "", timeWords = " ba'da Isya ", quotes = quiz.quotes.copy(time = "ba'da Isya"))
        assertEquals("ba'da Isya", read(item).timeWords)
        assertEquals(setOf(Field.TIME), read(item).check)
    }

    @Test
    fun onlyAWebAddressFromTheMessageSurvives() {
        fun link(link: String, message: String): String = draftOf(FoundItem(link = link), message, monday).link

        assertEquals("https://zoom.us/j/123", link("zoom.us/j/123", "Zoom: zoom.us/j/123"))
        assertEquals("https://s.id/a_b", link(" https://s.id/a_b ", "Isi https://s.id/a_b ya"))
        assertEquals("http://s.id/ab", link("http://s.id/ab", "Isi http://s.id/ab ya"))
        assertEquals("", link("https://s.id/lain", "Isi https://s.id/ab ya"))
        assertEquals("", link("mailto:budi@kampus.id", "Kirim ke mailto:budi@kampus.id"))
        assertEquals("", link("link di grup", "Cek link di grup"))
        assertEquals("", link("grup", "Cek grup"))
        assertEquals("", link("ftp://kampus.id/a", "Ambil di ftp://kampus.id/a"))
        assertEquals("", link("", "Isi https://s.id/ab ya"))
    }

    @Test
    fun aLinkIsTakenAsItStandsInTheMessage() {
        fun link(link: String, message: String): String = draftOf(FoundItem(link = link), message, monday).link

        assertEquals("https://Zoom.us/j/1", link("https://zoom.us/j/1", "Di https://Zoom.us/j/1 ya"))
        assertEquals("https://s.id/aBc", link("https://s.id/abc", "Isi Https://s.id/aBc ya"))
        assertEquals("", link("https://forms.gle/abc", "Isi https://forms.gle/abcDEF"))
    }

    @Test
    fun aLinkGoesOnToItsEndInTheMessage() {
        fun link(link: String, message: String): String = draftOf(FoundItem(link = link), message, monday).link

        assertEquals("https://zoom.us/j/1?pwd=aB-3", link("https://zoom.us/j/1", "Di https://zoom.us/j/1?pwd=aB-3 ya"))
        assertEquals("https://s.id/ab-cd", link("s.id/ab", "Isi s.id/ab-cd."))
        val long = "https://s.id/@budi/a%20b?x=1&y=2+3~#z_/"
        assertEquals(long, link("https://s.id", "Isi $long ya"))
        assertEquals("https://s.id/ab", link("https://s.id/ab", "Isi https://s.id/ab(pakai email kampus)"))
        assertEquals("https://s.id/ab", link("https://s.id/ab", "Isi https://s.id/ab- paling telat besok"))
        assertEquals("https://s.id/ab", link("https://s.id/ab", "Isi https://s.id/ab.Jangan lupa ya"))
        assertEquals("https://s.id/ab", link("https://s.id/ab", "Kelas A https://s.id/ab-a, kelas B https://s.id/ab"))
    }

    @Test
    fun aShiftOfTwentyFourHoursIsADay() {
        fun shift(minutes: Int): Pair<Int, Int> =
            read(quiz.copy(action = Action.CHANGE, shiftMinutes = minutes)).let { it.shiftDays to it.shiftMinutes }

        assertEquals(2 to 0, shift(48 * 60))
        assertEquals(-1 to 0, shift(-24 * 60))
        assertEquals(1 to 30, shift(24 * 60 + 30))
        assertEquals(0 to -90, shift(-90))
    }

    @Test
    fun onlyAWeekdayWithNothingElseIsBare() {
        fun bare(date: SaidDate): DayOfWeek? = read(quiz.copy(date = date)).bareWeekday

        assertEquals(DayOfWeek.WEDNESDAY, bare(SaidDate(weekday = SaidWeekday.WEDNESDAY)))
        assertNull(bare(SaidDate(weekday = SaidWeekday.WEDNESDAY, day = 6)))
        assertNull(bare(SaidDate(weekday = SaidWeekday.WEDNESDAY, relative = Relative.NEXT_WEEK)))
        assertNull(bare(SaidDate(relative = Relative.TOMORROW)))
        assertNull(bare(SaidDate()))
    }

    @Test
    fun anEmptyTitleIsFilledIn() {
        val withCourse = read(FoundItem(title = " ", course = " Jarkom "))
        assertEquals("Jarkom", withCourse.title)
        assertEquals(emptySet<Field>(), withCourse.check)

        val without = read(FoundItem())
        assertEquals("Tanpa judul", without.title)
        assertEquals(setOf(Field.TITLE), without.check)
    }

    @Test
    fun textIsTrimmed() {
        val draft = read(quiz.copy(title = " Kuis Jarkom ", place = "Ruang 401\n", bring = listOf(" laptop ", " ")))
        assertEquals("Kuis Jarkom", draft.title)
        assertEquals("Ruang 401", draft.place)
        assertEquals(listOf("laptop"), draft.bring)
    }

    @Test
    fun onlyAChangeOrCancelCanBeWithoutADay() {
        val noDay = quiz.copy(date = SaidDate())
        assertNull(read(noDay.copy(action = Action.CHANGE, shiftDays = 7)).date)
        assertNull(read(noDay.copy(action = Action.CANCEL)).date)
        assertEquals(DateAnswer.Ask(Why.NOT_SAID, emptyList()), read(noDay).date)
        // The new day of a change is the one that was said. Only the "H-1" of something new is counted from it.
        val moved = quiz.copy(action = Action.CHANGE, shiftDays = 7)
        assertEquals(DateAnswer.Known(LocalDate.of(2027, 1, 6)), read(moved).date)
    }

    @Test
    fun pickingADayClosesTheQuestion() {
        val picked = LocalDate.of(2027, 1, 11)
        val open = read(quiz.copy(date = SaidDate(weekday = SaidWeekday.MONDAY), unsure = listOf(Field.DATE)))
        assertNull(open.toEvent(message))

        val draft = open.withDate(picked)
        assertEquals(DateAnswer.Known(picked), draft.date)
        assertNull(draft.bareWeekday)
        assertEquals(emptySet<Field>(), draft.check)
        assertEquals(picked, draft.toEvent(message)?.date)
        val others = draftOf(quiz, "Rabu di Ruang 401, bawa laptop", monday).withDate(picked)
        assertEquals(setOf(Field.TITLE, Field.TIME), others.check)
    }

    @Test
    fun theEventHasEverythingFromTheDraft() {
        val expected = Event(
            title = "Kuis Jarkom",
            kind = Kind.EXAM,
            course = "Jarkom",
            date = LocalDate.of(2027, 1, 6),
            start = LocalTime.of(10, 0),
            end = LocalTime.of(11, 40),
            timeWords = "habis kelas",
            place = "Ruang 401",
            link = "https://zoom.us/j/123",
            bring = listOf("laptop"),
            note = "Pakai kemeja.",
            message = message,
            quotes = quiz.quotes,
        )
        val full = quiz.copy(endTime = "11:40", timeWords = "habis kelas", note = "Pakai kemeja.")
        assertEquals(expected, read(full).toEvent(message))
        assertEquals(expected, read(full.copy(action = Action.CHANGE)).toEvent(message))
    }

    @Test
    fun anEndTimeIsCheckedLikeAStartTime() {
        assertEquals(setOf(Field.TIME), read(quiz.copy(endTime = "24:00")).check)
        val onlyEnd = quiz.copy(startTime = "", endTime = "12:00", quotes = quiz.quotes.copy(time = "sampai jam 12"))
        assertEquals(setOf(Field.TIME), read(onlyEnd).check)
    }

    @Test
    fun aShiftNeedsItsWordsToo() {
        val change = FoundItem(action = Action.CHANGE, title = "Kuis", quotes = Quotes(title = "Kuis", date = "Rabu"))
        assertEquals(setOf(Field.TIME), read(change.copy(shiftMinutes = 30)).check)
        assertEquals(emptySet<Field>(), read(change.copy(shiftDays = 7)).check)
        assertEquals(setOf(Field.DATE), read(change.copy(shiftDays = 7, quotes = Quotes(title = "Kuis"))).check)
    }

    @Test
    fun theDayBeforeAnEventIsCountedAndChecked() {
        val draft = read(quiz.copy(shiftDays = -1))
        assertEquals(DateAnswer.Known(LocalDate.of(2027, 1, 5)), draft.date)
        assertEquals(setOf(Field.DATE), draft.check)
    }

    @Test
    fun aNewDayThatHasPassedIsChecked() {
        val passed = quiz.copy(date = SaidDate(day = 30, month = 12))
        assertEquals(setOf(Field.DATE), read(passed).check)
        assertEquals(emptySet<Field>(), read(passed.copy(action = Action.CHANGE)).check)
        assertEquals(emptySet<Field>(), read(quiz.copy(date = SaidDate(relative = Relative.TODAY))).check)
    }

    @Test
    fun theOldDayIsKeptAsItWasSaid() {
        val old = SaidDate(weekday = SaidWeekday.MONDAY)
        val draft = read(quiz.copy(action = Action.CHANGE, oldDate = old, oldStartTime = "08:00"))
        assertEquals(old, draft.oldDate)
        assertEquals(LocalTime.of(8, 0), draft.oldStart)
    }

    @Test
    fun theSchemeComesFromTheMessage() {
        fun link(link: String, message: String): String = draftOf(FoundItem(link = link), message, monday).link

        assertEquals("https://s.id/ab", link("https://s.id/ab", "Isi s.id/ab ya"))
        assertEquals("http://lms.kampus.id/a", link("lms.kampus.id/a", "Buka http://lms.kampus.id/a ya"))
        assertEquals("", link("budi@kampus.id", "Kirim ke budi@kampus.id"))
        assertEquals("", link("https://budi@kampus.id", "Kirim ke budi@kampus.id"))
    }

    @Test
    fun theDayOfSendingMattersForSomeDaysOnly() {
        fun counts(date: SaidDate, oldDate: SaidDate = SaidDate()) =
            FoundItem(date = date, oldDate = oldDate).countsFromSending
        assertTrue(counts(SaidDate(relative = Relative.TOMORROW)))
        assertTrue(counts(SaidDate(weekday = SaidWeekday.WEDNESDAY)))
        assertTrue(counts(SaidDate(day = 5, relative = Relative.NEXT_MONTH)))
        assertTrue(counts(SaidDate(day = 5, relative = Relative.THIS_MONTH)))
        assertFalse(counts(SaidDate(day = 5)))
        assertFalse(counts(SaidDate(day = 5, month = 1)))
        assertFalse(counts(SaidDate()))
        // "Kelas besok pindah ke tanggal 12"
        assertTrue(counts(SaidDate(day = 12), SaidDate(relative = Relative.TOMORROW)))
    }

    /** The quiz with another start and other words for it, which Claude was not sure about. */
    private fun unsure(startTime: String, words: String): Draft {
        val item = quiz.copy(startTime = startTime, unsure = listOf(Field.TIME), quotes = Quotes(time = words))
        return draftOf(item, "Kuis $words", monday)
    }

    @Test
    fun `an hour that can be morning or evening has another one`() {
        assertEquals(LocalTime.of(19, 0), unsure("07:00", "jam 7").otherStart)
        assertEquals(LocalTime.of(7, 0), unsure("19:00", "jam 7").otherStart)
        assertEquals(LocalTime.of(19, 30), unsure("07:30", "jam setengah 8").otherStart)
        assertEquals(LocalTime.of(20, 15), unsure("08:15", "8.15-9.00").otherStart)
    }

    @Test
    fun `an hour that is clear has no other one`() {
        for (words in listOf("jam 7 malam", "jam 7 Malem", "7pm", "jam 7 pagi", "jam 7an sore")) {
            assertNull(words, unsure("19:00", words).otherStart)
        }
        assertNull(unsure("19:00", "19.00").otherStart)
        assertNull(unsure("12:00", "jam 12").otherStart)
        assertNull(unsure("12:30", "jam setengah 1").otherStart)
        assertNull(unsure("00:00", "jam 12").otherStart)
        assertNull(unsure("", "jam 7").otherStart)
        assertNull(unsure("07:00", "").otherStart)
        // Claude was sure about this one.
        assertNull(read(quiz).otherStart)
    }

    @Test
    fun `the number in a shift is not an hour`() {
        val text = "Kelas Kamis jam 19.00 diundur 2 jam"
        val item = FoundItem(
            action = Action.CHANGE,
            title = "Kelas",
            oldDate = SaidDate(weekday = SaidWeekday.THURSDAY),
            oldStartTime = "19:00",
            shiftMinutes = 120,
            quotes = Quotes(title = "Kelas", time = "diundur 2 jam", old = "Kamis jam 19.00"),
            unsure = listOf(Field.TIME),
        )
        val draft = draftOf(item, text, monday).asNew(monday)
        assertEquals(LocalTime.of(21, 0), draft.start)
        assertNull(draft.otherStart)
    }

    @Test
    fun `picking the hour moves the end along`() {
        val evening = unsure("07:00", "jam 7").copy(end = LocalTime.of(8, 30)).withStart(LocalTime.of(19, 0))
        assertEquals(LocalTime.of(19, 0), evening.start)
        assertEquals(LocalTime.of(20, 30), evening.end)
        assertFalse(Field.TIME in evening.check)
        assertNull(unsure("07:00", "jam 7").withStart(LocalTime.of(19, 0)).end)
    }

    @Test
    fun `picking an hour replaces the words for it`() {
        val inWords = read(quiz.copy(startTime = "", endTime = "21:00", timeWords = "ba'da Isya"))
        val picked = inWords.withStart(LocalTime.of(19, 30))
        assertEquals(LocalTime.of(19, 30), picked.start)
        assertEquals("", picked.timeWords)
        // Without a start there was nothing to move it along with.
        assertEquals(LocalTime.of(21, 0), picked.end)
    }
}
