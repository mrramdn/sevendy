package io.github.mrramdn.sevendy.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import io.github.mrramdn.sevendy.core.Break
import io.github.mrramdn.sevendy.core.Event
import io.github.mrramdn.sevendy.core.EventChange
import io.github.mrramdn.sevendy.core.Kind
import io.github.mrramdn.sevendy.core.Note
import io.github.mrramdn.sevendy.core.Priority
import io.github.mrramdn.sevendy.core.Quotes
import io.github.mrramdn.sevendy.core.State
import io.github.mrramdn.sevendy.core.WeeklyClass
import io.github.mrramdn.sevendy.core.sevendyJson
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer

// AUTOINCREMENT never gives an old id to a new event. Undo needs that: it puts a deleted event back with its own id.
private const val CREATE_EVENT = """
    CREATE TABLE event (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        title TEXT NOT NULL,
        kind TEXT NOT NULL,
        course TEXT NOT NULL,
        date TEXT NOT NULL,
        start TEXT,
        "end" TEXT,
        time_words TEXT NOT NULL,
        place TEXT NOT NULL,
        link TEXT NOT NULL,
        bring TEXT NOT NULL,
        note TEXT NOT NULL,
        priority TEXT NOT NULL,
        message TEXT NOT NULL,
        quotes TEXT NOT NULL,
        moved_from TEXT,
        state TEXT NOT NULL,
        saved_at TEXT
    )
"""

private const val CREATE_EVENT_CHANGE = """
    CREATE TABLE event_change (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        event_id INTEGER NOT NULL REFERENCES event(id) ON DELETE CASCADE,
        old_date TEXT NOT NULL,
        old_start TEXT,
        old_place TEXT NOT NULL,
        message TEXT NOT NULL,
        quotes TEXT NOT NULL,
        changed_at TEXT NOT NULL
    )
"""

// Only a session that something happened to is a row in event. Its id is worked out from the class and the day, and is
// below zero. A class that changed for good halfway the term is two rows with the same id.
private const val CREATE_WEEKLY_CLASS = """
    CREATE TABLE weekly_class (
        id INTEGER NOT NULL,
        name TEXT NOT NULL,
        kind TEXT NOT NULL,
        weekday TEXT NOT NULL,
        start TEXT,
        "end" TEXT,
        place TEXT NOT NULL,
        link TEXT NOT NULL,
        time_words TEXT NOT NULL,
        bring TEXT NOT NULL,
        note TEXT NOT NULL,
        message TEXT NOT NULL,
        origin TEXT NOT NULL,
        color INTEGER,
        first_day TEXT NOT NULL,
        last_day TEXT NOT NULL,
        saved_at TEXT,
        PRIMARY KEY (id, first_day)
    )
"""

private const val CREATE_CLASS_BREAK = """
    CREATE TABLE class_break (
        first_day TEXT NOT NULL,
        last_day TEXT NOT NULL
    )
"""

// The course is a name and no id, because a note outlives the timetable of its term.
private const val CREATE_NOTE = """
    CREATE TABLE note (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        text TEXT NOT NULL,
        course TEXT NOT NULL,
        date TEXT NOT NULL
    )
"""

private val bringSerializer = ListSerializer(String.serializer())

/** The database file. Dates and times are stored as text that sorts in the right order. */
class EventDb(context: Context) : SQLiteOpenHelper(context, "sevendy.db", null, 1) {

    override fun onConfigure(db: SQLiteDatabase) {
        // SQLite ignores ON DELETE CASCADE unless this is switched on for every connection.
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(CREATE_EVENT)
        db.execSQL(CREATE_EVENT_CHANGE)
        db.execSQL(CREATE_WEEKLY_CLASS)
        db.execSQL(CREATE_CLASS_BREAK)
        db.execSQL(CREATE_NOTE)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Version 1 is the first one, so there is nothing to upgrade from.
    }
}

/** The columns of an event, without its id. */
internal fun Event.toRow(): ContentValues {
    val row = ContentValues()
    row.put("title", title)
    row.put("kind", kind.name)
    row.put("course", course)
    row.put("date", date.toString())
    row.put("start", start?.toString())
    // END is an SQL keyword and ContentValues does not quote names itself.
    row.put("\"end\"", end?.toString())
    row.put("time_words", timeWords)
    row.put("place", place)
    row.put("link", link)
    row.put("bring", bring.toJson())
    row.put("note", note)
    row.put("priority", priority.name)
    row.put("message", message)
    row.put("quotes", quotes.toJson())
    row.put("moved_from", movedFrom?.toString())
    row.put("state", state.name)
    row.put("saved_at", savedAt?.toString())
    return row
}

internal fun Cursor.toEvent(): Event = Event(
    id = getLong(getColumnIndexOrThrow("id")),
    title = text("title"),
    kind = Kind.valueOf(text("kind")),
    course = text("course"),
    date = LocalDate.parse(text("date")),
    start = textOrNull("start")?.let { LocalTime.parse(it) },
    end = textOrNull("end")?.let { LocalTime.parse(it) },
    timeWords = text("time_words"),
    place = text("place"),
    link = text("link"),
    bring = bring(),
    note = text("note"),
    priority = Priority.valueOf(text("priority")),
    message = text("message"),
    quotes = quotes(),
    movedFrom = textOrNull("moved_from")?.let { LocalDate.parse(it) },
    state = State.valueOf(text("state")),
    savedAt = textOrNull("saved_at")?.let { LocalDateTime.parse(it) },
)

internal fun EventChange.toRow(eventId: Long): ContentValues {
    val row = ContentValues()
    row.put("event_id", eventId)
    row.put("old_date", oldDate.toString())
    row.put("old_start", oldStart?.toString())
    row.put("old_place", oldPlace)
    row.put("message", message)
    row.put("quotes", quotes.toJson())
    row.put("changed_at", changedAt.toString())
    return row
}

internal fun Cursor.toChange(): EventChange = EventChange(
    oldDate = LocalDate.parse(text("old_date")),
    oldStart = textOrNull("old_start")?.let { LocalTime.parse(it) },
    oldPlace = text("old_place"),
    message = text("message"),
    quotes = quotes(),
    changedAt = LocalDateTime.parse(text("changed_at")),
)

internal fun WeeklyClass.toRow(): ContentValues {
    val row = ContentValues()
    row.put("id", id)
    row.put("name", name)
    row.put("kind", kind.name)
    row.put("weekday", weekday.name)
    row.put("start", start?.toString())
    row.put("\"end\"", end?.toString())
    row.put("place", place)
    row.put("link", link)
    row.put("time_words", timeWords)
    row.put("bring", bring.toJson())
    row.put("note", note)
    row.put("message", message)
    row.put("origin", origin)
    row.put("color", color)
    row.put("first_day", firstDay.toString())
    row.put("last_day", lastDay.toString())
    row.put("saved_at", savedAt?.toString())
    return row
}

internal fun Cursor.toWeeklyClass(): WeeklyClass = WeeklyClass(
    id = getLong(getColumnIndexOrThrow("id")),
    name = text("name"),
    kind = Kind.valueOf(text("kind")),
    weekday = DayOfWeek.valueOf(text("weekday")),
    start = textOrNull("start")?.let { LocalTime.parse(it) },
    end = textOrNull("end")?.let { LocalTime.parse(it) },
    place = text("place"),
    link = text("link"),
    timeWords = text("time_words"),
    bring = bring(),
    note = text("note"),
    message = text("message"),
    origin = text("origin"),
    color = textOrNull("color")?.toInt(),
    firstDay = LocalDate.parse(text("first_day")),
    lastDay = LocalDate.parse(text("last_day")),
    savedAt = textOrNull("saved_at")?.let { LocalDateTime.parse(it) },
)

internal fun Break.toRow(): ContentValues {
    val row = ContentValues()
    row.put("first_day", from.toString())
    row.put("last_day", to.toString())
    return row
}

internal fun Cursor.toBreak(): Break = Break(LocalDate.parse(text("first_day")), LocalDate.parse(text("last_day")))

/** The columns of a note, without its id. */
internal fun Note.toRow(): ContentValues {
    val row = ContentValues()
    row.put("text", text)
    row.put("course", course)
    row.put("date", date.toString())
    return row
}

internal fun Cursor.toNote(): Note = Note(
    id = getLong(getColumnIndexOrThrow("id")),
    text = text("text"),
    course = text("course"),
    date = LocalDate.parse(text("date")),
)

private fun List<String>.toJson(): String = sevendyJson.encodeToString(bringSerializer, this)

private fun Cursor.bring(): List<String> = sevendyJson.decodeFromString(bringSerializer, text("bring"))

private fun Quotes.toJson(): String = sevendyJson.encodeToString(Quotes.serializer(), this)

private fun Cursor.quotes(): Quotes = sevendyJson.decodeFromString(Quotes.serializer(), text("quotes"))

private fun Cursor.text(column: String): String = getString(getColumnIndexOrThrow(column))

private fun Cursor.textOrNull(column: String): String? = getString(getColumnIndexOrThrow(column))
