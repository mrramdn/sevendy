package io.github.mrramdn.sevendy.sheet

import android.database.SQLException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.Agenda
import io.github.mrramdn.sevendy.core.Changes
import io.github.mrramdn.sevendy.core.ChatMessage
import io.github.mrramdn.sevendy.core.ChatText
import io.github.mrramdn.sevendy.core.CleanText
import io.github.mrramdn.sevendy.core.EventForm
import io.github.mrramdn.sevendy.core.MessageSheet
import io.github.mrramdn.sevendy.core.ReadReply
import io.github.mrramdn.sevendy.core.Reminders
import io.github.mrramdn.sevendy.core.State
import io.github.mrramdn.sevendy.core.classId
import io.github.mrramdn.sevendy.data.Written
import io.github.mrramdn.sevendy.intake.looksLikeMessage
import io.github.mrramdn.sevendy.net.ReadRequest
import io.github.mrramdn.sevendy.net.ReadResult
import io.github.mrramdn.sevendy.net.Reason
import io.github.mrramdn.sevendy.sheet.SheetState.AlreadySaved
import io.github.mrramdn.sevendy.sheet.SheetState.AskConsent
import io.github.mrramdn.sevendy.sheet.SheetState.Failed
import io.github.mrramdn.sevendy.sheet.SheetState.LookFirst
import io.github.mrramdn.sevendy.sheet.SheetState.NothingFound
import io.github.mrramdn.sevendy.sheet.SheetState.NothingToRead
import io.github.mrramdn.sevendy.sheet.SheetState.Opening
import io.github.mrramdn.sevendy.sheet.SheetState.Reading
import io.github.mrramdn.sevendy.sheet.SheetState.Result
import io.github.mrramdn.sevendy.sheet.SheetState.Saved
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** So many characters the server reads at once. */
private const val MAX_LENGTH = 6_000

/** The server counts the same way: in characters, not in the pairs that Kotlin uses for an emoji. */
private val CleanText.length: Int get() = text.codePointCount(0, text.length)

/** After this the form is offered as well. */
private const val LONG_AFTER_MS = 10_000L

/**
 * One message, from the moment it comes in until its entries are saved. Everything runs on one thread, and every
 * function does nothing when the sheet shows something else than what it is for, so a double tap cannot do any harm.
 */
class SheetViewModel(
    private val outside: Outside,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    private val longAfterMs: Long = LONG_AFTER_MS,
) : ViewModel(scope) {

    private val shown = MutableStateFlow<SheetState>(Opening)
    val state: StateFlow<SheetState> = shown.asStateFlow()

    /** What came in, to keep it in sight. */
    var message: Message? = null
        private set

    /** Why there is no message, once that is known. */
    var missing: Missing? = null
        private set

    /** False once the message is here, or once it is known that none will come. */
    val isWaiting: Boolean get() = message == null && missing == null

    /** The text that came with a picture, until that is read as well. */
    var caption = ""
        private set

    /** What Claude reads, and what is saved with the entries. Of a picture only known after reading. */
    private var clean = CleanText(emptyList())

    /** The answer for a picture whose text turned out to be in the agenda already. */
    private var unseenReply: ReadReply? = null

    private val full = MutableStateFlow<Int?>(null)

    /** The line for a phone without free space, because then nothing is written. Null when it could be written. */
    val noSpace: StateFlow<Int?> = full.asStateFlow()

    private var reading: Job? = null
    private var writing: Job? = null

    /** Where "Urungkan" goes back to. */
    private var beforeSave: SheetState = Opening

    /** What was written by hand before "Urungkan", so that nobody has to type it again. */
    var typed: EventForm? = null
        private set

    /** A picture is on its way, and [caption] came with it. That is there at once, and can be needed before it. */
    fun expect(caption: String) {
        if (shown.value == Opening && message == null) this.caption = caption
    }

    /** Does nothing the second time, so turning the phone changes nothing. */
    fun start(message: Message) {
        if (this.message != null) return
        when {
            // Android ended the app behind the form, and that was filled in before the picture was here again.
            isWriting || shown.value is Saved -> this.message = message
            shown.value == Opening -> open(message)
        }
    }

    fun startWithout(why: Missing) {
        if (!isWaiting) return
        missing = why
        // What was written by hand goes first here too, and "Urungkan" comes back to this.
        if (!isWriting) goOn()
    }

    /**
     * Does what had to wait for a form that came back: the reading that was stopped, or opening the message. Without a
     * message there is nothing to do yet, because a picture is still loading then.
     */
    private fun goOn() {
        if (shown.value is Reading) return work { send() }
        if (shown.value != Opening) return
        message?.let { return open(it) }
        missing?.let { shown.value = NothingToRead(it) }
    }

    /** Nothing of it is sent or saved, and it is not compared with the agenda. */
    fun startExample(example: Example) {
        if (shown.value != Opening || message != null) return
        message = Message.Text(example.text, isPasted = false)
        val today = outside.now().toLocalDate()
        clean = CleanText(listOf(ChatMessage(example.text, sentOn = today)))
        val sheet = MessageSheet(clean, example.reply.items, agenda = emptyList(), outside.now())
        shown.value = Result(sheet, isExample = true)
    }

    private fun open(message: Message) {
        this.message = message
        unseenReply = null
        clean = if (message is Message.Text) cleaned(message.text) else CleanText(emptyList())
        if (message is Message.Text && clean.text.isEmpty()) {
            shown.value = NothingToRead(Missing.NOTHING_COPIED)
            return
        }
        work {
            // The agenda needs no server, so this comes before the consent.
            val saved = outside.byMessage(clean.text)
            val answer = outside.answerTo(request())
            when {
                !saved.isEmpty -> shown.value = AlreadySaved(saved)
                answer != null -> received(answer)
                !outside.hasConsent -> shown.value = AskConsent
                message is Message.Text && message.mayBeSomethingElse() -> shown.value = LookFirst
                else -> send()
            }
        }
    }

    /** For a note days count from its own day, also when the text of it was made shorter here. */
    private val writtenOn: LocalDate? get() = (message as? Message.Text)?.writtenOn

    private fun cleaned(text: String): CleanText = ChatText.clean(text, outside.now().toLocalDate(), writtenOn)

    private fun Message.Text.mayBeSomethingElse(): Boolean = isPasted && (isSensitive || !looksLikeMessage(text))

    private fun request(): ReadRequest = when (val message = message) {
        is Message.Picture -> ReadRequest.Image(message.jpeg)
        else -> ReadRequest.Text(clean.text)
    }

    /** "Setuju dan baca". The message is in sight there, so it does not have to be looked at once more. */
    fun giveConsent() {
        if (shown.value != AskConsent) return
        outside.giveConsent()
        work { send() }
    }

    /** "Tetap baca" */
    fun readAnyway() {
        if (shown.value == LookFirst) work { send() }
    }

    /** "Coba lagi" */
    fun retry() {
        if (shown.value is Failed) work { send() }
    }

    /** "Baca lagi" */
    fun readAgain() {
        if (shown.value !is AlreadySaved) return
        // A picture was read just now, and nobody has seen the answer.
        val reply = unseenReply
        work { if (reply != null) show(reply) else send() }
    }

    /** How many characters of [text] still have to go. The names of the senders do not count, they are not sent. */
    fun excessOf(text: String): Int {
        val limit = (shown.value as? Failed)?.limit ?: return 0
        return maxOf(0, cleaned(text).length - limit)
    }

    /** What is left of a text that was too long. */
    fun shorten(text: String) {
        if (shown.value is Failed) open(Message.Text(text, isPasted = false, writtenOn = writtenOn))
    }

    /** "Baca keterangannya", the text that came with a picture. */
    fun readCaption() {
        val text = caption
        if (text.isBlank() || !shown.value.isDone || isWriting) return
        caption = ""
        // What was written by hand for the picture is saved already.
        if (shown.value is Saved) typed = null
        open(Message.Text(text, isPasted = false))
    }

    /** All reading goes through here: there is never more than one, and [saveByHand] can stop it. */
    private fun work(block: suspend () -> Unit) {
        reading?.cancel()
        full.value = null
        reading = viewModelScope.launch { block() }
    }

    private suspend fun send() {
        if (clean.length > MAX_LENGTH) {
            shown.value = failed(ReadResult.Failed(Reason.TOO_LONG), MAX_LENGTH)
            return
        }
        // Nothing leaves the phone without it, also when it was withdrawn while this sheet was open.
        if (!outside.hasConsent) {
            shown.value = AskConsent
            return
        }
        shown.value = Reading()
        val result = coroutineScope {
            val patience = launch {
                delay(longAfterMs)
                shown.value = Reading(takesLong = true)
            }
            outside.read(request()).also { patience.cancel() }
        }
        when (result) {
            is ReadResult.Found -> received(result.reply)
            // There is more in it than fits in one answer. Half of it should.
            is ReadResult.Failed ->
                shown.value = failed(result, limit = (clean.length / 2).takeIf { result.reason == Reason.TOO_LONG })
        }
    }

    private fun failed(result: ReadResult.Failed, limit: Int?) = Failed(
        result.reason,
        failureCode(result.reason, result.requestId, outside.now()),
        result.retryAfter,
        limit,
    )

    private suspend fun received(reply: ReadReply) {
        if (message is Message.Picture && reply.sourceText.isNotBlank()) {
            clean = CleanText(listOf(ChatMessage(reply.sourceText, sentOn = null)))
            val saved = outside.byMessage(clean.text)
            if (!saved.isEmpty) {
                unseenReply = reply
                shown.value = AlreadySaved(saved)
                return
            }
        }
        show(reply)
    }

    private suspend fun show(reply: ReadReply) {
        shown.value = when {
            reply.items.isEmpty() -> NothingFound
            else -> {
                val agenda = outside.agenda()
                Result(MessageSheet(clean, reply.items, agenda.events, outside.now(), agenda.timetable))
            }
        }
    }

    /** One decision of the user in the result: `decide { pickDay(item, day) }`. */
    fun decide(change: MessageSheet.() -> MessageSheet) {
        val result = shown.value as? Result ?: return
        if (isWriting) return
        full.value = null
        shown.value = result.copy(sheet = result.sheet.change(), isOutdated = false)
    }

    /** The save button. */
    fun save() {
        val result = shown.value as? Result ?: return
        if (result.isExample || !result.sheet.isReady) return
        // The store only looks at entries that change. A new one can be there by now, from the same message in another
        // sheet.
        write({ result.sheet.takeIf { it.now().isStill(it) }?.changes() }) {
            // Something was changed elsewhere. The same decisions, on the agenda as it is now.
            shown.value = result.copy(sheet = result.sheet.now(), isOutdated = true)
        }
    }

    /** Saves what was written in the form, with the message it was written from. */
    fun saveByHand(form: EventForm) {
        if (shown.value is Saved || isWriting) return
        // An answer that still comes is not waited for.
        reading?.cancel()
        typed = form
        write({ outside.agenda().adding(form, outside.now().toLocalDate(), clean.text) }) {
            // Only possible when the timetable was written between reading it and saving. The form is still there.
            goOn()
        }
    }

    private val isWriting: Boolean get() = writing?.isActive == true

    /** [changes] gives null when they are outdated already. */
    private fun write(changes: suspend () -> Changes?, onOutdated: suspend () -> Unit) {
        if (isWriting) return
        val before = shown.value
        full.value = null
        writing = viewModelScope.launch {
            val new = changes()
            if (new?.isEmpty == true) return@launch
            val written = try {
                new?.let { outside.apply(it) }
            } catch (e: SQLException) {
                goOn()
                full.value = R.string.sheet_full
                return@launch
            }
            if (written == null) {
                onOutdated()
            } else {
                beforeSave = before
                shown.value = saved(written, outside.agenda())
                watchUndo(written.version)
            }
        }
    }

    private fun saved(written: Written, agenda: Agenda): Saved {
        val classes = written.classes.map { it.id }.toSet()
        val news = written.events + agenda.events.filter { it.classId in classes }
        // An hour before a class the app may only look at the distance, and most of the time that shows nothing.
        val rules = outside.rules(agenda.timetable).copy(looksAtDistance = false)
        val firstReminder = Reminders.next(news, after = outside.now(), rules)
        val canRemind = written.events.any { it.state == State.ACTIVE } ||
            rules.remindsOfClasses && written.classes.isNotEmpty()
        return Saved(written.events, written.classes, written.version, firstReminder, canRemind)
    }

    /** "Urungkan" would take back something else once there is another write. */
    private fun watchUndo(version: Int) {
        viewModelScope.launch {
            outside.version.first { it > version }
            val saved = shown.value
            if (saved is Saved && saved.version == version) shown.value = saved.copy(canUndo = false)
        }
    }

    /** "Urungkan": takes back everything this message did. */
    fun undo() {
        val saved = shown.value as? Saved ?: return
        if (!saved.canUndo || isWriting) return
        full.value = null
        writing = viewModelScope.launch {
            val isUndone = try {
                outside.undo(saved.version)
            } catch (e: SQLException) {
                full.value = R.string.sheet_full_at_undo
                return@launch
            }
            val before = beforeSave
            shown.value = when {
                !isUndone -> saved.copy(canUndo = false)
                before is Result -> before.copy(sheet = before.sheet.now())
                else -> before
            }
            if (isUndone) goOn()
        }
    }

    private suspend fun MessageSheet.now(): MessageSheet {
        val agenda = outside.agenda()
        return withAgenda(agenda.events, outside.now(), agenda.timetable)
    }
}
