package io.github.mrramdn.sevendy.core

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** A reminder whose moment has come. */
data class DueReminder(
    val event: Event,
    val at: LocalDateTime,
    /** On an evening before its day, and not on the day itself. */
    val eveningBefore: Boolean,
    /** How far the phone still was from the campus. Null when nobody looked. */
    val kilometres: Int? = null,
)

/** What the reminders depend on, apart from the entries themselves. */
data class ReminderRules(
    val timetable: Timetable = Timetable(),
    /** Remind of a class that is held as every week. */
    val remindsOfClasses: Boolean = true,
    /** Look an hour before such a class how far away the phone still is. */
    val looksAtDistance: Boolean = false,
)

private const val MINUTES_BEFORE_CLASS = 15L

/** With a deadline that matters there is still time to begin. */
private const val DAYS_BEFORE_HIGH = 3L

private val EVENING = LocalTime.of(19, 0)
private val MORNING = LocalTime.of(7, 0)
private val AFTERNOON = LocalTime.of(17, 0)

/** What to show as one notification. */
sealed interface Notice {
    data class One(val reminder: DueReminder) : Notice

    /** Two or more, by hour, unknown hours last. */
    data class Evening(val date: LocalDate, val events: List<Event>) : Notice
}

/**
 * Works out when to remind: the evening before, and once more on the day itself. Of a class that is held as every week
 * nobody has to be told the evening before, so that one only has a reminder shortly before it begins, or in the morning
 * when it has no hour. A deadline of high priority has one more, three evenings before, and one of low priority has a
 * single one.
 */
object Reminders {

    /** Earliest first. What was already due when the event was saved is left out. */
    fun times(event: Event, rules: ReminderRules = ReminderRules()): List<LocalDateTime> {
        val all = when {
            event.state != State.ACTIVE -> emptyList()
            !rules.timetable.isRegular(event) -> special(event)
            rules.remindsOfClasses ->
                listOfNotNull(event.startsAt()?.minusMinutes(MINUTES_BEFORE_CLASS) ?: onTheDay(event))
            else -> emptyList()
        }
        return all.filter { it.isAfterSaving(event) }
    }

    private fun special(event: Event): List<LocalDateTime> {
        val evening = eveningBefore(event)
        return when (event.priority) {
            Priority.HIGH -> listOfNotNull(evening.minusDays(DAYS_BEFORE_HIGH - 1), evening, onTheDay(event))
            Priority.MEDIUM -> listOfNotNull(evening, onTheDay(event))
            // Saved after that evening, it would have none at all.
            Priority.LOW -> listOfNotNull(evening.takeIf { it.isAfterSaving(event) } ?: onTheDay(event))
        }
    }

    private fun LocalDateTime.isAfterSaving(event: Event): Boolean = event.savedAt == null || this > event.savedAt

    /** When the next alarm has to go off. */
    fun next(events: List<Event>, after: LocalDateTime, rules: ReminderRules = ReminderRules()): LocalDateTime? =
        events.flatMap { times(it, rules) + listOfNotNull(distanceCheck(it, rules)) }.filter { it > after }.minOrNull()

    /** The classes that begin so soon in ([after], [until]] that it is time to look how far away the phone is. */
    fun distanceChecks(
        events: List<Event>,
        after: LocalDateTime,
        until: LocalDateTime,
        rules: ReminderRules,
    ): List<DueReminder> = events.filterNot { it.isOver(until) }.mapNotNull { event ->
        distanceCheck(event, rules)?.takeIf { it > after && it <= until }
            ?.let { DueReminder(event, it, eveningBefore = false) }
    }

    /** Only for a lecture. Null when nobody has to go to the campus for it, because it is online. */
    private fun distanceCheck(event: Event, rules: ReminderRules): LocalDateTime? {
        val isOnCampus = event.kind == Kind.CLASS && !event.isOnline
        if (!rules.looksAtDistance || !isOnCampus || !rules.timetable.isRegular(event)) return null
        return if (times(event, rules).isEmpty()) null else event.startsAt()?.minusHours(1)
    }

    /** What to show for the time in ([after], [until]]: at most one reminder for each event. */
    fun due(
        events: List<Event>,
        after: LocalDateTime,
        until: LocalDateTime,
        rules: ReminderRules = ReminderRules(),
    ): List<DueReminder> =
        events.filterNot { it.isOver(until) }
            .mapNotNull { event ->
                val at = times(event, rules).lastOrNull { it > after && it <= until }
                if (at == null) null else DueReminder(event, at, at <= eveningBefore(event))
            }
            .sortedWith(compareBy<DueReminder>({ it.at }, { it.event.title }))

    /** What to show for [due]: the evening reminders for one day are one notification. */
    fun notices(due: List<DueReminder>): List<Notice> {
        val (evening, onTheDay) = due.partition { it.eveningBefore }
        val evenings = evening.groupBy { it.event.date }.map { (date, reminders) ->
            if (reminders.size == 1) {
                Notice.One(reminders.single())
            } else {
                Notice.Evening(date, reminders.map { it.event }.sortedBy { it.start ?: LocalTime.MAX })
            }
        }
        return evenings + onTheDay.map { Notice.One(it) }
    }

    private fun Event.startsAt(): LocalDateTime? = start?.let { date.atTime(it) }

    private fun eveningBefore(event: Event): LocalDateTime = event.date.minusDays(1).atTime(EVENING)

    /**
     * An hour before something to attend, earlier for a deadline. Without an hour in the morning, or in the afternoon
     * when it was saved after that.
     */
    private fun onTheDay(event: Event): LocalDateTime? {
        val morning = event.date.atTime(MORNING)
        return when {
            event.start != null && event.kind == Kind.DEADLINE ->
                beforeDeadline(event.date.atTime(event.start), morning, event.savedAt)
            event.start != null -> event.date.atTime(event.start).minusHours(1)
            event.savedAt == null || event.savedAt < morning -> morning
            else -> event.date.atTime(AFTERNOON)
        }
    }

    /**
     * Four hours ahead leaves time to finish the work, but never before seven in the morning. Whoever saves it later
     * than that is reminded an hour ahead. Null when seven in the morning leaves less than an hour.
     */
    private fun beforeDeadline(hour: LocalDateTime, morning: LocalDateTime, savedAt: LocalDateTime?): LocalDateTime? {
        // 23.59 is midnight in other words, and 20.00 is easier to understand than 19.59.
        val deadline = if (hour.minute == 59) hour.plusMinutes(1) else hour
        val lastHour = deadline.minusHours(1)
        val early = maxOf(deadline.minusHours(4), morning)
        return when {
            early > lastHour -> null
            savedAt != null && savedAt >= early -> lastHour
            else -> early
        }
    }
}
