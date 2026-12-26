package io.github.mrramdn.sevendy.note

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.activity.result.contract.ActivityResultContract
import io.github.mrramdn.sevendy.core.Agenda
import io.github.mrramdn.sevendy.core.Event
import io.github.mrramdn.sevendy.core.Note
import io.github.mrramdn.sevendy.core.about
import io.github.mrramdn.sevendy.core.canBeMissed
import io.github.mrramdn.sevendy.core.courseNameOf
import java.time.LocalDate
import java.time.LocalDateTime

private const val NOTE_ID = "note_id"
private const val COURSE = "course"
private const val DATE = "date"
private const val VERSION = "version"

/**
 * Which note to open. With an [id] of 0 it is a new one for [course], which is empty when it is about none, and [date]
 * is the day of the lecture, or today.
 */
data class NoteRequest(val id: Long = 0, val course: String = "", val date: LocalDate = LocalDate.MIN) {
    companion object {
        fun from(intent: Intent) = NoteRequest(
            id = intent.getLongExtra(NOTE_ID, 0),
            course = intent.getStringExtra(COURSE).orEmpty(),
            date = intent.getStringExtra(DATE)?.let { LocalDate.parse(it) } ?: LocalDate.MIN,
        )
    }
}

/** The note about [event], or a new one. Null when that is no class of a course, or when it has not begun. */
fun Agenda.noteAbout(event: Event, notes: List<Note>, now: LocalDateTime): NoteRequest? {
    if (!canBeMissed(event, now)) return null
    val course = courseNameOf(event) ?: return null
    return notes.requestAbout(course, event.date)
}

/** For the note about [course] of this [day], or for a new one. */
fun List<Note>.requestAbout(course: String, day: LocalDate): NoteRequest =
    NoteRequest(about(course, day)?.id ?: 0, course, day)

/** Opens a note. When it was deleted there, this gives the version for "Urungkan", and otherwise null. */
class NoteContract : ActivityResultContract<NoteRequest, Int?>() {

    override fun createIntent(context: Context, input: NoteRequest): Intent = Intent(context, NoteActivity::class.java)
        .putExtra(NOTE_ID, input.id)
        .putExtra(COURSE, input.course)
        .putExtra(DATE, input.date.toString())

    override fun parseResult(resultCode: Int, intent: Intent?): Int? =
        intent?.takeIf { resultCode == Activity.RESULT_OK && it.hasExtra(VERSION) }?.getIntExtra(VERSION, 0)

    companion object {
        /** What the screen gives back after a note was deleted by the write that made [version]. */
        fun deleted(version: Int): Intent = Intent().putExtra(VERSION, version)
    }
}
