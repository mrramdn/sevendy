package io.github.mrramdn.sevendy.sheet

import android.content.Context
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.Action
import io.github.mrramdn.sevendy.core.BlockText
import io.github.mrramdn.sevendy.core.Clash
import io.github.mrramdn.sevendy.core.DateAnswer
import io.github.mrramdn.sevendy.core.Draft
import io.github.mrramdn.sevendy.core.Event
import io.github.mrramdn.sevendy.core.Field
import io.github.mrramdn.sevendy.core.Look
import io.github.mrramdn.sevendy.core.MessageSheet
import io.github.mrramdn.sevendy.core.Row
import io.github.mrramdn.sevendy.core.SheetWording
import io.github.mrramdn.sevendy.core.WeeklyClass
import io.github.mrramdn.sevendy.core.Wording
import io.github.mrramdn.sevendy.core.classId
import io.github.mrramdn.sevendy.core.line
import io.github.mrramdn.sevendy.core.lookOf
import io.github.mrramdn.sevendy.core.movedBy
import io.github.mrramdn.sevendy.core.otherStart
import io.github.mrramdn.sevendy.core.text
import io.github.mrramdn.sevendy.core.toEvent
import io.github.mrramdn.sevendy.core.withDate
import io.github.mrramdn.sevendy.ui.DayName
import io.github.mrramdn.sevendy.ui.MarkedWords
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters

private val FIELD_NAMES = mapOf(
    Field.TITLE to R.string.sheet_field_title,
    Field.DATE to R.string.sheet_field_date,
    Field.TIME to R.string.sheet_field_time,
    Field.PLACE to R.string.sheet_field_place,
    Field.BRING to R.string.sheet_field_bring,
)

/** Turns the rows of [sheet] into the blocks on the screen. The core decides what a row is, this only how it looks. */
class SheetBlocks(private val context: Context, private val sheet: MessageSheet, private val now: LocalDateTime) {
    private val today: LocalDate = now.toLocalDate()

    /** With the new classes of this message, so that a quiz in the same message gets the colour of its class. */
    private val timetable = sheet.timetableAfter

    /** In the order of the message, and after that the timetable from Monday to Sunday. */
    fun all(): List<SheetBlock> {
        val (weekly, others) = sheet.rows.partition { it is Row.NewClass || isKnownClass(it) }
        val timetable = weekly.flatMap { of(it) }
            .sortedWith(compareBy({ (it.day as DayName.Weekday).weekday }, { it.text.hour }))
        return SheetBlock.joined(others.flatMap { of(it) } + timetable)
    }

    fun marks(): List<MarkedWords> =
        sheet.marks().map { MarkedWords(it.range, colorOf(sheet.rows[it.entry]), it.isSure) }

    private fun of(row: Row): List<SheetBlock> = when {
        !row.isIncluded && row !is Row.Known && row !is Row.NotThere -> listOf(leftOut(row))
        else -> when (row) {
            is Row.New -> listOf(new(row))
            is Row.Moved -> moved(row)
            is Row.Completed -> {
                val parts = SheetWording.additions(row)
                val news = if (parts.isEmpty()) "" else context.getString(R.string.sheet_new_parts, parts)
                listOf(entry(row, row.after, listOf(news, clash(row.clash))))
            }
            is Row.Cancelled -> cancelled(row)
            is Row.Known -> row.events.map { known(row, it) }
            is Row.NotThere -> {
                val words = placeholder(row.draft).written(listOf(context.getString(R.string.sheet_not_there)))
                listOf(block(row, day = null, words, Look.PAST, buttons = pickEntry(row)))
            }
            is Row.NewClass -> {
                // "Mulai minggu depan" is later than the rest of the term.
                val from = if (row.new.firstDay > sheet.term.firstDay) from(row.new) else ""
                listOf(weekly(row, row.new, listOf(from, clash(row.clash), check(row.draft))))
            }
            is Row.ClassChanged -> classChanged(row)
            is Row.Question -> listOf(waiting(row))
        }
    }

    private fun new(row: Row.New): SheetBlock {
        val news = listOf(
            if (row.isOver) context.getString(R.string.sheet_over) else "",
            if (row.wasNotFound) context.getString(R.string.sheet_not_found) else "",
            clash(row.clash),
        )
        return entry(row, row.event, news, if (row.wasNotFound) pickEntry(row) else emptyList())
    }

    private fun entry(
        row: Row, event: Event, news: List<String>, buttons: List<RowButton> = emptyList(),
    ): SheetBlock {
        val hours = hours(row)
        val words = event.written(news + check(row.draft, isHourAsked = hours != null))
        val look = if (sheet.isDayOpen(row.item)) Look.UNSURE else timetable.lookOf(event.line(), now)
        return block(row, dayOf(event), words, look, Tap.FORM, listOfNotNull(hours), buttons)
    }

    private fun moved(row: Row.Moved): List<SheetBlock> {
        val before = old(block(row, dayOf(row.before), row.before.written(), Look.OFF, Tap.MENU))
        val stays = if (row.stays) context.getString(R.string.sheet_stays) else ""
        val after = entry(row, row.after, listOf(stays, clash(row.clash)))
            .let { it.copy(asks = it.asks + listOfNotNull(howLong(row))) }
        // Twice the same block, and one of them struck through, would say nothing.
        return if (row.stays) listOf(after) else listOf(before, after)
    }

    private fun cancelled(row: Row.Cancelled): List<SheetBlock> {
        val blocks = row.changed.map { it.after }.sameOnesTogether().map { sessions ->
            val words = textOf(sessions, context)
            val day = if (sessions.size == 1) dayOf(sessions.single()) else weekdayOf(sessions)
            block(row, day, words.withExtra(listOf(words.extra, check(row.draft))), Look.OFF, Tap.MENU)
        }
        return blocks.dropLast(1) + blocks.last().copy(asks = listOfNotNull(howLong(row)))
    }

    private fun classChanged(row: Row.ClassChanged): List<SheetBlock> {
        val before = old(weekly(row, row.before).copy(look = Look.OFF, tap = Tap.MENU))
        val after = weekly(row, row.after, listOf(from(row.after), clash(row.clash), check(row.draft)))
        return listOf(before, after.copy(asks = listOfNotNull(howLong(row))))
    }

    /** What the block below it replaces. The line through it says nothing to a screen reader. */
    private fun old(block: SheetBlock): SheetBlock {
        val spoken = context.getString(R.string.sheet_before, block.text.spoken)
        return block.copy(text = block.text.copy(spoken = spoken), isBefore = true)
    }

    /** "Mulai Kamis 7 Januari", the first time that it is held. */
    private fun from(weekly: WeeklyClass): String {
        val first = weekly.firstDay.with(TemporalAdjusters.nextOrSame(weekly.weekday))
        return context.getString(R.string.sheet_from_day, Wording.date(first, today))
    }

    private fun weekly(row: Row, weekly: WeeklyClass, news: List<String> = emptyList()): SheetBlock =
        block(row, DayName.Weekday(weekly.weekday), weekly.line().text("").withExtra(news), Look.QUIET, Tap.FORM)

    private fun known(row: Row.Known, event: Event): SheetBlock {
        val words = event.written(listOf(context.getString(R.string.sheet_known)))
        val day = if (isKnownClass(row)) DayName.Weekday(event.date.dayOfWeek) else dayOf(event)
        // "Semua kelas besok online" is known as soon as one of them is, and then the other ones can still be meant.
        val buttons = if (row.draft.action == Action.NEW) listOf(RowButton.TAKE_IN) else pickEntry(row)
        return block(row, day, words, Look.PAST, buttons = if (event == row.events.last()) buttons else emptyList())
    }

    /** A line of a timetable that is in the agenda as a weekly class. */
    private fun isKnownClass(row: Row): Boolean =
        row is Row.Known && sheet.items[row.item].weekly && row.draft.action == Action.NEW &&
            row.events.all { it.classId != null }

    /** It stays where it is, so that it can come back. */
    private fun leftOut(row: Row): SheetBlock {
        val isOver = row is Row.New && row.isOver
        val news = listOf(context.getString(if (isOver) R.string.sheet_over_left_out else R.string.sheet_left_out))
        val take = listOf(RowButton.TAKE_IN)
        val weekly = when (row) {
            is Row.NewClass -> row.new
            is Row.ClassChanged -> row.after
            else -> null
        }
        if (weekly != null) return weekly(row, weekly, news).copy(look = Look.PAST, tap = Tap.NOTHING, buttons = take)
        val event = eventOf(row)
        val day = if (row is Row.WhichDay || row is Row.WhichEntry) null else dayOf(event)
        return block(row, day, event.written(news), Look.PAST, buttons = take)
    }

    private fun waiting(row: Row.Question): SheetBlock {
        val event = eventOf(row)
        val day = if (row is Row.WhichHour) dayOf(event) else null
        // As long as the entry is not known there is nothing to look at.
        val news = if (row is Row.WhichEntry) "" else check(row.draft, isDayAsked = row is Row.WhichDay)
        val words = event.written(listOf(news))
        val buttons = when (row) {
            is Row.WhichDay -> listOf(if (row.ask.options.isEmpty()) RowButton.PICK_DAY else RowButton.OTHER_DAY)
            is Row.WhichEntry -> listOf(RowButton.NO_ENTRY)
            is Row.WhichHour -> listOf(RowButton.PICK_HOUR, RowButton.UNKNOWN_HOUR)
        }
        return block(row, day, words, Look.UNSURE, Tap.MENU, listOf(ask(row)), buttons)
    }

    private fun ask(row: Row.Question): Ask {
        // When it is the title of the sheet as well, once is enough.
        val question = SheetWording.question(row).takeIf { it != SheetWording.title(sheet) }.orEmpty()
        return when (row) {
            is Row.WhichDay -> {
                val days = row.ask.options
                val isOneMonth = days.map { it.withDayOfMonth(1) }.distinct().size == 1
                val options = days.map { day ->
                    val words = if (isOneMonth) Wording.nearDate(day, near = day) else Wording.date(day, today)
                    Option(words) { pickDay(row.item, day) }
                }
                val reason = SheetWording.reason(row, sheet.items[row.item].date)
                Ask(options, question = question, reason = reason, isList = !isOneMonth)
            }
            is Row.WhichEntry -> {
                val options = row.entries.map { entry ->
                    Option(entry.nameOn(today, context)) { pickEntries(row.item, setOf(entry.id)) }
                }
                val all = Option(context.getString(R.string.sheet_all_entries)) {
                    pickEntries(row.item, row.entries.map { it.id }.toSet())
                }
                Ask(if (row.canBeAll) options + all else options, question = question, isList = true)
            }
            is Row.WhichHour ->
                Ask(emptyList(), question = question, reason = context.getString(R.string.sheet_hour_reason))
        }
    }

    /** "Jam 7" can be in the morning or in the evening. One of them is taken already, so this holds nothing up. */
    private fun hours(row: Row): Ask? {
        val hour = row.draft.start ?: return null
        val both: List<LocalTime> = listOf(hour, row.draft.otherStart ?: return null).sorted()
        val words = both.map { Wording.time(it) }
        return Ask(
            options = both.map { Option(Wording.time(it)) { pickHour(row.item, it) } },
            chosen = both.indexOf(hour),
            question = context.getString(R.string.sheet_which_hour, words[0], words[1]),
        )
    }

    /** "Kali ini saja" or "Seterusnya". Only when the choice can be made back, so nobody gets stuck in one of them. */
    private fun howLong(row: Row): Ask? {
        if (row is Row.Moved && row.before.classId == null) return null
        val isForGood = row is Row.ClassChanged || row is Row.Cancelled && row.isForGood
        val other = sheet.forGood(row.item, !isForGood).rows[row.item]
        val isPossible = when (row) {
            is Row.Moved -> other is Row.ClassChanged
            is Row.Cancelled -> other is Row.Cancelled && other.isForGood != isForGood
            else -> other is Row.Moved
        }
        if (!isPossible) return null
        val options = listOf(
            Option(context.getString(R.string.only_this_time)) { forGood(row.item, false) },
            Option(context.getString(R.string.from_now_on)) { forGood(row.item, true) },
        )
        return Ask(options, chosen = if (isForGood) 1 else 0)
    }

    private fun pickEntry(row: Row): List<RowButton> =
        if (sheet.choices(row.item).isEmpty()) emptyList() else listOf(RowButton.PICK_ENTRY)

    private fun clash(clash: Clash?): String {
        val other = clash?.event ?: return ""
        val words = if (clash.isSure) R.string.sheet_clash else R.string.sheet_clash_maybe
        return context.getString(words, other.title, other.start?.let { Wording.time(it) })
    }

    /** What Claude was not sure of. What is asked below the block does not have to be said once more. */
    private fun check(draft: Draft, isDayAsked: Boolean = false, isHourAsked: Boolean = false): String {
        val fields = FIELD_NAMES.keys.filter {
            it in draft.check && !(isDayAsked && it == Field.DATE) && !(isHourAsked && it == Field.TIME)
        }
        if (fields.isEmpty()) return ""
        return context.getString(
            R.string.sheet_check, Wording.list(fields.map { context.getString(FIELD_NAMES.getValue(it)) }),
        )
    }

    /** The entry that a row is about, as it will be as far as that is known. */
    private fun eventOf(row: Row): Event = when (row) {
        is Row.New -> row.event
        is Row.Moved -> row.after
        is Row.Completed -> row.after
        is Row.Cancelled -> row.changed.first().before
        is Row.Known -> row.events.first()
        is Row.NewClass -> row.new.sessionOnFirstDay()
        is Row.ClassChanged -> row.after.sessionOnFirstDay()
        is Row.WhichHour -> row.event
        is Row.WhichDay -> row.event?.let { it.movedBy(row.draft, it.date, sheet.message) } ?: placeholder(row.draft)
        is Row.WhichEntry, is Row.NotThere -> placeholder(row.draft)
    }

    private fun WeeklyClass.sessionOnFirstDay(): Event = line().event

    /** What the message says, on any day. Only for its words, because nobody knows the day yet. */
    private fun placeholder(draft: Draft): Event {
        val day = (draft.date as? DateAnswer.Known)?.date ?: today
        return checkNotNull(draft.withDate(day).toEvent(sheet.message))
    }

    private fun colorOf(row: Row): Int? = when (row) {
        is Row.NewClass -> row.new.color
        is Row.ClassChanged -> row.after.color
        else -> timetable.colorOf(eventOf(row))
    }

    private fun dayOf(event: Event) = DayName.Dated(event.date, today)

    private fun Event.written(news: List<String> = emptyList()): BlockText = line().text("").withExtra(news)

    private fun block(
        row: Row, day: DayName?, text: BlockText, look: Look, tap: Tap = Tap.NOTHING, asks: List<Ask> = emptyList(),
        buttons: List<RowButton> = emptyList(),
    ) = SheetBlock(row.item, day, text, look, colorOf(row), tap, asks, buttons)
}

/** With [news] below each other as what stands out. */
private fun BlockText.withExtra(news: List<String>): BlockText {
    val lines = news.filter { it.isNotEmpty() && it != extra }
    val spoken = (listOf(spoken) + lines).joinToString(", ")
    return copy(extra = (listOf(extra) + lines).filter { it.isNotEmpty() }.joinToString("\n"), spoken = spoken)
}
