package io.github.mrramdn.sevendy.core

import java.time.LocalDate
import java.time.LocalDateTime

/** What is saved, with the rules of EventStore in the app. The 4th of January 2027 is a Monday. */
internal class World(
    var table: Timetable,
    var saved: List<Event> = emptyList(),
    private val now: LocalDateTime = jan(4).atTime(10, 0),
) {
    val agenda: List<Event> get() = table.agenda(saved)

    fun on(day: LocalDate): List<Event> = agenda.filter { it.date == day }
    fun of(classId: Long): List<Event> = agenda.filter { it.classId == classId }

    fun sheet(message: String, vararg items: FoundItem, now: LocalDateTime = this.now) =
        MessageSheet(ChatText.clean(message, now.toLocalDate()), items.toList(), agenda, now, table)

    fun save(sheet: MessageSheet) = save(sheet.changes())

    /** Fails where the store would refuse. */
    fun save(changes: Changes) {
        val after = changes.timetable?.after ?: table
        val old = changes.changed.map { it.before } + changes.removed
        for (event in old) {
            val there = saved.find { it.id == event.id } ?: table.sessionOf(event) ?: after.sessionOf(event)
            check(there == event) { "Not in the agenda: $event" }
        }
        changes.timetable?.let { check(it.before == table) { "Another timetable" } }
        val (hidden, inSight) = saved.partition { table.isHidden(it) }
        val leftOver = table.leftOver(inSight, after) - old.toSet()
        check(after == table || leftOver.isEmpty()) { "Has no place any more: $leftOver" }

        val unseen = table.changesTo(after, hidden)
        val gone = (old + unseen.changed.map { it.before } + unseen.removed).map { it.id }.toSet()
        val next = (saved.maxOfOrNull { it.id } ?: 0).coerceAtLeast(0) + 1
        saved = saved.filter { it.id !in gone } + (changes.changed + unseen.changed).map { it.after } +
            changes.added.mapIndexed { i, event -> event.copy(id = next + i) }
        table = after
        // One that is as every week again needs no row.
        saved = saved.filterNot { row ->
            table.sessionOf(row)?.let { row.copy(movedFrom = null).saysTheSameAs(it) } == true
        }
    }
}
