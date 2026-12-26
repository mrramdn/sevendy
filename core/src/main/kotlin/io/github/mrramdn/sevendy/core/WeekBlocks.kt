package io.github.mrramdn.sevendy.core

import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime

private const val MINUTES_A_DAY = 24 * 60

/** A shorter block has no room for a name. */
private const val SHORTEST = 45

/**
 * A line of one day as a block in the grid of the week, from minute [from] to minute [to] of that day. Blocks that
 * overlap stand next to each other: this one is number [lane], counted from 0, of [lanes].
 */
data class WeekBlock(val line: DayLine, val from: Int, val to: Int, val lane: Int, val lanes: Int)

/** Deadlines and lines without an hour have no place between the hours, so they are not in it. */
fun blocksOf(day: LocalDate, lines: List<DayLine>): List<WeekBlock> {
    val spans = lines.mapNotNull { line -> line.span(day)?.let { line to it } }.sortedBy { (_, span) -> span.first }
    val blocks = mutableListOf<WeekBlock>()
    // The blocks that overlap each other, directly or by way of another one. They share the width of the day.
    var group = mutableListOf<WeekBlock>()
    fun close() {
        val lanes = (group.maxOfOrNull { it.lane } ?: 0) + 1
        blocks += group.map { it.copy(lanes = lanes) }
        group = mutableListOf()
    }
    for ((line, span) in spans) {
        if (group.isNotEmpty() && span.first >= group.maxOf { it.to }) close()
        val taken = group.filter { it.to > span.first }.map { it.lane }
        val lane = generateSequence(0) { it + 1 }.first { it !in taken }
        group += WeekBlock(line, span.first, span.last, lane, lanes = 1)
    }
    close()
    return blocks
}

/**
 * The days of the week of [day] that are worth a column: Monday to Friday, and the weekend as far as there is something
 * in [lines].
 */
fun weekDays(day: LocalDate, lines: Map<LocalDate, List<DayLine>>): List<LocalDate> {
    val monday = day.monday()
    val last = (6L downTo 5L).map { monday.plusDays(it) }.find { !lines[it].isNullOrEmpty() } ?: monday.plusDays(4)
    return generateSequence(monday) { it.plusDays(1) }.takeWhile { it <= last }.toList()
}

/** What [blocksOf] leaves out. In the week it stands above the hours. */
fun withoutHour(day: LocalDate, lines: List<DayLine>): List<DayLine> = lines.filter { it.span(day) == null }

private fun DayLine.span(day: LocalDate): IntRange? {
    val from = start?.toMinutes() ?: return null
    if (event.kind == Kind.DEADLINE) return null
    // A line that is gone has the length it has now, because a class keeps its length when it moves. With an hour in
    // words nobody knows that length.
    val now = if (event.start == null) event.copy(start = start, end = null) else event
    val length = Duration.between(now.date.atTime(now.start), now.copy(state = State.ACTIVE).endsAt())
    // What begins just before midnight is drawn a little earlier, or it would be too low to read.
    val top = minOf(from, MINUTES_A_DAY - SHORTEST)
    return top..minOf(from + maxOf(length.toMinutes().toInt(), SHORTEST), MINUTES_A_DAY)
}

private fun LocalTime.toMinutes(): Int = hour * 60 + minute
