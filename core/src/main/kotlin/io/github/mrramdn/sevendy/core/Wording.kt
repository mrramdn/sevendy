package io.github.mrramdn.sevendy.core

import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

private val DAYS = listOf("Senin", "Selasa", "Rabu", "Kamis", "Jumat", "Sabtu", "Minggu")
private val SHORT_DAYS = listOf("Sen", "Sel", "Rab", "Kam", "Jum", "Sab", "Min")
private val MONTHS = listOf(
    "Januari", "Februari", "Maret", "April", "Mei", "Juni",
    "Juli", "Agustus", "September", "Oktober", "November", "Desember",
)
private val SHORT_MONTHS = listOf(
    "Jan", "Feb", "Mar", "Apr", "Mei", "Jun", "Jul", "Agu", "Sep", "Okt", "Nov", "Des",
)
private val HOUR_AND_MINUTE = DateTimeFormatter.ofPattern("HH.mm", Locale.ROOT)

/** Every text built from an event. The names are written out here, so the phone's language does not matter. */
object Wording {

    fun day(date: LocalDate): String = day(date.dayOfWeek)

    fun day(weekday: DayOfWeek): String = DAYS[weekday.value - 1]

    fun shortDay(date: LocalDate): String = shortDay(date.dayOfWeek)

    fun shortDay(weekday: DayOfWeek): String = SHORT_DAYS[weekday.value - 1]

    fun month(date: LocalDate): String = MONTHS[date.monthValue - 1]

    fun shortMonth(date: LocalDate): String = SHORT_MONTHS[date.monthValue - 1]

    /** "Januari", with the year only when it is not this year. */
    fun month(date: LocalDate, today: LocalDate): String = "${month(date)}${otherYear(date, today)}"

    /** "11 Januari", with the year only when it is not this year. */
    fun dayAndMonth(date: LocalDate, today: LocalDate): String = "${date.dayOfMonth} ${month(date, today)}"

    /** "11 Januari 2027" */
    fun fullDate(date: LocalDate): String = "${date.dayOfMonth} ${month(date)} ${date.year}"

    /** "Senin 11 Januari", with the year only when it is not this year. */
    fun date(date: LocalDate, today: LocalDate): String = "${day(date)} ${dayAndMonth(date, today)}"

    /** "11 Jan" */
    fun shortDayAndMonth(date: LocalDate): String = "${date.dayOfMonth} ${shortMonth(date)}"

    /** "11 Jan", with the year only when it is not this year. */
    fun shortDayAndMonth(date: LocalDate, today: LocalDate): String =
        "${shortDayAndMonth(date)}${otherYear(date, today)}"

    /** "Sen 11 Jan", with the year only when it is not this year. */
    fun shortDate(date: LocalDate, today: LocalDate): String = "${shortDay(date)} ${shortDayAndMonth(date, today)}"

    /** "Jumat 8" when that is clear enough next to [near], and "Jumat 5 Februari" in another month. */
    fun nearDate(date: LocalDate, near: LocalDate): String =
        if (date.month == near.month && date.year == near.year) "${day(date)} ${date.dayOfMonth}" else date(date, near)

    /** "4–8 Jan", "28 Des–1 Jan": for the days that one week shows. */
    fun week(from: LocalDate, to: LocalDate): String {
        val month = if (from.month == to.month) "" else " ${shortMonth(from)}"
        return "${from.dayOfMonth}$month–${to.dayOfMonth} ${shortMonth(to)}"
    }

    /** "4 Januari sampai 25 April 2027" */
    fun period(from: LocalDate, to: LocalDate): String {
        val year = if (from.year == to.year) "" else " ${from.year}"
        val month = if (year.isEmpty() && from.month == to.month) "" else " ${month(from)}"
        return "${from.dayOfMonth}$month$year sampai ${to.dayOfMonth} ${month(to)} ${to.year}"
    }

    /** How far away a day is: "Hari ini", "Besok", "3 hari lagi", "3 hari lalu". */
    fun away(date: LocalDate, today: LocalDate): String {
        val days = ChronoUnit.DAYS.between(today, date)
        return when {
            days == 0L -> "Hari ini"
            days == 1L -> "Besok"
            days == 2L -> "Lusa"
            days == -1L -> "Kemarin"
            days > 0L -> "$days hari lagi"
            else -> "${-days} hari lalu"
        }
    }

    fun time(time: LocalTime): String = time.format(HOUR_AND_MINUTE)

    /**
     * "satu", "2": for a number with a word after it. In the font of the app "1 jadwal" looks like one word, because
     * its space is narrow and its "j" reaches to the left.
     */
    fun number(count: Int): String = if (count == 1) "satu" else "$count"

    /** "28 menit", "satu jam", "2 jam 5 menit". A minute that has begun counts. */
    fun duration(duration: Duration): String {
        val minutes = duration.plusSeconds(59).toMinutes().toInt()
        val hours = "${number(minutes / 60)} jam"
        return when {
            minutes < 60 -> "${number(minutes)} menit"
            minutes % 60 == 0 -> hours
            else -> "$hours ${minutes % 60} menit"
        }
    }

    /** Empty when the announcement says nothing about the time. */
    fun hours(event: Event): String {
        val start = event.start
        val end = event.end
        return when {
            start == null && end != null -> "${event.timeWords} sampai ${time(end)}".trim()
            start == null -> event.timeWords
            event.kind == Kind.DEADLINE -> "paling telat ${time(start)}"
            end == null || end == start -> time(start)
            else -> "${time(start)}–${time(end)}"
        }
    }

    /** [hours] as a screen reader should say it: "13.00 sampai 14.40". */
    fun spokenHours(event: Event): String = spoken(hours(event))

    /** A range with words in the place of its dash. */
    fun spoken(range: String): String = range.replace("–", " sampai ")

    /** "laptop dan KTM", "a, b, dan c" */
    fun list(items: List<String>): String = when (items.size) {
        0 -> ""
        1 -> items[0]
        2 -> "${items[0]} dan ${items[1]}"
        else -> "${items.dropLast(1).joinToString(", ")}, dan ${items.last()}"
    }

    fun notificationTitle(reminder: DueReminder): String = reminder.event.title

    /**
     * "Besok (Selasa) 13.00, Ruang 401. Bawa laptop." The day is counted from [today] and not taken from the reminder,
     * because an evening reminder can arrive the next morning.
     */
    fun notificationText(reminder: DueReminder, today: LocalDate): String {
        val event = reminder.event
        val start = event.start
        val hour = if (start == null) hours(event) else time(start)
        val day = if (event.date == today) "hari ini" else notificationDay(event.date, today)
        val moment = if (hour.isEmpty()) day else "$day $hour"
        val opening =
            if (event.kind == Kind.DEADLINE) "Paling telat $moment" else moment.replaceFirstChar { it.uppercase() }
        val place = if (event.place.isEmpty()) "" else ", ${event.place}"
        val bring = if (event.bring.isEmpty()) "" else " Bawa ${list(event.bring)}."
        val far = if (reminder.kilometres == null) "" else " Kamu masih sekitar ${reminder.kilometres} km dari kampus."
        return "$opening$place.$bring$far"
    }

    /**
     * "Besok (Selasa)", counted from [today] for the reason given at [notificationText]. Without a number of entries,
     * because the ordinary classes of that day are not among them.
     */
    fun eveningTitle(date: LocalDate, today: LocalDate): String =
        notificationDay(date, today).replaceFirstChar { it.uppercase() }

    /**
     * The name of the day is there because "besok" is wrong after midnight, and the notification may still be on the
     * screen then. For the same reason a day further ahead is not counted: "Jumat 8 Januari".
     */
    private fun notificationDay(date: LocalDate, today: LocalDate): String =
        if (date > today.plusDays(1)) date(date, today) else "${away(date, today).lowercase()} (${day(date)})"

    /** "08.00 Kuis Jarkom, 23.59 Laporan", for as long as the notification is closed. */
    fun eveningText(events: List<Event>): String = events.joinToString(", ") { hourAndTitle(it) }

    /** "08.00 Kuis Jarkom, Lab 3B" */
    fun eveningLine(event: Event): String =
        if (event.place.isEmpty()) hourAndTitle(event) else "${hourAndTitle(event)}, ${event.place}"

    /**
     * The opened notification: a line for each entry, and at the end once what to bring for all of them. Android cuts
     * off what is too long, so after [most] entries it only says how many more there are.
     */
    fun eveningLines(events: List<Event>, most: Int): String = buildList {
        events.take(most).forEach { add(eveningLine(it)) }
        if (events.size > most) add("dan ${events.size - most} jadwal lagi")
        val things = events.flatMap { it.bring }.distinctBy { it.lowercase() }
        if (things.isNotEmpty()) add("Bawa ${list(things)}.")
    }.joinToString("\n")

    private fun hourAndTitle(event: Event): String =
        if (event.start == null) event.title else "${time(event.start)} ${event.title}"

    private fun otherYear(date: LocalDate, today: LocalDate): String =
        if (date.year == today.year) "" else " ${date.year}"
}
