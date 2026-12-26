package io.github.mrramdn.sevendy.details

import android.content.Context
import android.text.TextUtils
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.Attendance
import io.github.mrramdn.sevendy.core.Presence
import io.github.mrramdn.sevendy.core.Wording
import io.github.mrramdn.sevendy.note.NoteRequest
import io.github.mrramdn.sevendy.remind.ReminderStatus
import io.github.mrramdn.sevendy.ui.hasLargeText

/** Where a tap on a row leads. */
sealed interface Target {
    /** A page in the browser, or a place on the map. */
    data class Address(val address: String) : Target

    data class OneNote(val request: NoteRequest) : Target

    data class OneCourse(val classId: Long) : Target
}

/** One line below the head: a small name with what it is under it. */
data class DetailsRow(
    val label: String,
    val value: String,
    val target: Target? = null,
    /** The longest text that a choice on the sheet can bring here, if any. The row is high enough for that at once. */
    val longest: String = "",
)

/** Only what is there. Without [hasCourse] it does not say which course it is, because the sheet lies over its page. */
fun Details.rows(context: Context, hasCourse: Boolean = true): List<DetailsRow> {
    val reminders = DetailsRow(
        context.getString(R.string.details_reminder), reminderWords(context, reminder),
        longest = reminderWords(context, mostReminders),
    )
    val rows = listOfNotNull(
        note?.let {
            val title = noteTitle.ifEmpty { context.getString(R.string.write_note) }
            DetailsRow(context.getString(R.string.place_notes), title, Target.OneNote(it))
        },
        // Right below the priority, because that changes it.
        if (hasPriority) reminders else null,
        if (hasCourse) courseRow(context) else null,
        DetailsRow(context.getString(R.string.details_bring), event.bring.joinToString(", ").capitalized()),
        DetailsRow(context.getString(R.string.details_before), before),
        if (hasPriority) null else reminders,
        weekly?.let {
            DetailsRow(
                context.getString(R.string.details_weekly, Wording.day(it.weekday)),
                context.getString(R.string.details_weekly_until, Wording.fullDate(it.lastDay)),
            )
        },
        route?.let {
            DetailsRow(it.name, context.getString(R.string.details_route), Target.Address(it.address))
        },
        DetailsRow(
            context.getString(R.string.details_link),
            event.link.substringAfter("://").trimEnd('/'),
            Target.Address(event.link),
        ),
        DetailsRow(context.getString(R.string.details_note), event.note),
    )
    return rows.filter { it.value.isNotEmpty() }
}

/** The course leads to its page when it is in the timetable. */
private fun Details.courseRow(context: Context): DetailsRow {
    val label = context.getString(R.string.details_course)
    if (attendance == null) return DetailsRow(label, course)
    return DetailsRow(
        label = label,
        value = attendance.nameAndWords(),
        target = Target.OneCourse(attendance.classId),
        longest = if (canBeMissed) attendance.withAllMissed().nameAndWords() else "",
    )
}

/** "Basis Data, 2 dari 5 tidak masuk", or only the name for somebody who never missed one. */
private fun Attendance.nameAndWords(): String = if (words.isEmpty()) course else "$course, $words"

private fun Attendance.withAllMissed(): Attendance =
    copy(sessions = sessions.map { it.copy(presence = Presence.MISSED) })

/** No hours as long as the phone keeps notifications of Sevendy back, because nothing may come then. */
private fun Details.reminderWords(context: Context, times: String): String {
    // A deadline always has this row, or it would come and go with another priority.
    if (times.isEmpty()) return if (hasPriority && !isOver) context.getString(R.string.details_reminder_none) else ""
    return when (ReminderStatus.of(context)) {
        ReminderStatus.NOTIFICATIONS_OFF -> context.getString(R.string.details_reminder_off)
        ReminderStatus.CHANNEL_OFF -> context.getString(R.string.one_kind_off)
        ReminderStatus.INEXACT, null -> times.capitalized()
    }
}

internal fun String.capitalized(): String = replaceFirstChar { it.uppercase() }

fun LinearLayout.show(rows: List<DetailsRow>, onOpen: (Target) -> Unit) {
    removeAllViews()
    for (row in rows) {
        val view = LayoutInflater.from(context).inflate(R.layout.details_row, this, false)
        view.findViewById<TextView>(R.id.details_row_label).text = row.label
        view.findViewById<TextView>(R.id.details_row_longest).run {
            text = row.longest
            // With large text the sheet is as high as the screen already, and this would only leave a hole.
            visibility = if (context.hasLargeText) View.GONE else View.INVISIBLE
        }
        view.findViewById<TextView>(R.id.details_row_value).run {
            text = row.value
            if (row.target is Target.OneNote) {
                // The first line of a note can be a whole page.
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            }
        }
        view.findViewById<View>(R.id.details_row_arrow).isVisible = row.target != null
        // The name and the value are one item for a screen reader.
        ViewCompat.setScreenReaderFocusable(view, true)
        if (row.target == null) view.background = null else view.setOnClickListener { onOpen(row.target) }
        addView(view)
    }
}
