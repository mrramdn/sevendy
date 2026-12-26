package io.github.mrramdn.sevendy.sheet

import android.content.res.Resources
import androidx.annotation.StringRes
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.Wording
import io.github.mrramdn.sevendy.net.Reason
import java.time.Duration

private const val SECONDS_A_MINUTE = 60

/** What a button at the bottom of the sheet can do when there is only something to say. */
enum class Step(@StringRes val words: Int) {
    WRITE(R.string.write_yourself),
    CLOSE(R.string.close),
    RETRY(R.string.sheet_retry),
    SHORTEN(R.string.sheet_read),
    PICK_PHOTO(R.string.sheet_pick_photo),
    OPEN_AGENDA(R.string.open_agenda),
    READ_AGAIN(R.string.sheet_read_again),
    READ_ANYWAY(R.string.sheet_read_anyway),
}

/** A title, one or two sentences and two buttons, for when there is nothing to choose or to save. */
data class SheetNotice(
    val title: String,
    val text: String,
    val main: Step,
    val second: Step,
    /** For whoever wants to report it, or empty. */
    val code: String = "",
)

/** Null when [state] has more to show than a [SheetNotice]. */
fun noticeOf(state: SheetState, isPicture: Boolean, resources: Resources): SheetNotice? = with(resources) {
    when (state) {
        is SheetState.NothingToRead -> nothing(state.why)
        is SheetState.AlreadySaved -> SheetNotice(
            getString(R.string.sheet_known), getString(R.string.sheet_already_text),
            main = Step.OPEN_AGENDA, second = Step.READ_AGAIN,
        )
        SheetState.LookFirst -> SheetNotice(
            getString(R.string.sheet_look_title), getString(R.string.sheet_look_text),
            main = Step.CLOSE, second = Step.READ_ANYWAY,
        )
        SheetState.NothingFound -> SheetNotice(
            getString(if (isPicture) R.string.sheet_none_picture_title else R.string.sheet_none_title),
            getString(R.string.sheet_none_text), main = Step.WRITE, second = Step.CLOSE,
        )
        is SheetState.Failed -> failed(state, isPicture)
        is SheetState.Opening, is SheetState.AskConsent, is SheetState.Reading, is SheetState.Result,
        is SheetState.Saved,
        -> null
    }
}

private fun Resources.nothing(why: Missing): SheetNotice {
    val (title, text) = when (why) {
        Missing.NOTHING_COPIED -> R.string.sheet_nothing_title to R.string.sheet_nothing_text
        Missing.PICTURE_COPIED -> R.string.sheet_picture_copied_title to R.string.sheet_picture_copied_text
        Missing.PICTURE_UNREADABLE -> R.string.sheet_unreadable_title to R.string.sheet_unreadable_text
        Missing.PICTURE_TOO_LONG -> R.string.sheet_long_picture_title to R.string.sheet_long_picture_text
    }
    return SheetNotice(getString(title), getString(text), main = Step.PICK_PHOTO, second = Step.WRITE)
}

private fun Resources.failed(state: SheetState.Failed, isPicture: Boolean): SheetNotice {
    fun notice(@StringRes title: Int, text: String, main: Step, second: Step) =
        SheetNotice(getString(title), text, main, second, state.code)
    return when (state.reason) {
        Reason.OFFLINE -> notice(
            R.string.sheet_offline_title, getString(R.string.sheet_offline_text), Step.RETRY, Step.WRITE,
        )
        Reason.SLOW -> notice(R.string.sheet_slow_title, getString(R.string.sheet_slow_text), Step.RETRY, Step.WRITE)
        Reason.BUSY -> notice(R.string.sheet_busy_title, busy(state.retryAfter), Step.RETRY, Step.WRITE)
        Reason.QUOTA -> notice(R.string.sheet_quota_title, getString(R.string.sheet_quota_text), Step.WRITE, Step.CLOSE)
        Reason.UNREADABLE -> if (isPicture) {
            val text = getString(R.string.sheet_picture_not_read_text)
            notice(R.string.sheet_picture_not_read_title, text, Step.PICK_PHOTO, Step.WRITE)
        } else {
            notice(R.string.sheet_not_read_title, getString(R.string.sheet_not_read_text), Step.WRITE, Step.CLOSE)
        }
        // Of a picture there is no text to make shorter.
        Reason.TOO_LONG -> if (isPicture) {
            val text = getString(R.string.sheet_too_much_picture_text)
            notice(R.string.sheet_too_much_picture_title, text, Step.PICK_PHOTO, Step.WRITE)
        } else {
            notice(R.string.sheet_too_long_title, getString(R.string.sheet_too_long_text), Step.SHORTEN, Step.WRITE)
        }
        Reason.BROKEN -> notice(
            R.string.sheet_broken_title, getString(R.string.sheet_broken_text), Step.RETRY, Step.WRITE,
        )
    }
}

private fun Resources.busy(seconds: Int?): String = when {
    seconds == null -> getString(R.string.sheet_busy_text)
    seconds < SECONDS_A_MINUTE -> getString(R.string.sheet_busy_seconds_text, Wording.number(seconds))
    else -> getString(R.string.sheet_busy_minutes_text, Wording.duration(Duration.ofSeconds(seconds.toLong())))
}
