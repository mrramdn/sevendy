package io.github.mrramdn.sevendy.sheet

import io.github.mrramdn.sevendy.core.Event
import io.github.mrramdn.sevendy.core.MessageSheet
import io.github.mrramdn.sevendy.core.WeeklyClass
import io.github.mrramdn.sevendy.core.Wording
import io.github.mrramdn.sevendy.data.FromMessage
import io.github.mrramdn.sevendy.net.Reason
import java.time.LocalDate
import java.time.LocalDateTime

/** What came in to be read. */
sealed interface Message {
    /**
     * [isSensitive]: the app it was copied from says that it is a password or something like it. [writtenOn] is only
     * there for a note of the user: the day it belongs to.
     */
    data class Text(
        val text: String,
        val isPasted: Boolean,
        val isSensitive: Boolean = false,
        val writtenOn: LocalDate? = null,
    ) : Message

    /** A JPEG as Picture.load makes it. */
    class Picture(val jpeg: ByteArray) : Message
}

/** Why there is nothing to read. */
enum class Missing { NOTHING_COPIED, PICTURE_COPIED, PICTURE_UNREADABLE, PICTURE_TOO_LONG }

/** What the sheet shows. */
sealed interface SheetState {

    /** The message is not there yet, for example while a shared picture is made smaller. */
    data object Opening : SheetState

    data class NothingToRead(val why: Missing) : SheetState

    /** [saved] is what this message brought or changed before. */
    data class AlreadySaved(val saved: FromMessage) : SheetState

    data object AskConsent : SheetState

    /** What was copied may be something else than an announcement. */
    data object LookFirst : SheetState

    /** [takesLong]: time to offer the form as well. */
    data class Reading(val takesLong: Boolean = false) : SheetState

    /** [isOutdated]: something was changed elsewhere, so nothing was saved and the rows are new. */
    data class Result(
        val sheet: MessageSheet,
        val isOutdated: Boolean = false,
        val isExample: Boolean = false,
    ) : SheetState

    data object NothingFound : SheetState

    /** [limit]: so many characters the text may still have, only when it is too long. */
    data class Failed(
        val reason: Reason,
        val code: String,
        val retryAfter: Int? = null,
        val limit: Int? = null,
    ) : SheetState

    /**
     * [firstReminder] is null when none will come. That is only worth saying when one [canRemind]: not for something
     * that was cancelled, or when the user has switched the reminders for classes off. [canUndo] ends when something
     * else is written, for example "Tandai selesai" on a notification.
     */
    data class Saved(
        val entries: List<Event>,
        val classes: List<WeeklyClass>,
        val version: Int,
        val firstReminder: LocalDateTime?,
        val canRemind: Boolean,
        val canUndo: Boolean = true,
    ) : SheetState
}

/** True when nothing is lost when something else is read: there is nothing (more) to wait for, to answer or to save. */
val SheetState.isDone: Boolean
    get() = when (this) {
        SheetState.Opening, SheetState.AskConsent, SheetState.LookFirst, is SheetState.Reading -> false
        is SheetState.Result -> sheet.rows.none { it.isIncluded }
        // Any other failure can be gone at the next try.
        is SheetState.Failed -> reason == Reason.UNREADABLE || reason == Reason.TOO_LONG
        is SheetState.NothingToRead, is SheetState.AlreadySaved, SheetState.NothingFound, is SheetState.Saved -> true
    }

/** What a user can report: "P-SIBUK 3F9A2C". The second part finds the request in the server's log, or is the hour. */
fun failureCode(reason: Reason, requestId: String, now: LocalDateTime): String {
    val cause = when (reason) {
        Reason.OFFLINE -> "P-SAMBUNG"
        Reason.SLOW -> "P-LAMA"
        Reason.BUSY -> "P-SIBUK"
        Reason.QUOTA -> "P-JATAH"
        Reason.UNREADABLE -> "P-BACA"
        Reason.TOO_LONG -> "P-PANJANG"
        Reason.BROKEN -> "P-RUSAK"
    }
    return "$cause ${requestId.ifEmpty { Wording.time(now.toLocalTime()) }}"
}
