package io.github.mrramdn.sevendy.core

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EventMatcherTest {

    private val monday = LocalDate.of(2027, 1, 4)
    private val friday = LocalDate.of(2027, 1, 8)

    private val mobprog = Event(
        id = 1,
        title = "Kelas Mobile Programming",
        kind = Kind.CLASS,
        course = "Mobile Programming",
        date = friday,
        start = LocalTime.of(13, 0),
        end = LocalTime.of(14, 40),
        place = "Ruang 401",
        bring = listOf("laptop"),
        message = "Kelas mobprog Jumat jam 13.00 di 401",
    )
    private val jarkom = Event(
        id = 2,
        title = "Kelas Jaringan Komputer",
        kind = Kind.CLASS,
        course = "Jaringan Komputer",
        date = LocalDate.of(2027, 1, 6),
        start = LocalTime.of(10, 0),
    )
    private val basdat = Event(
        id = 3,
        title = "Kuis Basis Data",
        kind = Kind.EXAM,
        date = LocalDate.of(2027, 1, 7),
        start = LocalTime.of(8, 0),
    )
    private val pbo = Event(
        id = 4,
        title = "Laporan Pemrograman Berorientasi Objek",
        kind = Kind.DEADLINE,
        date = LocalDate.of(2027, 1, 10),
        start = LocalTime.of(23, 59),
    )
    private val agenda = listOf(mobprog, jarkom, basdat, pbo)

    private val nothingSaid = Draft(
        action = Action.CHANGE,
        kind = Kind.OTHER,
        title = "",
        course = "",
        date = null,
        bareWeekday = null,
        start = null,
        end = null,
        timeWords = "",
        oldDate = SaidDate(),
        keepsDay = false,
        oldStart = null,
        shiftDays = 0,
        shiftMinutes = 0,
        place = "",
        link = "",
        bring = emptyList(),
        note = "",
        quotes = Quotes(),
        check = emptySet(),
    )
    private val mobprogDraft = nothingSaid.copy(kind = Kind.CLASS, title = "Kelas mobprog", course = "mobprog")

    private fun find(draft: Draft, events: List<Event> = agenda, sentOn: LocalDate = monday): Match =
        EventMatcher.find(draft, events, sentOn)

    private fun newDate(event: Event, draft: Draft): DateAnswer = EventMatcher.newDate(event, draft, monday)

    /** A draft that says "pindah ke Rabu", with the date the resolver gives for it. */
    private fun movedTo(weekday: SaidWeekday): Draft {
        val said = FoundItem(action = Action.CHANGE, date = SaidDate(weekday = weekday))
        return draftOf(said, "", monday)
    }

    @Test
    fun `short course names find the full ones`() {
        assertEquals(Match.One(mobprog), find(mobprogDraft))
        assertEquals(Match.One(jarkom), find(nothingSaid.copy(kind = Kind.CLASS, title = "Kelas Jarkom")))
        assertEquals(Match.One(basdat), find(nothingSaid.copy(kind = Kind.EXAM, title = "Kuis basdat")))
        assertEquals(Match.One(pbo), find(nothingSaid.copy(kind = Kind.DEADLINE, title = "Laporan PBO")))
    }

    @Test
    fun `a full name finds the short one in the agenda`() {
        val short = mobprog.copy(title = "Kelas mobprog", course = "")
        val draft = nothingSaid.copy(kind = Kind.CLASS, title = "Kelas Mobile Programming")
        assertEquals(Match.One(short), find(draft, listOf(short, jarkom, basdat, pbo)))
    }

    @Test
    fun `pro and prog are short for Pemrograman`() {
        val alpro = Event(title = "Kelas Algoritma dan Pemrograman", kind = Kind.CLASS, date = friday)
        val progmob = Event(title = "Kelas Pemrograman Mobile", kind = Kind.CLASS, date = friday)
        val events = listOf(alpro, progmob)
        assertEquals(Match.One(alpro), find(nothingSaid.copy(kind = Kind.CLASS, title = "Kelas alpro"), events))
        assertEquals(Match.One(progmob), find(nothingSaid.copy(kind = Kind.CLASS, title = "Kelas progmob"), events))
    }

    @Test
    fun `a course that shares only a word has to be confirmed`() {
        val struktur = Event(
            title = "Kelas Struktur Data",
            kind = Kind.CLASS,
            course = "Struktur Data",
            date = friday,
        )
        val draft = nothingSaid.copy(kind = Kind.CLASS, title = "Kelas Basis Data", course = "Basis Data")
        assertEquals(Match.Several(listOf(struktur)), find(draft, listOf(struktur)))
        assertEquals(Match.Several(listOf(struktur)), find(draft.copy(course = ""), listOf(struktur)))
    }

    @Test
    fun `a quiz that is not in the agenda is not the class of that course`() {
        val draft = nothingSaid.copy(
            kind = Kind.EXAM,
            title = "Kuis mobprog",
            course = "mobprog",
            oldDate = SaidDate(weekday = SaidWeekday.FRIDAY),
        )
        assertEquals(Match.Several(listOf(mobprog)), find(draft))
    }

    @Test
    fun `a quiz and a UTS of one course are kept apart`() {
        val uts = basdat.copy(id = 5, title = "UTS Basis Data", date = LocalDate.of(2027, 1, 18))
        val utsDraft = nothingSaid.copy(kind = Kind.EXAM, title = "UTS basdat")
        assertEquals(Match.One(uts), find(utsDraft, listOf(basdat, uts)))
        assertEquals(Match.One(basdat), find(utsDraft.copy(title = "Quiz basdat"), listOf(basdat, uts)))
        assertEquals(Match.Several(listOf(basdat)), find(utsDraft, listOf(basdat)))
    }

    @Test
    fun `an unknown course finds nothing`() {
        assertEquals(Match.None, find(nothingSaid.copy(kind = Kind.CLASS, title = "Kelas Kalkulus")))
        assertEquals(Match.None, find(mobprogDraft, emptyList()))
    }

    @Test
    fun `the same chapter of another course is not a match`() {
        val quiz = Event(title = "Kuis bab 3 Basdat", kind = Kind.EXAM, course = "Basdat", date = friday)
        val draft = nothingSaid.copy(kind = Kind.EXAM, title = "Kuis bab 3 Jarkom", course = "Jarkom")
        assertEquals(Match.None, find(draft, listOf(quiz)))
    }

    @Test
    fun `two meetings of one course on one day`() {
        val morning = mobprog.copy(id = 5, start = LocalTime.of(8, 0), end = LocalTime.of(9, 40))
        val draft = mobprogDraft.copy(oldDate = SaidDate(weekday = SaidWeekday.FRIDAY))
        val events = listOf(mobprog, morning, jarkom)
        assertEquals(Match.Several(listOf(morning, mobprog)), find(draft, events))
        assertEquals(Match.One(mobprog), find(draft.copy(oldStart = LocalTime.of(13, 0)), events))
    }

    @Test
    fun `a cancelled class without a name is found by its day`() {
        val draft = nothingSaid.copy(
            action = Action.CANCEL,
            kind = Kind.CLASS,
            title = "Kelas kosong",
            oldDate = SaidDate(relative = Relative.TOMORROW),
        )
        val tuesday = LocalDate.of(2027, 1, 5)
        assertEquals(Match.One(jarkom), find(draft, sentOn = tuesday))
        assertEquals(Match.One(jarkom), find(draft.copy(title = "Tanpa judul"), sentOn = tuesday))
        assertEquals(Match.One(jarkom), find(draft.copy(title = "Kelas online"), sentOn = tuesday))
        assertEquals(Match.One(jarkom), find(draft.copy(title = "Pindah ruangan"), sentOn = tuesday))
        assertEquals(Match.None, find(draft, sentOn = monday))
    }

    @Test
    fun `a wrong weekday does not hide the only class of that name`() {
        val draft = mobprogDraft.copy(oldDate = SaidDate(weekday = SaidWeekday.THURSDAY))
        assertEquals(Match.Several(listOf(mobprog)), find(draft))
    }

    @Test
    fun `the weekday decides between two classes of one course`() {
        val nextMonday = mobprog.copy(id = 5, date = LocalDate.of(2027, 1, 11))
        val draft = mobprogDraft.copy(oldDate = SaidDate(weekday = SaidWeekday.MONDAY))
        assertEquals(Match.One(nextMonday), find(draft, listOf(mobprog, nextMonday)))
    }

    @Test
    fun `this Friday is not the Friday after it`() {
        val weekLater = mobprog.copy(id = 5, date = LocalDate.of(2027, 1, 15))
        val events = listOf(weekLater, mobprog)
        val thisFriday = SaidDate(weekday = SaidWeekday.FRIDAY, relative = Relative.THIS)
        val fridayNextWeek = SaidDate(weekday = SaidWeekday.FRIDAY, relative = Relative.NEXT_WEEK)
        val nextFriday = SaidDate(weekday = SaidWeekday.FRIDAY, relative = Relative.NEXT)
        assertEquals(Match.One(mobprog), find(mobprogDraft.copy(oldDate = thisFriday), events))
        assertEquals(Match.One(weekLater), find(mobprogDraft.copy(oldDate = fridayNextWeek), events))
        assertEquals(Match.Several(listOf(mobprog, weekLater)), find(mobprogDraft.copy(oldDate = nextFriday), events))
        // "Jumat besok" on a Friday is not today, so the one a week later has to be there too.
        val sentOnFriday = find(mobprogDraft.copy(oldDate = thisFriday), events, friday)
        assertEquals(Match.Several(listOf(mobprog, weekLater)), sentOnFriday)
    }

    @Test
    fun `only another place keeps the day and the hours`() {
        val draft = mobprogDraft.copy(place = "Ruang 305")
        assertEquals(DateAnswer.Known(friday), newDate(mobprog, draft))
        // Only the store knows when it was written.
        val before = mobprog.copy(savedAt = LocalDateTime.of(2027, 1, 4, 9, 0))
        val expected = before.copy(place = "Ruang 305", message = "Pindah ke 305 ya")
        assertEquals(expected, before.movedBy(draft, friday, "Pindah ke 305 ya"))
    }

    @Test
    fun `a shift by days counts from the old day`() {
        val draft = mobprogDraft.copy(shiftDays = 7)
        val weekLater = LocalDate.of(2027, 1, 15)
        assertEquals(DateAnswer.Known(weekLater), newDate(mobprog, draft))
        val moved = mobprog.movedBy(draft, weekLater, "Diundur seminggu")
        assertEquals(weekLater, moved.date)
        assertEquals(LocalTime.of(13, 0), moved.start)
        assertEquals(LocalTime.of(14, 40), moved.end)
        assertEquals(friday, moved.movedFrom)
    }

    @Test
    fun `an hour after midnight belongs to the night that follows`() {
        val draft = mobprogDraft.copy(start = LocalTime.of(2, 0))
        val deadline = mobprog.copy(kind = Kind.DEADLINE, start = LocalTime.of(23, 59), end = null)
        assertEquals(DateAnswer.Known(LocalDate.of(2027, 1, 9)), newDate(deadline, draft))
        assertEquals(DateAnswer.Known(friday), newDate(mobprog, draft))
        assertEquals(DateAnswer.Known(friday), newDate(deadline, mobprogDraft.copy(start = LocalTime.of(20, 0))))
    }

    @Test
    fun `an entry that went past midnight comes back with its evening hour`() {
        val saturday = LocalDate.of(2027, 1, 9)
        val back = mobprogDraft.copy(start = LocalTime.of(23, 59))
        val night = mobprog.copy(kind = Kind.DEADLINE, date = saturday, start = LocalTime.of(2, 0), end = null)
        assertEquals(DateAnswer.Known(friday), newDate(night.copy(movedFrom = friday), back))
        assertEquals(DateAnswer.Known(saturday), newDate(night, back))
    }

    @Test
    fun `a day that was named is taken as it is`() {
        val tuesday = DateAnswer.Known(LocalDate.of(2027, 1, 5))
        assertEquals(tuesday, newDate(mobprog, mobprogDraft.copy(date = tuesday)))
    }

    @Test
    fun `only a weekday can be before or after the old day`() {
        val wednesday = LocalDate.of(2027, 1, 6)
        val draft = movedTo(SaidWeekday.WEDNESDAY)
        val options = listOf(wednesday, LocalDate.of(2027, 1, 13))
        assertEquals(DateAnswer.Ask(Why.WHICH_WEEK, options), newDate(mobprog, draft))
        assertEquals(DateAnswer.Known(wednesday), newDate(mobprog, draft.withDate(wednesday)))
    }

    @Test
    fun `only a weekday counts from the old day`() {
        val uts = basdat.copy(date = LocalDate.of(2027, 1, 22))
        val options = listOf(LocalDate.of(2027, 1, 18), LocalDate.of(2027, 1, 25))
        assertEquals(DateAnswer.Ask(Why.WHICH_WEEK, options), newDate(uts, movedTo(SaidWeekday.MONDAY)))
    }

    @Test
    fun `a weekday that has passed is not offered`() {
        val saturday = LocalDate.of(2027, 1, 9)
        assertEquals(DateAnswer.Known(saturday), newDate(mobprog, movedTo(SaidWeekday.SATURDAY)))
    }

    @Test
    fun `when the old day has passed the new one counts from the message`() {
        val lastFriday = mobprog.copy(date = LocalDate.of(2026, 12, 18))
        val draft = movedTo(SaidWeekday.WEDNESDAY)
        assertEquals(DateAnswer.Known(LocalDate.of(2027, 1, 6)), newDate(lastFriday, draft))
    }

    @Test
    fun `a question about the new day is passed on`() {
        val question = DateAnswer.Ask(Why.NOT_SAID, emptyList())
        assertEquals(question, newDate(mobprog, mobprogDraft.copy(date = question)))
    }

    @Test
    fun `a shift by minutes can cross midnight`() {
        val late = mobprog.copy(start = LocalTime.of(23, 30), end = LocalTime.of(0, 30))
        val moved = late.movedBy(mobprogDraft.copy(shiftMinutes = 60), friday, "Mundur sejam")
        assertEquals(LocalDate.of(2027, 1, 9), moved.date)
        assertEquals(LocalTime.of(0, 30), moved.start)
        assertEquals(LocalTime.of(1, 30), moved.end)
        assertEquals(friday, moved.movedFrom)
    }

    @Test
    fun `a shift to an earlier hour`() {
        val moved = mobprog.movedBy(mobprogDraft.copy(shiftMinutes = -30), friday, "Maju 30 menit")
        assertEquals(friday, moved.date)
        assertEquals(LocalTime.of(12, 30), moved.start)
        assertEquals(LocalTime.of(14, 10), moved.end)
        assertNull(moved.movedFrom)
    }

    @Test
    fun `a shift by minutes needs an hour to count from`() {
        val draft = mobprogDraft.copy(shiftMinutes = 60)
        val evening = mobprog.copy(start = null, end = null, timeWords = "ba'da Isya")
        assertTrue(evening.needsHour(draft))
        assertFalse(evening.needsHour(draft.copy(start = LocalTime.of(20, 0))))
        assertFalse(evening.needsHour(draft.copy(timeWords = "ba'da Isya")))
        assertFalse(evening.needsHour(mobprogDraft))
        assertFalse(mobprog.needsHour(draft))
    }

    @Test
    fun `a new start keeps the duration`() {
        val moved = mobprog.movedBy(mobprogDraft.copy(start = LocalTime.of(15, 0)), friday, "Jadi jam 3")
        assertEquals(LocalTime.of(15, 0), moved.start)
        assertEquals(LocalTime.of(16, 40), moved.end)
    }

    @Test
    fun `a new end is used as it is`() {
        val draft = mobprogDraft.copy(start = LocalTime.of(15, 0), end = LocalTime.of(16, 0))
        assertEquals(LocalTime.of(16, 0), mobprog.movedBy(draft, friday, "Jam 3 sampai 4").end)
        assertEquals(LocalTime.of(16, 0), mobprog.movedBy(draft.copy(start = null), friday, "Sampai jam 4").end)
        val hourLater = mobprogDraft.copy(shiftMinutes = 60, end = LocalTime.of(16, 0))
        assertEquals(LocalTime.of(16, 0), mobprog.movedBy(hourLater, friday, "Mundur sejam, sampai jam 4").end)
    }

    @Test
    fun `an hour and a time in words replace each other`() {
        val inWords = mobprog.movedBy(mobprogDraft.copy(timeWords = "ba'da Isya"), friday, "Jadi ba'da Isya")
        assertNull(inWords.start)
        assertNull(inWords.end)
        assertEquals("ba'da Isya", inWords.timeWords)

        val withHour = inWords.movedBy(mobprogDraft.copy(start = LocalTime.of(19, 30)), friday, "Jam 19.30")
        assertEquals(LocalTime.of(19, 30), withHour.start)
        assertNull(withHour.end)
        assertEquals("", withHour.timeWords)
    }

    @Test
    fun `an earlier move stays visible when the day stays`() {
        val wednesday = LocalDate.of(2027, 1, 6)
        val movedOnce = mobprog.copy(movedFrom = wednesday)
        val otherPlace = movedOnce.movedBy(mobprogDraft.copy(place = "Ruang 305"), friday, "Pindah ruang")
        assertEquals(wednesday, otherPlace.movedFrom)
        val otherHour = movedOnce.movedBy(mobprogDraft.copy(shiftMinutes = 60), friday, "Mundur sejam")
        assertEquals(wednesday, otherHour.movedFrom)
        val movedTwice = movedOnce.movedBy(mobprogDraft, LocalDate.of(2027, 1, 9), "Pindah lagi")
        assertEquals(friday, movedTwice.movedFrom)
    }

    @Test
    fun `a reminder is about the entry that is in the agenda already`() {
        val reminder = nothingSaid.copy(
            action = Action.NEW,
            kind = Kind.EXAM,
            title = "Kuis Basdat",
            course = "Basdat",
            date = DateAnswer.Known(basdat.date),
        )
        assertEquals(basdat, EventMatcher.saved(reminder, agenda))
        assertEquals(basdat, EventMatcher.saved(reminder.copy(start = basdat.start), agenda))
        // An entry typed by hand has no kind.
        val typed = basdat.copy(kind = Kind.OTHER)
        assertEquals(typed, EventMatcher.saved(reminder, listOf(typed)))

        assertNull(EventMatcher.saved(reminder.copy(start = LocalTime.of(13, 0)), agenda))
        assertNull(EventMatcher.saved(reminder.copy(date = DateAnswer.Known(friday)), agenda))
        assertNull(EventMatcher.saved(reminder.copy(date = DateAnswer.Ask(Why.NOT_SAID, emptyList())), agenda))
        assertNull(EventMatcher.saved(reminder.copy(title = "Kuis Kalkulus", course = "Kalkulus"), agenda))
        assertNull(EventMatcher.saved(reminder.copy(title = "UTS Basdat"), agenda))
        assertNull(EventMatcher.saved(reminder.copy(title = "Basis Data", kind = Kind.CLASS), agenda))
        assertNull(EventMatcher.saved(reminder.copy(title = "Seminar Basdat", kind = Kind.OTHER), agenda))
    }

    @Test
    fun `a meeting without a name is not one that has a name`() {
        val himpunan = Event(title = "Rapat himpunan", kind = Kind.MEETING, date = friday, start = LocalTime.of(19, 0))
        val kelas = himpunan.copy(title = "Rapat kelas")
        val said = nothingSaid.copy(
            action = Action.NEW,
            kind = Kind.MEETING,
            title = "Rapat kelas",
            date = DateAnswer.Known(friday),
            start = LocalTime.of(19, 0),
        )
        assertNull(EventMatcher.saved(said, listOf(himpunan)))
        assertEquals(kelas, EventMatcher.saved(said, listOf(himpunan, kelas)))
    }

    @Test
    fun `a class does not move to the day it is on`() {
        val nextFriday = FoundItem(
            action = Action.CHANGE,
            date = SaidDate(weekday = SaidWeekday.FRIDAY, relative = Relative.NEXT),
            oldDate = SaidDate(weekday = SaidWeekday.FRIDAY, relative = Relative.THIS),
        )
        val weekLater = DateAnswer.Known(LocalDate.of(2027, 1, 15))
        assertEquals(weekLater, newDate(mobprog, draftOf(nextFriday, "", monday)))
        // Without the old day it can also be the day of the entry itself.
        val question = DateAnswer.Ask(Why.WHICH_WEEK, listOf(friday, LocalDate.of(2027, 1, 15)))
        assertEquals(question, newDate(mobprog, draftOf(nextFriday.copy(oldDate = SaidDate()), "", monday)))
        assertEquals(DateAnswer.Known(friday), newDate(mobprog, movedTo(SaidWeekday.FRIDAY)))
        // "Kelas besok diundur ke Jumat", sent on a Thursday.
        val toFriday = movedTo(SaidWeekday.FRIDAY).copy(oldDate = SaidDate(relative = Relative.TOMORROW))
        assertEquals(question, EventMatcher.newDate(mobprog, toFriday, friday.minusDays(1)))
    }

    @Test
    fun `an evening deadline with an hour in the day asks which day`() {
        val saturday = LocalDate.of(2027, 1, 9)
        val deadline = mobprog.copy(kind = Kind.DEADLINE, start = LocalTime.of(23, 59), end = null)
        val question = DateAnswer.Ask(Why.SAME_DAY_OR_NEXT, listOf(friday, saturday))
        for (hour in listOf(5, 7, 12, 17)) {
            assertEquals(question, newDate(deadline, mobprogDraft.copy(start = LocalTime.of(hour, 0))))
        }
        assertEquals(DateAnswer.Known(friday), newDate(deadline, mobprogDraft.copy(start = LocalTime.of(18, 0))))
    }

    @Test
    fun `a day that is said twice is the day that it has`() {
        val said = SaidDate(weekday = SaidWeekday.FRIDAY)
        val item = FoundItem(
            action = Action.CHANGE, title = "Kelas mobprog", date = said, oldDate = said, startTime = "07:00",
            quotes = Quotes(title = "Kelas mobprog", time = "jam 7 pagi", old = "Jumat 23.59"),
        )
        val draft = draftOf(item, "Kelas mobprog Jumat 23.59 jadi Jumat jam 7 pagi", monday)
        val deadline = mobprog.copy(kind = Kind.DEADLINE, start = LocalTime.of(23, 59), end = null)
        assertEquals(DateAnswer.Known(friday), newDate(deadline, draft))
        assertEquals(emptySet<Field>(), draft.check)
        // It does not go to the day of reading either when it is over by then.
        assertEquals(DateAnswer.Known(friday), EventMatcher.newDate(deadline, draft, friday.plusDays(1)))

        // Nobody can tell whether "Jumat jam 2" is the night before that Friday or the one after it.
        val night = draft.copy(start = LocalTime.of(2, 0))
        val question = DateAnswer.Ask(Why.SAME_DAY_OR_NEXT, listOf(friday, friday.plusDays(1)))
        assertEquals(question, newDate(deadline, night))
        assertEquals(DateAnswer.Known(friday), newDate(mobprog, night))
        // It was moved to Saturday since, and this brings it back.
        val moved = deadline.copy(date = friday.plusDays(1), movedFrom = friday)
        assertEquals(DateAnswer.Ask(Why.WHICH_WEEK, listOf(friday, friday.plusWeeks(1))), newDate(moved, draft))
        val named = LocalDate.of(2027, 1, 8).let { SaidDate(day = it.dayOfMonth, month = it.monthValue) }
        val exact = draftOf(item.copy(date = named, oldDate = named), "", monday)
        assertEquals(DateAnswer.Known(friday), newDate(moved, exact))
    }

    @Test
    fun `evening begins at six and night ends at five`() {
        val saturday = LocalDate.of(2027, 1, 9)
        fun atHour(event: Event, start: LocalTime) = newDate(event, mobprogDraft.copy(start = start))
        val evening = mobprog.copy(kind = Kind.DEADLINE, start = LocalTime.of(18, 0), end = null)
        assertEquals(DateAnswer.Known(saturday), atHour(evening, LocalTime.of(4, 59)))
        assertEquals(DateAnswer.Known(friday), atHour(evening.copy(start = LocalTime.of(17, 59)), LocalTime.of(4, 59)))
        // A meeting or a class that goes from the evening to an hour in the day stays on its day.
        assertEquals(DateAnswer.Known(friday), atHour(evening.copy(kind = Kind.MEETING), LocalTime.of(16, 0)))

        val night = evening.copy(date = saturday, start = LocalTime.of(4, 59), movedFrom = friday)
        assertEquals(DateAnswer.Known(friday), atHour(night, LocalTime.of(18, 0)))
        assertEquals(DateAnswer.Known(saturday), atHour(night, LocalTime.of(17, 59)))
        assertEquals(DateAnswer.Known(saturday), atHour(night.copy(start = LocalTime.of(5, 0)), LocalTime.of(18, 0)))
    }

    @Test
    fun `an hour for a deadline that is over is an hour today`() {
        val tomorrow = LocalDate.of(2027, 1, 9)
        val deadline = mobprog.copy(kind = Kind.DEADLINE, start = LocalTime.of(23, 59), end = null)
        val untilSeven = mobprogDraft.copy(start = LocalTime.of(7, 0))
        for (event in listOf(deadline, deadline.copy(start = null))) {
            assertEquals(DateAnswer.Known(tomorrow), EventMatcher.newDate(event, untilSeven, tomorrow))
        }
    }

    @Test
    fun `an extended deadline never goes back to a day that has passed`() {
        val saturday = LocalDate.of(2027, 1, 9)
        val night = mobprog.copy(
            kind = Kind.DEADLINE, date = saturday, start = LocalTime.of(2, 0), end = null, movedFrom = friday,
        )
        val back = mobprogDraft.copy(start = LocalTime.of(23, 59))
        assertEquals(DateAnswer.Known(friday), EventMatcher.newDate(night, back, friday))
        assertEquals(DateAnswer.Known(saturday), EventMatcher.newDate(night, back, saturday))
    }

    @Test
    fun `a new link and new things to bring replace the old ones, a note is added`() {
        val old = mobprog.copy(link = "https://zoom.us/j/1", note = "Kuis di akhir.")
        val news = mobprogDraft.copy(link = "https://zoom.us/j/2", bring = listOf("kabel LAN"), note = "Pakai jas lab.")
        val moved = old.movedBy(news, friday, "Ralat")
        assertEquals("https://zoom.us/j/2", moved.link)
        assertEquals(listOf("kabel LAN"), moved.bring)
        assertEquals("Kuis di akhir.\nPakai jas lab.", moved.note)
        assertEquals(moved.note, moved.movedBy(news, friday, "Ralat lagi").note)
        val kept = old.movedBy(mobprogDraft, friday, "Ralat")
        assertEquals(listOf(old.link, old.bring, old.note), listOf(kept.link, kept.bring, kept.note))
    }

    @Test
    fun `an entry knows the announcement it came from`() {
        assertTrue(mobprog.knows("Kelas mobprog Jumat jam 13.00 di 401"))
        assertFalse(mobprog.knows("Kelas mobprog Jumat jam 13.00 di 402"))
        assertFalse(mobprog.copy(message = "").knows(""))
    }

    @Test
    fun `a change without an entry becomes an entry of its own`() {
        val thursday = SaidDate(weekday = SaidWeekday.THURSDAY)
        fun asNew(item: FoundItem): Draft = draftOf(item.copy(action = Action.CHANGE), "", monday).asNew(monday)

        val hourLater = asNew(FoundItem(oldDate = thursday, oldStartTime = "10:00", shiftMinutes = 60))
        assertEquals(Action.NEW, hourLater.action)
        assertEquals(DateAnswer.Known(LocalDate.of(2027, 1, 7)), hourLater.date)
        assertEquals(LocalTime.of(11, 0), hourLater.start)

        val pastMidnight = asNew(FoundItem(oldDate = thursday, oldStartTime = "23:30", shiftMinutes = 60))
        assertEquals(DateAnswer.Known(friday), pastMidnight.date)
        assertEquals(LocalTime.of(0, 30), pastMidnight.start)

        val weekLater = asNew(FoundItem(oldDate = thursday, shiftDays = 7))
        assertEquals(DateAnswer.Known(LocalDate.of(2027, 1, 14)), weekLater.date)

        // An old day that is still a question stays one, and without any day the app has to ask.
        val open = SaidDate(weekday = SaidWeekday.FRIDAY, relative = Relative.NEXT)
        val fridays = listOf(friday, LocalDate.of(2027, 1, 15))
        assertEquals(DateAnswer.Ask(Why.WHICH_WEEK, fridays), asNew(FoundItem(oldDate = open)).date)
        val dayLater = fridays.map { it.plusDays(1) }
        assertEquals(DateAnswer.Ask(Why.WHICH_WEEK, dayLater), asNew(FoundItem(oldDate = open, shiftDays = 1)).date)
        val toSunday = asNew(FoundItem(oldDate = open, date = SaidDate(weekday = SaidWeekday.SUNDAY)))
        assertEquals(DateAnswer.Known(LocalDate.of(2027, 1, 10)), toSunday.date)
        assertNull(toSunday.bareWeekday)
        assertEquals(DateAnswer.Ask(Why.NOT_SAID, emptyList()), asNew(FoundItem(shiftDays = 7)).date)
    }

    @Test
    fun `an old day and hour that Claude guessed stay marked in the new entry`() {
        val message = "Rapat himpunan malam Jumat jam 7 pindah ke Gazebo"
        val item = FoundItem(
            action = Action.CHANGE,
            title = "Rapat himpunan",
            oldDate = SaidDate(weekday = SaidWeekday.THURSDAY),
            oldStartTime = "19:00",
            place = "Gazebo",
            quotes = Quotes(title = "Rapat himpunan", place = "Gazebo", old = "malam Jumat jam 7"),
        )
        assertEquals(emptySet<Field>(), draftOf(item, message, monday).asNew(monday).check)
        val guessed = item.copy(unsure = listOf(Field.DATE, Field.TIME))
        assertEquals(setOf(Field.DATE, Field.TIME), draftOf(guessed, message, monday).asNew(monday).check)
        val notInMessage = item.copy(quotes = item.quotes.copy(old = "malam Sabtu"))
        assertEquals(setOf(Field.DATE, Field.TIME), draftOf(notInMessage, message, monday).asNew(monday).check)
        // The words for a new day and hour count, not those for the old ones.
        val moved = notInMessage.copy(
            date = SaidDate(weekday = SaidWeekday.WEDNESDAY),
            startTime = "20:00",
            quotes = notInMessage.quotes.copy(date = "Jumat", time = "jam 7"),
        )
        assertEquals(emptySet<Field>(), draftOf(moved, message, monday).check)
    }

    @Test
    fun `an hour that cannot be worked out is marked in the new entry`() {
        val message = "Kelas PBO Kamis diundur sejam"
        val item = FoundItem(
            action = Action.CHANGE,
            title = "Kelas PBO",
            oldDate = SaidDate(weekday = SaidWeekday.THURSDAY),
            shiftMinutes = 60,
            quotes = Quotes(title = "Kelas PBO", time = "diundur sejam", old = "Kamis"),
        )
        val draft = draftOf(item, message, monday)
        assertEquals(setOf(Field.TIME), draft.asNew(monday).check)
        assertEquals(emptySet<Field>(), draft.copy(oldStart = LocalTime.of(10, 0)).asNew(monday).check)
    }

    @Test
    fun `the words of the new announcement come with it`() {
        val quotes = Quotes(title = "mobprog", place = "305")
        val draft = mobprogDraft.copy(place = "Ruang 305", quotes = quotes)
        assertEquals(quotes, mobprog.movedBy(draft, friday, "mobprog di 305").quotes)
        assertEquals(quotes, mobprog.completedBy(draft, "mobprog di 305").quotes)
        assertEquals(quotes, mobprog.cancelledBy(draft, "mobprog di 305").quotes)
        assertEquals(quotes, draft.withDate(friday).toEvent("mobprog di 305")?.quotes)
        assertEquals(quotes, draft.asNew(monday).quotes)
    }

    @Test
    fun `the same room in other words stays as it was`() {
        fun place(old: String, new: String): String =
            mobprog.copy(place = old).movedBy(mobprogDraft.copy(place = new), friday, "Ralat").place

        assertEquals("Ruang 401", place("Ruang 401", "R. 401"))
        assertEquals("Ruang 401", place("Ruang 401", "di ruangan 401"))
        assertEquals("R. 401", place("R. 401", "Ruang 401"))
        assertEquals("Lab 3B", place("Lab 3B", "3b"))
        assertEquals("Ruang 401", place("Ruang 401", ""))

        assertEquals("Ruang 402", place("Ruang 401", "Ruang 402"))
        assertEquals("Lab 3", place("Lab 3B", "Lab 3"))
        assertEquals("R. 401 lantai 4", place("Ruang 401", "R. 401 lantai 4"))
        assertEquals("R. 401", place("", "R. 401"))
    }

    @Test
    fun `a repeated announcement adds the room`() {
        val quiz = basdat.copy(message = "Kuis Basdat Kamis jam 8")
        val again = nothingSaid.copy(kind = Kind.EXAM, title = "Kuis Basdat", start = quiz.start, place = "Ruang 305")
        val expected = quiz.copy(place = "Ruang 305", message = "Kuis Basdat di 305")
        assertEquals(expected, quiz.completedBy(again, "Kuis Basdat di 305"))
        assertFalse(expected.saysTheSameAs(quiz))
        assertTrue(expected.saysTheSameAs(expected.completedBy(again.copy(place = "R. 305"), "Kuis Basdat, R. 305")))
    }

    @Test
    fun `a repeated announcement fills in only the time that is missing`() {
        val eight = LocalTime.of(8, 0)
        val twenty = LocalTime.of(20, 0)
        val draft = nothingSaid.copy(start = eight, end = LocalTime.of(9, 0), timeWords = "pagi")
        val bare = basdat.copy(start = null)

        val filled = bare.completedBy(draft, "Lagi")
        assertEquals(listOf(eight, LocalTime.of(9, 0)), listOf(filled.start, filled.end))
        val kept = basdat.copy(start = twenty, end = LocalTime.of(21, 0)).completedBy(draft, "Lagi")
        assertEquals(listOf(twenty, LocalTime.of(21, 0)), listOf(kept.start, kept.end))

        val inWords = draft.copy(start = null, end = null)
        assertEquals("pagi", bare.completedBy(inWords, "Lagi").timeWords)
        assertEquals("ba'da Isya", bare.copy(timeWords = "ba'da Isya").completedBy(inWords, "Lagi").timeWords)
        // An hour says more than words do.
        assertEquals("", basdat.completedBy(inWords, "Lagi").timeWords)
        assertEquals("", bare.copy(timeWords = "ba'da Isya").completedBy(draft, "Lagi").timeWords)
    }

    @Test
    fun `a repeated announcement adds things to bring, without doubles`() {
        val draft = mobprogDraft.copy(bring = listOf("Laptop", "KTM"), note = "Pakai kemeja.")
        val again = mobprog.completedBy(draft, "Lagi")
        assertEquals(listOf("laptop", "KTM"), again.bring)
        assertEquals("Pakai kemeja.", again.note)
    }

    @Test
    fun `a cancelled entry keeps its day, hour and place`() {
        val draft = mobprogDraft.copy(action = Action.CANCEL, note = "Ditunda, jadwal barunya menyusul.")
        val expected = mobprog.copy(
            state = State.CANCELLED,
            note = "Ditunda, jadwal barunya menyusul.",
            message = "Mobprog ditunda",
        )
        assertEquals(expected, mobprog.cancelledBy(draft, "Mobprog ditunda"))
        assertTrue(expected.saysTheSameAs(expected.cancelledBy(draft, "Kelas mobprog ditunda ya")))
    }

    @Test
    fun `a cancelled entry that gets a new day is back`() {
        val cancelled = mobprog.copy(state = State.CANCELLED)
        val events = listOf(cancelled, jarkom, basdat, pbo)
        assertEquals(Match.One(cancelled), find(mobprogDraft, events))

        val tuesday = LocalDate.of(2027, 1, 12)
        val back = cancelled.movedBy(mobprogDraft, tuesday, "Mobprog jadinya Selasa")
        assertEquals(State.ACTIVE, back.state)
        assertEquals(tuesday, back.date)
        assertEquals(friday, back.movedFrom)
        assertEquals(State.ACTIVE, cancelled.completedBy(mobprogDraft, "Mobprog tetap ada").state)
    }

    @Test
    fun `what was handed in stays done`() {
        val done = pbo.copy(state = State.DONE)
        val draft = nothingSaid.copy(kind = Kind.DEADLINE, title = "Laporan PBO")
        assertEquals(State.DONE, done.movedBy(draft, LocalDate.of(2027, 1, 12), "Diperpanjang").state)
        assertEquals(State.DONE, done.completedBy(draft, "Jangan lupa").state)
    }

    @Test
    fun `two entries say the same when only their announcement differs`() {
        val other = mobprog.copy(
            message = "Info kelas mobprog",
            quotes = Quotes(title = "mobprog"),
            savedAt = LocalDateTime.of(2027, 1, 4, 9, 0),
        )
        assertTrue(mobprog.saysTheSameAs(other))
        assertFalse(mobprog.saysTheSameAs(other.copy(note = "Kuis di akhir.")))
        assertFalse(mobprog.saysTheSameAs(other.copy(state = State.DONE)))
        assertFalse(mobprog.saysTheSameAs(other.copy(movedFrom = monday)))
    }

    @Test
    fun `an old announcement finds the entry that was moved away from that day`() {
        val wednesday = LocalDate.of(2027, 1, 13)
        val moved = basdat.copy(date = wednesday, start = LocalTime.of(15, 0), movedFrom = basdat.date)
        val late = nothingSaid.copy(
            action = Action.NEW,
            kind = Kind.EXAM,
            title = "Kuis Basdat",
            date = DateAnswer.Known(basdat.date),
            start = LocalTime.of(8, 0),
        )
        assertEquals(moved, EventMatcher.saved(late, listOf(moved)))
        assertNull(EventMatcher.saved(late.copy(title = "UTS Basdat"), listOf(moved)))
        // The one that is on that day now comes first.
        assertEquals(basdat, EventMatcher.saved(late, listOf(moved, basdat)))
    }

    @Test
    fun `a repeated announcement also finds what was cancelled or done`() {
        val again = nothingSaid.copy(kind = Kind.EXAM, title = "Kuis Basdat", date = DateAnswer.Known(basdat.date))
        for (state in State.entries) {
            val entry = basdat.copy(state = state)
            assertEquals(entry, EventMatcher.saved(again, listOf(entry)))
        }
    }

    @Test
    fun `the same news in other words finds the entry that moved already`() {
        val moved = basdat.copy(date = friday, movedFrom = basdat.date)
        val nextQuiz = basdat.copy(id = 9, date = basdat.date.plusWeeks(1))
        // "Kuis Basdat Kamis 7 Januari pindah"
        val again = nothingSaid.copy(
            kind = Kind.EXAM,
            title = "Kuis Basdat",
            oldDate = SaidDate(weekday = SaidWeekday.THURSDAY, day = 7, month = 1),
        )
        assertEquals(Match.One(moved), EventMatcher.find(again, listOf(moved, nextQuiz), monday))
    }
}
