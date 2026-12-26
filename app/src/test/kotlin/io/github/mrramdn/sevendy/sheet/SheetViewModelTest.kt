package io.github.mrramdn.sevendy.sheet

import io.github.mrramdn.sevendy.core.Action
import io.github.mrramdn.sevendy.core.Agenda
import io.github.mrramdn.sevendy.core.Changes
import io.github.mrramdn.sevendy.core.Event
import io.github.mrramdn.sevendy.core.EventForm
import io.github.mrramdn.sevendy.core.FoundItem
import io.github.mrramdn.sevendy.core.Kind
import io.github.mrramdn.sevendy.core.Quotes
import io.github.mrramdn.sevendy.core.ReadReply
import io.github.mrramdn.sevendy.core.Relative
import io.github.mrramdn.sevendy.core.ReminderRules
import io.github.mrramdn.sevendy.core.Row
import io.github.mrramdn.sevendy.core.SaidDate
import io.github.mrramdn.sevendy.core.SaidWeekday
import io.github.mrramdn.sevendy.core.State
import io.github.mrramdn.sevendy.core.Timetable
import io.github.mrramdn.sevendy.core.isOver
import io.github.mrramdn.sevendy.core.toForm
import io.github.mrramdn.sevendy.data.FromMessage
import io.github.mrramdn.sevendy.data.Written
import io.github.mrramdn.sevendy.net.ReadRequest
import io.github.mrramdn.sevendy.net.ReadResult
import io.github.mrramdn.sevendy.net.Reason
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private val NOW = LocalDateTime.of(2027, 1, 4, 10, 32)
private val TUESDAY = LocalDate.of(2027, 1, 5)
private const val TEXT = "Guys, kuis PBO besok jam 10 di Ruang 401"

/** An agenda in memory and a server that answers when the test says so. */
private class FakeOutside(override var hasConsent: Boolean = true) : Outside {
    var clock: LocalDateTime = NOW
    val entries = mutableListOf<Event>()
    var timetable = Timetable()
    val requests = mutableListOf<ReadRequest>()
    var result = CompletableDeferred<ReadResult>()
    var lastAnswer: Pair<ReadRequest, ReadReply>? = null
    var looksAtDistance = false
    var remindsOfClasses = true

    /** When set, looking in the agenda waits for it, as it does on a phone. */
    var lookup: CompletableDeferred<Unit>? = null

    /** When set, a write waits for it. */
    var hold: CompletableDeferred<Unit>? = null

    /** Nothing can be saved, because the agenda is another one each time. */
    var refuses = false
    var writes = 0
    private var beforeLast: List<Event> = emptyList()
    private var timetableBefore = Timetable()

    override val version = MutableStateFlow(0)
    override fun now(): LocalDateTime = clock
    override fun giveConsent() {
        hasConsent = true
    }

    override fun answerTo(request: ReadRequest): ReadReply? = lastAnswer?.takeIf { it.first == request }?.second

    override suspend fun read(request: ReadRequest): ReadResult {
        requests.add(request)
        return result.await()
    }

    override fun rules(timetable: Timetable) = ReminderRules(timetable, remindsOfClasses, looksAtDistance)
    override suspend fun agenda() = Agenda(timetable.agenda(entries.toList()), timetable)

    override suspend fun byMessage(message: String): FromMessage {
        lookup?.await()
        return FromMessage(entries.filter { message.isNotEmpty() && it.message == message })
    }

    override suspend fun apply(changes: Changes): Written? {
        hold?.await()
        if (refuses || changes.changed.any { it.before !in entries }) return null
        beforeLast = entries.toList()
        timetableBefore = timetable
        val classes = changes.timetable?.after?.classes.orEmpty() - timetable.classes.toSet()
        timetable = changes.timetable?.after ?: timetable
        val added = changes.added.mapIndexed { index, event -> event.copy(id = 100L + index, savedAt = clock) }
        val changed = changes.changed.map { it.after.copy(savedAt = clock) }
        entries.replaceAll { entry -> changed.find { it.id == entry.id } ?: entry }
        entries.addAll(added)
        writes++
        version.value++
        return Written(added + changed, version.value, classes)
    }

    override suspend fun undo(version: Int): Boolean {
        if (version != this.version.value) return false
        entries.clear()
        entries.addAll(beforeLast)
        timetable = timetableBefore
        this.version.value++
        return true
    }

    /** What "Tandai selesai" on a notification does. */
    fun changeElsewhere(old: Event, new: Event) {
        entries[entries.indexOf(old)] = new
        version.value++
    }

    fun finds(vararg items: FoundItem, sourceText: String = "") {
        result.complete(ReadResult.Found(ReadReply(items.toList(), sourceText)))
    }
}

class SheetViewModelTest {

    private val outside = FakeOutside()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val sheet = SheetViewModel(outside, scope)

    private val quiz = FoundItem(
        title = "Kuis PBO",
        date = SaidDate(relative = Relative.TOMORROW),
        startTime = "10:00",
        place = "Ruang 401",
        quotes = Quotes(title = "kuis PBO", date = "besok", time = "jam 10", place = "Ruang 401"),
    )
    private val saved = Event(id = 7, title = "Kuis PBO", date = TUESDAY, start = LocalTime.of(10, 0), message = "lama")

    private fun shared(text: String = TEXT) = Message.Text(text, isPasted = false)
    private fun pasted(text: String = TEXT, isSensitive: Boolean = false) = Message.Text(text, true, isSensitive)
    private val picture = Message.Picture(byteArrayOf(1, 2, 3))

    private fun startWithCaption() {
        sheet.expect(TEXT)
        sheet.start(picture)
    }

    private val result get() = sheet.state.value as SheetState.Result

    /** The message is read and its result is on the screen. */
    private fun readQuiz() {
        sheet.start(shared())
        outside.finds(quiz)
    }

    @Test
    fun `a shared message is read and shown`() {
        sheet.start(shared())
        assertEquals(SheetState.Reading(), sheet.state.value)
        assertEquals(listOf<ReadRequest>(ReadRequest.Text(TEXT)), outside.requests)

        outside.finds(quiz)
        val row = result.sheet.rows.single() as Row.New
        assertEquals(TUESDAY, row.event.date)
        assertEquals(TEXT, row.event.message)
    }

    @Test
    fun `nothing to read`() {
        sheet.startWithout(Missing.PICTURE_TOO_LONG)
        assertEquals(SheetState.NothingToRead(Missing.PICTURE_TOO_LONG), sheet.state.value)
    }

    @Test
    fun `a message that is empty after cleaning is nothing to read`() {
        sheet.start(shared("\u200B  \n"))
        assertEquals(SheetState.NothingToRead(Missing.NOTHING_COPIED), sheet.state.value)
        assertTrue(outside.requests.isEmpty())
    }

    @Test
    fun `starting again when the phone is turned changes nothing`() {
        readQuiz()
        val before = sheet.state.value
        sheet.start(shared())
        sheet.startWithout(Missing.NOTHING_COPIED)
        assertEquals(before, sheet.state.value)
        assertEquals(1, outside.requests.size)
    }

    @Test
    fun `a saved message is shown without asking for the consent`() {
        outside.hasConsent = false
        outside.entries.add(saved.copy(message = TEXT))
        sheet.start(shared())
        assertEquals(SheetState.AlreadySaved(FromMessage(listOf(saved.copy(message = TEXT)))), sheet.state.value)

        sheet.readAgain()
        assertEquals(SheetState.AskConsent, sheet.state.value)
    }

    @Test
    fun `reading again asks the server`() {
        outside.entries.add(saved.copy(message = TEXT))
        outside.lastAnswer = ReadRequest.Text(TEXT) to ReadReply(listOf(quiz))
        sheet.start(shared())
        sheet.readAgain()
        assertEquals(1, outside.requests.size)
    }

    @Test
    fun `nothing is sent before the consent`() {
        outside.hasConsent = false
        sheet.start(pasted("rahasia123"))
        assertEquals(SheetState.AskConsent, sheet.state.value)
        assertTrue(outside.requests.isEmpty())

        // The message is in sight there, so it is not asked about a second time.
        sheet.giveConsent()
        assertEquals(SheetState.Reading(), sheet.state.value)
    }

    @Test
    fun `nothing is sent after the consent was withdrawn while the sheet was open`() {
        sheet.start(shared())
        outside.result.complete(ReadResult.Failed(Reason.OFFLINE))
        outside.hasConsent = false
        sheet.retry()
        assertEquals(SheetState.AskConsent, sheet.state.value)
        assertEquals(1, outside.requests.size)
    }

    @Test
    fun `a password from the clipboard is looked at first`() {
        for (message in listOf(pasted("rahasia123"), pasted("kata sandi saya", isSensitive = true))) {
            val other = SheetViewModel(outside, CoroutineScope(SupervisorJob() + Dispatchers.Unconfined))
            other.start(message)
            assertEquals(SheetState.LookFirst, other.state.value)
        }
        assertTrue(outside.requests.isEmpty())
    }

    @Test
    fun `what is looked at first can still be read`() {
        sheet.start(pasted("https://kampus.example/kuis"))
        sheet.readAnyway()
        assertEquals(SheetState.Reading(), sheet.state.value)
    }

    @Test
    fun `an answer the app still has needs no server and no consent`() {
        outside.hasConsent = false
        outside.lastAnswer = ReadRequest.Text(TEXT) to ReadReply(listOf(quiz))
        sheet.start(shared())
        assertEquals(1, result.sheet.rows.size)
        assertTrue(outside.requests.isEmpty())
    }

    @Test
    fun `a message without anything for the agenda`() {
        sheet.start(shared())
        outside.finds()
        assertEquals(SheetState.NothingFound, sheet.state.value)
    }

    @Test
    fun `the form is offered when reading takes long`() {
        val slow = SheetViewModel(outside, scope, longAfterMs = 20)
        slow.start(shared())
        runBlocking { withTimeout(5_000) { slow.state.first { it == SheetState.Reading(takesLong = true) } } }
    }

    @Test
    fun `a failure has a code and can be tried again`() {
        sheet.start(shared())
        outside.result.complete(ReadResult.Failed(Reason.BUSY, requestId = "3F9A2C", retryAfter = 40))
        assertEquals(SheetState.Failed(Reason.BUSY, "P-SIBUK 3F9A2C", retryAfter = 40), sheet.state.value)

        outside.result = CompletableDeferred()
        sheet.retry()
        outside.finds(quiz)
        assertEquals(1, result.sheet.rows.size)
    }

    @Test
    fun `a text that is too long is not sent and can be made shorter`() {
        sheet.start(shared("a ".repeat(4_000)))
        val failed = sheet.state.value as SheetState.Failed
        assertEquals(Reason.TOO_LONG, failed.reason)
        assertEquals(1_999, sheet.excessOf("a ".repeat(4_000)))
        assertEquals(0, sheet.excessOf(TEXT))
        assertTrue(outside.requests.isEmpty())

        sheet.shorten(TEXT)
        assertEquals(listOf<ReadRequest>(ReadRequest.Text(TEXT)), outside.requests)
    }

    @Test
    fun `of a text with too much in it for one answer half has to go`() {
        sheet.start(shared("a ".repeat(2_000)))
        outside.result.complete(ReadResult.Failed(Reason.TOO_LONG))
        assertEquals(2_000, sheet.excessOf("a ".repeat(2_000)))
        assertEquals(0, sheet.excessOf("a ".repeat(1_000)))
    }

    @Test
    fun `the names of the senders do not make a text too long`() {
        val line = "[04/01/27 10.15] Ketua kelas dengan nama yang panjang sekali: a"
        sheet.start(shared(List(4_000) { line }.joinToString("\n")))
        assertEquals(1_999, sheet.excessOf(List(4_000) { line }.joinToString("\n")))
        assertEquals(0, sheet.excessOf(List(3_000) { line }.joinToString("\n")))
    }

    @Test
    fun `two quick taps read once`() {
        sheet.start(shared("a ".repeat(4_000)))
        outside.lookup = CompletableDeferred()
        sheet.shorten(TEXT)
        sheet.shorten(TEXT)
        outside.lookup!!.complete(Unit)
        assertEquals(1, outside.requests.size)
    }

    @Test
    fun `an emoji counts as one character, as on the server`() {
        sheet.start(shared("\uD83D\uDE4F".repeat(6_000)))
        assertEquals(SheetState.Reading(), sheet.state.value)
    }

    @Test
    fun `saving shows the entries and the first reminder`() {
        readQuiz()
        sheet.save()
        val done = sheet.state.value as SheetState.Saved
        assertEquals(listOf("Kuis PBO"), done.entries.map { it.title })
        assertEquals(LocalDateTime.of(2027, 1, 4, 19, 0), done.firstReminder)
        assertTrue(done.canRemind)
        assertTrue(done.canUndo)
    }

    @Test
    fun `an entry that starts too soon gets no reminder`() {
        sheet.start(shared())
        outside.finds(quiz.copy(date = SaidDate(relative = Relative.TODAY), startTime = "11:00"))
        sheet.save()
        val done = sheet.state.value as SheetState.Saved
        assertNull(done.firstReminder)
        assertTrue(done.canRemind)
    }

    @Test
    fun `two quick taps save once`() {
        readQuiz()
        outside.hold = CompletableDeferred()
        sheet.save()
        sheet.save()
        outside.hold!!.complete(Unit)
        sheet.save()
        assertEquals(1, outside.writes)
        assertEquals(1, outside.entries.size)
    }

    @Test
    fun `nothing changes while it is being saved`() {
        readQuiz()
        outside.hold = CompletableDeferred()
        sheet.save()
        sheet.decide { include(0, false) }
        sheet.saveByHand(EventForm(title = "Kuis", date = TUESDAY))
        assertTrue(result.sheet.rows.single().isIncluded)
    }

    @Test
    fun `a question has to be answered before saving`() {
        sheet.start(shared("Kuis PBO Jumat 9 Januari jam 10"))
        // 9 January 2027 is a Saturday.
        outside.finds(quiz.copy(date = SaidDate(day = 9, month = 1, weekday = SaidWeekday.FRIDAY)))
        val question = result.sheet.rows.single() as Row.WhichDay
        sheet.save()
        assertEquals(0, outside.writes)

        sheet.decide { pickDay(0, question.ask.options.first()) }
        sheet.save()
        assertEquals(question.ask.options.first(), outside.entries.single().date)
    }

    @Test
    fun `a row that is left out is not saved`() {
        readQuiz()
        sheet.decide { include(0, false) }
        sheet.save()
        assertEquals(0, outside.writes)
        assertTrue(sheet.state.value is SheetState.Result)
    }

    @Test
    fun `an entry that changed elsewhere stops the save`() {
        outside.entries.add(saved)
        sheet.start(shared("Kuis PBO besok pindah ke jam 13"))
        outside.finds(
            quiz.copy(action = Action.CHANGE, date = SaidDate(), oldDate = SaidDate(relative = Relative.TOMORROW),
                startTime = "13:00", place = "", quotes = Quotes()),
        )
        assertEquals(saved, (result.sheet.rows.single() as Row.Moved).before)

        val renamed = saved.copy(note = "bawa kalkulator")
        outside.changeElsewhere(saved, renamed)
        sheet.save()
        assertTrue(result.isOutdated)
        assertEquals(renamed, (result.sheet.rows.single() as Row.Moved).before)

        sheet.save()
        val moved = outside.entries.single()
        assertEquals(LocalTime.of(13, 0), moved.start)
        assertEquals("bawa kalkulator", moved.note)
    }

    @Test
    fun `the same message in two sheets is saved once`() {
        readQuiz()
        outside.lastAnswer = ReadRequest.Text(TEXT) to ReadReply(listOf(quiz))
        val second = SheetViewModel(outside, scope)
        second.start(shared())
        second.save()

        sheet.save()
        assertEquals(1, outside.entries.size)
        assertTrue(result.isOutdated)
        assertTrue(result.sheet.rows.single() is Row.Known)
    }

    @Test
    fun `the same message in two sheets is saved once, also when it is about something that is over`() {
        val over = quiz.copy(date = SaidDate(relative = Relative.TODAY), startTime = "08:00")
        sheet.start(shared())
        outside.finds(over)
        assertFalse(result.sheet.rows.single().isIncluded)
        outside.lastAnswer = ReadRequest.Text(TEXT) to ReadReply(listOf(over))
        val second = SheetViewModel(outside, scope)
        second.start(shared())
        for (one in listOf(second, sheet)) {
            one.decide { include(0, true) }
            one.save()
        }
        assertEquals(1, outside.entries.size)
        assertTrue(result.isOutdated)
    }

    @Test
    fun `undo returns to the result with the same decisions`() {
        readQuiz()
        val form = checkNotNull(result.sheet.rows.single().toForm())
        sheet.decide { edit(0, form.copy(place = "Ruang 402")) }
        sheet.save()
        assertEquals("Ruang 402", outside.entries.single().place)

        sheet.undo()
        assertTrue(outside.entries.isEmpty())
        assertEquals("Ruang 402", (result.sheet.rows.single() as Row.New).event.place)
    }

    @Test
    fun `another write ends the undo`() {
        readQuiz()
        sheet.save()
        val entry = outside.entries.single()
        outside.changeElsewhere(entry, entry.copy(state = State.DONE))
        assertFalse((sheet.state.value as SheetState.Saved).canUndo)

        sheet.undo()
        assertEquals(State.DONE, outside.entries.single().state)
    }

    @Test
    fun `writing by hand stops the reading and keeps the message`() {
        sheet.start(shared())
        sheet.saveByHand(EventForm(title = "Kuis", date = TUESDAY))
        assertEquals(TEXT, outside.entries.single().message)

        // An answer that still comes does not push what was saved away.
        outside.finds(quiz)
        assertTrue(sheet.state.value is SheetState.Saved)
    }

    @Test
    fun `reading goes on when what was written by hand could not be saved`() {
        for (isOpen in listOf(true, false)) {
            val outside = FakeOutside().apply { refuses = true }
            val sheet = SheetViewModel(outside, scope)
            if (isOpen) outside.lookup = CompletableDeferred()
            sheet.start(shared())
            outside.lookup = null
            sheet.saveByHand(EventForm(title = "Kuis", date = TUESDAY))
            assertEquals("Kuis", sheet.typed?.title)

            outside.finds(quiz)
            assertTrue(sheet.state.value is SheetState.Result)
        }
    }

    @Test
    fun `what was written by hand is still there after undo`() {
        sheet.startWithout(Missing.NOTHING_COPIED)
        sheet.saveByHand(EventForm(title = "Kuis", date = TUESDAY))
        assertEquals("", outside.entries.single().message)

        sheet.undo()
        assertEquals(SheetState.NothingToRead(Missing.NOTHING_COPIED), sheet.state.value)
        assertEquals("Kuis", sheet.typed?.title)
    }

    @Test
    fun `undo looks at the message when there was no time for that before`() {
        // The app was ended behind the form, so the form comes back to a sheet that has just begun.
        outside.lookup = CompletableDeferred()
        sheet.start(shared())
        sheet.saveByHand(EventForm(title = "Kuis", date = TUESDAY))
        outside.lookup = null
        sheet.undo()
        assertEquals(SheetState.Reading(), sheet.state.value)
    }

    @Test
    fun `a picture that is here after the form does not push away what was written`() {
        // The app was ended behind the form, and a picture takes longer to load than the form to come back.
        for (isWritten in listOf(true, false)) {
            val outside = FakeOutside()
            val sheet = SheetViewModel(outside, scope)
            sheet.expect(TEXT)
            if (!isWritten) outside.hold = CompletableDeferred()
            sheet.saveByHand(EventForm(title = "Kuis", date = TUESDAY))
            sheet.start(picture)
            outside.hold?.complete(Unit)
            assertTrue(sheet.state.value is SheetState.Saved)
            assertEquals(TEXT, sheet.caption)
            assertEquals(emptyList<ReadRequest>(), outside.requests)

            sheet.undo()
            assertTrue(outside.requests.single() is ReadRequest.Image)
        }
    }

    @Test
    fun `a picture that fails after the form came back is remembered for undo`() {
        for (isWritten in listOf(true, false)) {
            val outside = FakeOutside()
            val sheet = SheetViewModel(outside, scope)
            if (!isWritten) outside.hold = CompletableDeferred()
            sheet.saveByHand(EventForm(title = "Kuis", date = TUESDAY))
            sheet.startWithout(Missing.PICTURE_TOO_LONG)
            outside.hold?.complete(Unit)
            assertTrue(sheet.state.value is SheetState.Saved)

            sheet.undo()
            assertEquals(SheetState.NothingToRead(Missing.PICTURE_TOO_LONG), sheet.state.value)
            assertEquals("Kuis", sheet.typed?.title)
        }
    }

    @Test
    fun `undo waits for a picture that is still on its way`() {
        sheet.expect(TEXT)
        sheet.saveByHand(EventForm(title = "Kuis", date = TUESDAY))
        sheet.undo()
        assertEquals(SheetState.Opening, sheet.state.value)

        sheet.start(picture)
        assertEquals(SheetState.Reading(), sheet.state.value)
        assertTrue(outside.requests.single() is ReadRequest.Image)
        assertEquals("Kuis", sheet.typed?.title)
    }

    @Test
    fun `undo reads again what was not read yet`() {
        sheet.start(shared())
        sheet.saveByHand(EventForm(title = "Kuis", date = TUESDAY))
        sheet.undo()
        assertEquals(SheetState.Reading(), sheet.state.value)
        assertEquals(2, outside.requests.size)
    }

    @Test
    fun `a form with a mistake saves nothing`() {
        sheet.startWithout(Missing.NOTHING_COPIED)
        sheet.saveByHand(EventForm(title = "Kuis"))
        assertEquals(0, outside.writes)
    }

    @Test
    fun `a timetable is saved as weekly classes, with the first reminder`() {
        sheet.start(shared("Rabu 13.20 PBO 420"))
        val wednesday = SaidDate(weekday = SaidWeekday.WEDNESDAY)
        outside.finds(
            FoundItem(title = "PBO", kind = Kind.CLASS, date = wednesday, startTime = "13:20", weekly = true),
        )
        sheet.save()
        val done = sheet.state.value as SheetState.Saved
        assertEquals(listOf("PBO"), done.classes.map { it.name })
        assertTrue(done.entries.isEmpty())
        // A quarter of an hour before the first class.
        assertEquals(LocalDateTime.of(2027, 1, 6, 13, 5), done.firstReminder)
        assertTrue(done.canRemind)

        sheet.undo()
        assertTrue(outside.timetable.classes.isEmpty())
    }

    @Test
    fun `nothing is said about reminders that the user has switched off`() {
        outside.remindsOfClasses = false
        sheet.start(shared("Rabu 13.20 PBO 420"))
        val wednesday = SaidDate(weekday = SaidWeekday.WEDNESDAY)
        outside.finds(
            FoundItem(title = "PBO", kind = Kind.CLASS, date = wednesday, startTime = "13:20", weekly = true),
        )
        sheet.save()
        val done = sheet.state.value as SheetState.Saved
        assertNull(done.firstReminder)
        assertFalse(done.canRemind)
    }

    @Test
    fun `looking how far the campus is does not count as the first reminder`() {
        outside.looksAtDistance = true
        sheet.start(shared("Rabu 13.20 PBO 420"))
        val wednesday = SaidDate(weekday = SaidWeekday.WEDNESDAY)
        outside.finds(
            FoundItem(title = "PBO", kind = Kind.CLASS, date = wednesday, startTime = "13:20", weekly = true),
        )
        sheet.save()
        assertEquals(LocalDateTime.of(2027, 1, 6, 13, 5), (sheet.state.value as SheetState.Saved).firstReminder)
    }

    @Test
    fun `leaving the sheet stops the reading`() {
        sheet.start(shared())
        scope.cancel()
        outside.finds(quiz)
        assertEquals(SheetState.Reading(), sheet.state.value)
    }

    @Test
    fun `a picture is compared with the agenda after reading`() {
        outside.entries.add(saved.copy(message = TEXT))
        sheet.start(picture)
        outside.finds(quiz, sourceText = TEXT)
        assertTrue(sheet.state.value is SheetState.AlreadySaved)

        // It was read just now, so "Baca lagi" shows that answer.
        sheet.readAgain()
        assertTrue(result.sheet.rows.single() is Row.Known)
        assertEquals(1, outside.requests.size)
    }

    @Test
    fun `an entry from a picture keeps the text that was read in it`() {
        sheet.start(picture)
        outside.finds(quiz, sourceText = TEXT)
        sheet.save()
        assertEquals(TEXT, outside.entries.single().message)
    }

    @Test
    fun `the caption of a picture can be read as well`() {
        startWithCaption()
        outside.finds()
        sheet.readCaption()
        assertEquals(ReadRequest.Text(TEXT), outside.requests.last())
    }

    @Test
    fun `the caption waits as long as there is something of the picture to save`() {
        startWithCaption()
        outside.finds(quiz, sourceText = "Kuis PBO, Selasa jam 10")
        sheet.readCaption()
        assertEquals(1, result.sheet.rows.size)
        assertEquals(1, outside.requests.size)

        sheet.save()
        sheet.readCaption()
        assertEquals(ReadRequest.Text(TEXT), outside.requests.last())
        assertEquals(1, outside.entries.size)
    }

    @Test
    fun `the caption waits as long as the picture can be tried again`() {
        startWithCaption()
        outside.result.complete(ReadResult.Failed(Reason.OFFLINE))
        assertTrue(sheet.state.value is SheetState.Failed)
        sheet.readCaption()
        assertEquals(TEXT, sheet.caption)
        assertEquals(1, outside.requests.size)

        outside.result = CompletableDeferred()
        sheet.retry()
        assertTrue(outside.requests.last() is ReadRequest.Image)
    }

    @Test
    fun `what was saved by hand for a picture does not come back in the form for its caption`() {
        startWithCaption()
        outside.finds()
        sheet.saveByHand(EventForm(title = "Kuis", date = TUESDAY))
        sheet.readCaption()
        assertNull(sheet.typed)
    }

    @Test
    fun `a picture without a caption has nothing more to read`() {
        sheet.start(picture)
        outside.finds()
        sheet.readCaption()
        assertEquals(SheetState.NothingFound, sheet.state.value)
    }
}

class ExampleTest {

    private val example = Example.from(File("src/main/assets/example.json").readText())

    @Test
    fun `the example is one class for tomorrow, and is not saved`() {
        val outside = FakeOutside(hasConsent = false)
        val sheet = SheetViewModel(outside, CoroutineScope(SupervisorJob() + Dispatchers.Unconfined))
        // Also in the middle of the night, when the app would ask for the day of sending.
        outside.clock = NOW.toLocalDate().atTime(1, 0)
        sheet.startExample(example)

        val result = sheet.state.value as SheetState.Result
        assertTrue(result.isExample)
        val row = result.sheet.rows.single() as Row.New
        assertEquals(TUESDAY, row.event.date)
        assertEquals(listOf("laptop"), row.event.bring)
        assertFalse(row.event.isOver(outside.clock))
        assertTrue(result.sheet.isReady)

        sheet.save()
        assertEquals(0, outside.writes)
        assertTrue(outside.requests.isEmpty())
    }

    @Test
    fun `every quote of the example stands in its text`() {
        with(example.reply.items.single().quotes) {
            for (quote in listOf(title, date, time, place, bring)) assertTrue(quote, quote in example.text)
        }
    }
}

class FailureCodeTest {

    @Test
    fun `every reason has its own code`() {
        val codes = Reason.entries.map { failureCode(it, "3F9A2C", NOW) }
        assertEquals(Reason.entries.size, codes.toSet().size)
        assertNotNull(codes.find { it == "P-SIBUK 3F9A2C" })
    }

    @Test
    fun `without an answer the hour stands in for the id`() {
        assertEquals("P-SAMBUNG 10.32", failureCode(Reason.OFFLINE, "", NOW))
    }
}
