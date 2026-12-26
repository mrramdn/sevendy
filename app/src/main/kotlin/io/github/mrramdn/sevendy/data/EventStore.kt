package io.github.mrramdn.sevendy.data

import android.content.Context
import android.database.Cursor
import android.database.SQLException
import android.database.sqlite.SQLiteDatabase
import io.github.mrramdn.sevendy.core.Agenda
import io.github.mrramdn.sevendy.core.Backup
import io.github.mrramdn.sevendy.core.Changed
import io.github.mrramdn.sevendy.core.Changes
import io.github.mrramdn.sevendy.core.Event
import io.github.mrramdn.sevendy.core.EventChange
import io.github.mrramdn.sevendy.core.Note
import io.github.mrramdn.sevendy.core.Renamed
import io.github.mrramdn.sevendy.core.Timetable
import io.github.mrramdn.sevendy.core.WeeklyClass
import io.github.mrramdn.sevendy.core.lastParts
import io.github.mrramdn.sevendy.core.saysTheSameAs
import java.time.LocalDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val ALL = "SELECT * FROM event"
private const val ONE_EVENT = "SELECT * FROM event WHERE id = ?"
private const val BY_MESSAGE = """
    SELECT * FROM event
    WHERE message = ?1 OR id IN (SELECT event_id FROM event_change WHERE message = ?1)
    ORDER BY date, start IS NULL, start, id
"""
private const val HISTORY = "SELECT * FROM event_change WHERE event_id = ? ORDER BY id"
private const val CLASSES = "SELECT * FROM weekly_class ORDER BY id, first_day"
private const val BREAKS = "SELECT * FROM class_break ORDER BY first_day"
private const val NOTES = "SELECT * FROM note ORDER BY date DESC, id DESC"

/** An entry with everything that is lost when its row goes. */
private class Entry(val event: Event, val history: List<EventChange>)

/**
 * What it takes to undo one save: the ids of the rows it added, the entries it changed or removed as they were before,
 * and the timetable and the notes from before, or null when those stayed the same.
 */
private class Step(
    val added: List<Long> = emptyList(),
    val before: List<Entry> = emptyList(),
    val timetable: Timetable? = null,
    val notes: List<Note>? = null,
)

/** The entries and the weekly classes as a save left them, and the [EventStore.version] of that moment. */
data class Written(val events: List<Event>, val version: Int, val classes: List<WeeklyClass> = emptyList())

/** What one message brought or changed. Each class stands there once, as it is at the end. */
data class FromMessage(val entries: List<Event> = emptyList(), val classes: List<WeeklyClass> = emptyList()) {
    val isEmpty: Boolean get() = entries.isEmpty() && classes.isEmpty()
}

/** Reads and writes the agenda. [now] tells what time it is. */
class EventStore(context: Context, private val now: () -> LocalDateTime = LocalDateTime::now) {

    private val db = EventDb(context)
    private val writes = MutableStateFlow(0)

    /** Two writes at the same time go one after the other, so that [lastStep] belongs to the last one. */
    private val oneAtATime = Mutex()
    private var lastStep: Step? = null

    /** Goes up after every write, so whoever shows the agenda knows when to read it again. */
    val version: StateFlow<Int> = writes.asStateFlow()

    suspend fun agenda(): Agenda = withContext(Dispatchers.IO) {
        val timetable = db.readableDatabase.timetable()
        Agenda(timetable.agenda(db.readableDatabase.events(ALL)), timetable)
    }

    /** The newest day comes first. */
    suspend fun notes(): List<Note> = withContext(Dispatchers.IO) { db.readableDatabase.notes() }

    /** The earlier versions of an event, oldest first. */
    suspend fun history(id: Long): List<EventChange> = withContext(Dispatchers.IO) { db.readableDatabase.history(id) }

    /** The entries and the classes that got news from this message, now or earlier. */
    suspend fun byMessage(message: String): FromMessage = withContext(Dispatchers.IO) {
        // An entry that was typed by hand has no message, and that is nothing two entries have in common.
        if (message.isEmpty()) return@withContext FromMessage()
        val parts = db.readableDatabase.timetable().classes
        val ids = parts.filter { it.origin == message || it.message == message }.map { it.id }.toSet()
        val classes = parts.filter { it.id in ids }.lastParts().values.toList()
        FromMessage(db.readableDatabase.events(BY_MESSAGE, message), classes)
    }

    /**
     * Writes all of [changes] and gives the entries as they are now, the new ones first. Gives null and writes nothing
     * when one of the entries was changed or deleted in the meantime, for example from a notification. The same when
     * another session was changed that has no place in the new timetable.
     */
    suspend fun apply(changes: Changes): Written? = write { database ->
        val timetable = database.timetable()
        val old = changes.changed.map { it.before } + changes.removed
        // A message can change a class for good and one of its new sessions as well.
        val isOutdated = old.any {
            (database.event(it.id) ?: timetable.sessionOf(it) ?: changes.timetable?.after?.sessionOf(it)) != it
        }
        if (isOutdated || changes.timetable?.before?.let { it != timetable } == true) return@write null
        val (hidden, inSight) = database.events(ALL).partition { timetable.isHidden(it) }
        val leftOver = changes.timetable?.let { timetable.leftOver(inSight, it.after) }.orEmpty()
        if (leftOver.any { it !in old }) return@write null
        // What a break hides was not in the agenda that the user saw, so it goes along with its class without a word.
        val unseen = changes.timetable?.let { timetable.changesTo(it.after, hidden) } ?: Changes()

        val savedAt = now()
        // A session that nothing had happened to yet has no row. It gets one, and undo takes that away again.
        val touched = old + unseen.changed.map { it.before } + unseen.removed
        val (regular, rows) = touched.partition { database.event(it.id) == null }
        val before = rows.map { Entry(it, database.history(it.id)) }
        for (event in regular) {
            database.insertEvent(event)
        }
        val added = changes.added.map { event ->
            val saved = event.copy(savedAt = savedAt)
            saved.copy(id = database.insertOrThrow("event", null, saved.toRow()))
        }
        val changed = changes.changed.map { database.change(it, savedAt) }
        for (change in unseen.changed) {
            database.change(change, savedAt)
        }
        for (event in changes.removed + unseen.removed) {
            database.deleteEvent(event.id)
        }
        // One that only ends on another day says nothing new.
        val (known, news) = changes.timetable?.after?.classes.orEmpty().partition { new ->
            timetable.classes.any { it.copy(lastDay = new.lastDay) == new }
        }
        val classes = news.map { it.copy(savedAt = savedAt) }
        changes.timetable?.after?.let { database.replaceTimetable(it.copy(classes = known + classes)) }
        val usual = database.takeUsualSessions()
        val untouched = usual.filter { entry -> touched.none { it.id == entry.event.id } }
        lastStep = Step(
            added = added.map { it.id } + regular.map { it.id },
            before = before + untouched,
            timetable = changes.timetable?.before,
            notes = database.rename(changes.renamed),
        )
        val asEveryWeek = usual.map { it.event.id }.toSet()
        val timetableNow = database.timetable()
        val entries = (added + changed).map { if (it.id in asEveryWeek) timetableNow.sessionOf(it) ?: it else it }
        // The version this write is about to make, because nothing else can write before it is done.
        Written(entries, writes.value + 1, classes)
    }

    /**
     * Takes back the write that made [version]. False when something else was written since: then the entries may no
     * longer be as that write left them, and taking back the other one is not what the user asked for.
     */
    suspend fun undo(version: Int): Boolean {
        val undone = write { database ->
            val step = lastStep.takeIf { writes.value == version } ?: return@write null
            for (id in step.added + step.before.map { it.event.id }) {
                database.deleteEvent(id)
            }
            for (entry in step.before) {
                database.insertEntry(entry)
            }
            step.timetable?.let { database.replaceTimetable(it) }
            step.notes?.let { database.replaceNotes(it) }
            lastStep = null
            step
        }
        return undone != null
    }

    /** Writes a new note or the new text of one, and gives it as it is now. There is no undo, because it stays open. */
    suspend fun save(note: Note): Note? = write { database ->
        val saved = if (note.id == 0L) {
            note.copy(id = database.insertOrThrow("note", null, note.toRow()))
        } else {
            // It can have been deleted in the meantime, by "Hapus semua data" for example.
            note.takeIf { database.update("note", it.toRow(), "id = ?", arrayOf(it.id.toString())) == 1 }
        }
        if (saved != null) lastStep = null
        saved
    }

    /** Gives the [version] for [undo], or null when it was deleted already. [asItWas] is what comes back then. */
    suspend fun delete(note: Note, asItWas: Note = note): Int? = write { database ->
        val before = database.notes()
        if (database.delete("note", "id = ?", arrayOf(note.id.toString())) == 0) return@write null
        lastStep = Step(notes = before.map { if (it.id == note.id) asItWas else it })
        writes.value + 1
    }

    /** What goes into the file. Regular sessions are left out, because the timetable gives them again. */
    suspend fun backup(): Backup = withContext(Dispatchers.IO) {
        // Not between two writes, or it could have a session of a class that is not in it.
        oneAtATime.withLock {
            val database = db.readableDatabase
            val events = database.events(ALL)
            val history = events.associate { it.id to database.history(it.id) }.filterValues { it.isNotEmpty() }
            Backup(Backup.VERSION, events, database.timetable(), history, database.notes())
        }
    }

    /** Puts [backup] in the place of everything there is, and gives the [version] for [undo]. */
    suspend fun restore(backup: Backup): Int? = write { database ->
        val before = database.events(ALL).map { Entry(it, database.history(it.id)) }
        val timetable = database.timetable()
        val notes = database.notes()
        database.delete("event", null, null)
        for (event in backup.events) {
            database.insertEntry(Entry(event, backup.history[event.id].orEmpty()))
        }
        database.replaceTimetable(backup.timetable)
        database.replaceNotes(backup.notes)
        lastStep = Step(backup.events.map { it.id }, before, timetable, notes)
        writes.value + 1
    }

    /** Deletes everything. This cannot be undone. */
    suspend fun clear() {
        write { database ->
            database.delete("event", null, null)
            database.replaceTimetable(Timetable())
            database.replaceNotes(emptyList())
            lastStep = null
        }
    }

    /**
     * Runs [change] in one transaction. It gives null when it has nothing to write, and throws an [SQLException] when
     * the phone has no free space left.
     */
    private suspend fun <T : Any> write(change: (SQLiteDatabase) -> T?): T? = withContext(Dispatchers.IO) {
        oneAtATime.withLock {
            val step = lastStep
            val database = db.writableDatabase
            val result = try {
                database.beginTransaction()
                try {
                    change(database)?.also { database.setTransactionSuccessful() }
                } finally {
                    database.endTransaction()
                }
            } catch (e: SQLException) {
                // Nothing was written, so "Urungkan" is still about the write before.
                lastStep = step
                throw e
            }
            // Still inside: after withContext a cancelled caller would skip this, although the data was written.
            if (result != null) writes.value += 1
            result
        }
    }
}

private fun Event.asChange(changedAt: LocalDateTime): EventChange =
    EventChange(date, start, place, message, quotes, changedAt)

private fun SQLiteDatabase.event(id: Long): Event? = events(ONE_EVENT, id.toString()).firstOrNull()

private fun SQLiteDatabase.events(sql: String, vararg arguments: String): List<Event> =
    rawQuery(sql, arguments).use { cursor -> cursor.map { it.toEvent() } }

private fun SQLiteDatabase.history(id: Long): List<EventChange> =
    rawQuery(HISTORY, arrayOf(id.toString())).use { cursor -> cursor.map { it.toChange() } }

private fun SQLiteDatabase.timetable(): Timetable = Timetable(
    classes = rawQuery(CLASSES, null).use { cursor -> cursor.map { it.toWeeklyClass() } },
    breaks = rawQuery(BREAKS, null).use { cursor -> cursor.map { it.toBreak() } },
)

private fun SQLiteDatabase.notes(): List<Note> = rawQuery(NOTES, null).use { cursor -> cursor.map { it.toNote() } }

private fun SQLiteDatabase.replaceNotes(notes: List<Note>) {
    delete("note", null, null)
    for (note in notes) {
        val row = note.toRow()
        row.put("id", note.id)
        insertOrThrow("note", null, row)
    }
}

/** Gives all notes as they were before, or null when none of them is about one of these courses. */
private fun SQLiteDatabase.rename(courses: List<Renamed>): List<Note>? {
    val before = notes()
    val after = before.map { note ->
        val course = courses.find { it.old == note.course }
        if (course == null) note else note.copy(course = course.new)
    }
    if (after == before) return null
    replaceNotes(after)
    return before
}

/** With the id it has already. */
private fun SQLiteDatabase.insertEvent(event: Event) {
    val row = event.toRow()
    row.put("id", event.id)
    insertOrThrow("event", null, row)
}

private fun SQLiteDatabase.insertEntry(entry: Entry) {
    insertEvent(entry.event)
    for (change in entry.history) {
        insertChange(entry.event.id, change)
    }
}

/** Gives the entry as it is now. */
private fun SQLiteDatabase.change(change: Changed, savedAt: LocalDateTime): Event {
    val (old, new) = change
    val saved = new.copy(savedAt = savedAt)
    update("event", saved.toRow(), "id = ?", arrayOf(old.id.toString()))
    // An edit by hand keeps the message. It is not news, so it does not belong in the history.
    if (old.message != new.message) insertChange(old.id, old.asChange(savedAt))
    return saved
}

private fun SQLiteDatabase.insertChange(eventId: Long, change: EventChange) {
    insertOrThrow("event_change", null, change.toRow(eventId))
}

/**
 * Deletes the rows of sessions that are as every week again, and gives them. Such a row would stay behind as something
 * special when its class changes once more.
 */
private fun SQLiteDatabase.takeUsualSessions(): List<Entry> {
    val timetable = timetable()
    val usual = events(ALL)
        // On its own day again it does not matter any more where it had been moved to.
        .filter { row -> timetable.sessionOf(row)?.let { row.copy(movedFrom = null).saysTheSameAs(it) } == true }
        .map { Entry(it, history(it.id)) }
    for (entry in usual) {
        deleteEvent(entry.event.id)
    }
    return usual
}

/** The history goes with it, see ON DELETE CASCADE in EventDb. */
private fun SQLiteDatabase.deleteEvent(id: Long) {
    delete("event", "id = ?", arrayOf(id.toString()))
}

/** There are only a few rows, so all of them are written again. */
private fun SQLiteDatabase.replaceTimetable(timetable: Timetable) {
    delete("weekly_class", null, null)
    delete("class_break", null, null)
    for (weekly in timetable.classes) {
        insertOrThrow("weekly_class", null, weekly.toRow())
    }
    for (pause in timetable.breaks) {
        insertOrThrow("class_break", null, pause.toRow())
    }
}

private fun <T> Cursor.map(toItem: (Cursor) -> T): List<T> {
    val items = mutableListOf<T>()
    while (moveToNext()) {
        items.add(toItem(this))
    }
    return items
}
