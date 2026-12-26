package io.github.mrramdn.sevendy.sheet

import io.github.mrramdn.sevendy.SevendyApp
import io.github.mrramdn.sevendy.core.Agenda
import io.github.mrramdn.sevendy.core.Changes
import io.github.mrramdn.sevendy.core.ReadReply
import io.github.mrramdn.sevendy.core.ReminderRules
import io.github.mrramdn.sevendy.core.Timetable
import io.github.mrramdn.sevendy.data.FromMessage
import io.github.mrramdn.sevendy.data.Written
import io.github.mrramdn.sevendy.net.ReadRequest
import io.github.mrramdn.sevendy.net.ReadResult
import java.time.LocalDateTime
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

/** What the sheet needs from the app. An interface, so that its tests need no phone. */
interface Outside {
    val hasConsent: Boolean

    /** Goes up after every write to the agenda. */
    val version: StateFlow<Int>

    fun now(): LocalDateTime
    fun giveConsent()

    /** The answer the app still has for this message, or null. */
    fun answerTo(request: ReadRequest): ReadReply?
    suspend fun read(request: ReadRequest): ReadResult

    fun rules(timetable: Timetable): ReminderRules
    suspend fun agenda(): Agenda
    suspend fun byMessage(message: String): FromMessage

    /** This and [undo] throw an SQLException when the phone has no free space left. */
    suspend fun apply(changes: Changes): Written?
    suspend fun undo(version: Int): Boolean
}

class AppOutside(private val app: SevendyApp) : Outside {

    override val hasConsent: Boolean get() = app.consent.givenOn != null
    override val version: StateFlow<Int> get() = app.store.version

    override fun now(): LocalDateTime = app.now()
    override fun giveConsent() = app.consent.give(now().toLocalDate())

    override fun answerTo(request: ReadRequest): ReadReply? = app.answerTo(request)
    override suspend fun read(request: ReadRequest): ReadResult = app.read(request)

    override fun rules(timetable: Timetable): ReminderRules = app.choices.rules(timetable)
    override suspend fun agenda(): Agenda = app.store.agenda()
    override suspend fun byMessage(message: String): FromMessage = app.store.byMessage(message)

    // Whoever taps the save button and closes the sheet at once still wants it saved.
    override suspend fun apply(changes: Changes): Written? = withContext(NonCancellable) { app.store.apply(changes) }
    override suspend fun undo(version: Int): Boolean = withContext(NonCancellable) { app.store.undo(version) }
}
