package io.github.mrramdn.sevendy.form

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.activity.result.contract.ActivityResultContract
import androidx.annotation.StringRes
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.EventForm
import io.github.mrramdn.sevendy.core.Kind
import io.github.mrramdn.sevendy.core.sevendyJson
import java.time.Duration

private const val FORM = "form"
private const val OPENED = "opened"
private const val TITLE = "title"
private const val WEEKLY = "weekly"
private const val IS_NEW = "is_new"
private const val ENTRY_ID = "entry_id"
private const val CLASS_ID = "class_id"
private const val MESSAGE = "message"
private const val NOTICE = "notice"
private const val MINUTES = "minutes"
private const val HAS_MORE = "has_more"
private const val OFFERS_AGENDA = "offers_agenda"
private const val SAVE = "save"
private const val DELETE = "delete"
private const val FILLED = "filled"
private const val END = "end"

/** What the form offers about coming back every week. */
enum class Weekly {
    /** Nothing, because it stands in the agenda once. */
    NEVER,

    /** The switch "Setiap minggu". */
    CHOICE,

    /** For one session of a class: "Kali ini saja" or "Seterusnya". */
    SESSION,

    /** Nothing either, because it is a weekly class itself. */
    ALWAYS,
}

/** What the form is opened with. */
data class FormRequest(
    val form: EventForm,
    @StringRes val title: Int = if (form.kind == Kind.DEADLINE) R.string.add_task else R.string.add_entry,
    val weekly: Weekly = Weekly.CHOICE,
    /** Something new can be on several weekdays at once. */
    val isNew: Boolean = true,
    /** The entry in the agenda that is changed, and the weekly class it belongs to. 0 when there is none. */
    val entryId: Long = 0,
    val classId: Long = 0,
    /** Offers "Simpan, lalu tambah lagi". */
    val hasMore: Boolean = false,
    /** The announcement it is written from, to keep it in sight. */
    val message: String = "",
    /** Offers "Lihat jadwal", for a class that has to be changed there. */
    val offersAgenda: Boolean = false,
    /** A line above the fields, such as "Basis Data tersimpan". */
    val notice: String = "",
    /** How long the one before it took. The end is filled in with that as soon as there is a start. */
    val minutes: Int? = null,
    @StringRes val save: Int = R.string.save,
    /** What is on the button to get rid of it, or null when there is none. */
    @StringRes val delete: Int? = null,
    /** What was filled in before, when it could not be saved. The form begins with that instead of [form]. */
    val typed: EventForm? = null,
) {
    /** The same form with everything that is in [result], and [notice] says why it is there again. */
    fun again(result: FormResult, notice: String) = copy(typed = result.form, notice = notice)

    companion object {

        /** An empty form for one more of the same kind as [filled], for "Simpan, lalu tambah lagi". */
        fun after(filled: EventForm, context: Context): FormRequest {
            val (start, end) = filled.start to filled.end
            val length = if (start == null || end == null) null else Duration.between(start, end)
            return FormRequest(
                form = EventForm(kind = filled.kind, isWeekly = filled.isWeekly),
                hasMore = true,
                notice = context.getString(R.string.saved_named, filled.title.trim()),
                minutes = length?.toMinutes()?.toInt()?.takeIf { it > 0 },
            )
        }
    }
}

enum class FormEnd { SAVE, SAVE_AND_MORE, DELETE, SHOW_AGENDA }

/** What was filled in. [opened] is what the form began with, so that what was changed can be told from the rest. */
data class FormResult(val form: EventForm, val end: FormEnd, val opened: EventForm)

/**
 * Opens the form and gives back what was filled in, or null when it was left. The form saves nothing itself: whoever
 * opened it knows what it is for.
 */
class FormContract : ActivityResultContract<FormRequest, FormResult?>() {

    override fun createIntent(context: Context, input: FormRequest): Intent = Intent(context, FormActivity::class.java)
        .putExtra(FORM, input.form.toJson())
        .putExtra(TITLE, input.title)
        .putExtra(WEEKLY, input.weekly.name)
        .putExtra(IS_NEW, input.isNew)
        .putExtra(ENTRY_ID, input.entryId)
        .putExtra(CLASS_ID, input.classId)
        .putExtra(MESSAGE, input.message)
        .putExtra(NOTICE, input.notice)
        .putExtra(MINUTES, input.minutes ?: 0)
        .putExtra(HAS_MORE, input.hasMore)
        .putExtra(OFFERS_AGENDA, input.offersAgenda)
        .putExtra(SAVE, input.save)
        .putExtra(DELETE, input.delete ?: 0)
        .putExtra(FILLED, input.typed?.toJson())

    override fun parseResult(resultCode: Int, intent: Intent?): FormResult? {
        if (resultCode != Activity.RESULT_OK || intent == null) return null
        val end = FormEnd.valueOf(checkNotNull(intent.getStringExtra(END)))
        return FormResult(intent.form(FORM), end, intent.form(OPENED))
    }

    companion object {

        fun requestOf(intent: Intent) = FormRequest(
            form = intent.form(FORM),
            title = intent.getIntExtra(TITLE, R.string.add_entry),
            weekly = Weekly.valueOf(checkNotNull(intent.getStringExtra(WEEKLY))),
            isNew = intent.getBooleanExtra(IS_NEW, true),
            entryId = intent.getLongExtra(ENTRY_ID, 0),
            classId = intent.getLongExtra(CLASS_ID, 0),
            message = intent.getStringExtra(MESSAGE).orEmpty(),
            notice = intent.getStringExtra(NOTICE).orEmpty(),
            minutes = intent.getIntExtra(MINUTES, 0).takeIf { it != 0 },
            hasMore = intent.getBooleanExtra(HAS_MORE, false),
            offersAgenda = intent.getBooleanExtra(OFFERS_AGENDA, false),
            save = intent.getIntExtra(SAVE, R.string.save),
            delete = intent.getIntExtra(DELETE, 0).takeIf { it != 0 },
            typed = if (intent.getStringExtra(FILLED) == null) null else intent.form(FILLED),
        )

        fun resultOf(result: FormResult): Intent = Intent()
            .putExtra(FORM, result.form.toJson())
            .putExtra(END, result.end.name)
            .putExtra(OPENED, result.opened.toJson())

        private fun Intent.form(name: String): EventForm =
            sevendyJson.decodeFromString(EventForm.serializer(), checkNotNull(getStringExtra(name)))

        private fun EventForm.toJson(): String = sevendyJson.encodeToString(EventForm.serializer(), this)
    }
}
