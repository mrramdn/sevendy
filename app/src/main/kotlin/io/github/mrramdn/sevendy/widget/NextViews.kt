package io.github.mrramdn.sevendy.widget

import android.content.Context
import android.widget.RemoteViews
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.Agenda
import io.github.mrramdn.sevendy.core.DayLine
import io.github.mrramdn.sevendy.core.Look
import io.github.mrramdn.sevendy.core.lookOf
import io.github.mrramdn.sevendy.core.nextText
import io.github.mrramdn.sevendy.core.nextTwo
import io.github.mrramdn.sevendy.remind.Notifications
import java.time.LocalDateTime

/** Letters that are so much larger, in a widget that has [AIR] times the room that they need. */
private val LARGER = listOf(1.6f, 1.3f)
private const val AIR = 1.5f

private val SMALLER = listOf(0.85f, 0.7f)

/** So many letters a place has at most when it is a room, and no address. */
private const val SHORT_PLACE = 12

/** "Berikutnya": where to be now or next in large letters, and below it where after that. */
class NextViews(context: Context, agenda: Agenda, now: LocalDateTime) : WidgetViews(context, agenda, now) {

    private val lines = agenda.nextTwo(now)
    private val density = context.resources.displayMetrics.density
    private val side = context.resources.getDimension(R.dimen.widget_side)

    /** Above and below the text in a block, and between the two. */
    private val above = context.resources.getDimension(R.dimen.widget_above)
    private val gap = context.resources.getDimension(R.dimen.block_gap)

    /** The second block is as high as its text, but never too low to hit. */
    private val lowest = context.resources.getDimension(R.dimen.touch)

    override val isEmpty: Boolean get() = lines.isEmpty()

    /** What there is room for. Without a [moment], a [place] or a [second] block those are left out. */
    private data class Plan(
        val title: Words,
        val moment: Words?,
        val place: Words?,
        val second: Second? = null,
        /** How much more room than its text it asks for. */
        val air: Float = 1f,
    )

    private class Second(val title: Words, val details: Words)

    override fun of(size: WidgetSize): RemoteViews {
        val widget = RemoteViews(context.packageName, R.layout.widget_next)
        widget.setOnClickPendingIntent(android.R.id.background, Notifications.openApp(context, 0, eventId = null))
        widget.showIf(R.id.widget_next_nothing, isEmpty)
        widget.showIf(R.id.widget_next_blocks, !isEmpty)
        if (isEmpty) {
            widget.setTextViewText(R.id.widget_next_nothing, context.getString(R.string.nothing_planned))
            return widget
        }

        val room = (size.height - AROUND) * density
        val letters = Letters(context, (size.width - AROUND) * density - 2 * side)
        val plan = plans(letters, size.fontScale).firstOrNull { it.fits(room) } ?: letters.onlyTitle()
        widget.showFirst(plan, lines.first())
        widget.showIf(R.id.widget_second, plan.second != null)
        if (plan.second != null) widget.showSecond(plan.second, lines[1])
        return widget
    }

    /** From large letters with much air to small ones, the best first. */
    private fun plans(letters: Letters, fontScale: Float): Sequence<Plan> = sequence {
        for (share in LARGER) yieldAll(letters.whole(share).take(1).map { it.copy(air = AIR) })
        yieldAll(letters.whole(share = 1f))
        val alone = letters.first(share = 1f)
        yield(alone)
        yield(alone.copy(place = alone.place?.inOneLine()))
        yield(alone.copy(place = null))
        // Who has large letters rather has them a little smaller than no hour at all.
        for (share in SMALLER) if (share * fontScale >= 1f) yield(letters.first(share).copy(place = null))
        yield(alone.copy(title = alone.title.inOneLine(), place = null))
    }

    private fun Letters.first(share: Float): Plan {
        val text = lines.first().nextText(today)
        val title = fit(text.title, R.dimen.widget_large, isTitle = true, share)
        val besides = besides(title, share)
        return Plan(
            title = title,
            moment = fit(text.moment.keptTogether(), R.dimen.widget_text, share = besides),
            place = fit(text.place, R.dimen.widget_text, share = besides),
        )
    }

    /** A long name becomes small, and nothing else is ever larger than that. */
    private fun besides(title: Words, share: Float): Float =
        minOf(share, title.size / context.resources.getDimension(R.dimen.widget_text))

    /** With the second block, and with only the hour in that one. Nothing when there is no second entry. */
    private fun Letters.whole(share: Float): List<Plan> {
        val line = lines.getOrNull(1) ?: return emptyList()
        val text = line.nextText(today, after = lines.first().event.date)
        val moment = text.moment.keptTogether()
        // "Ruang 401" stays together as well, and a long address does not have to.
        val place = if (text.place.length <= SHORT_PLACE) text.place.keptTogether() else text.place
        val details = listOf(moment, place).filter { it.isNotEmpty() }.joinToString(", ")
        val first = first(share)
        val besides = besides(first.title, share)
        val title = fit(text.title, R.dimen.widget_text, isTitle = true, besides)
        return listOf(details, moment).map {
            first.copy(second = Second(title, fit(it, R.dimen.widget_text, share = besides)))
        }
    }

    private fun Letters.onlyTitle() = first(share = 1f).run { Plan(title.inOneLine(), null, null) }

    private fun Plan.fits(room: Float): Boolean {
        val first = listOfNotNull(moment, title, place).map { it.height }.sum() + 2 * above
        val both = if (second == null) first else {
            first + gap + maxOf(second.title.height + second.details.height + 2 * above, lowest)
        }
        return both * air <= room
    }

    private fun RemoteViews.showFirst(plan: Plan, line: DayLine) {
        // Together they are one group, and only the outside of that is round.
        val shape = if (plan.second == null) R.drawable.widget_block else R.drawable.widget_block_top
        setImageViewResource(R.id.widget_first_ground, shape)
        plan.title.showIn(this, R.id.widget_first_title)
        plan.moment?.showIn(this, R.id.widget_first_moment)
        showIf(R.id.widget_first_moment, !plan.moment?.text.isNullOrEmpty())
        plan.place?.showIn(this, R.id.widget_first_place)
        showIf(R.id.widget_first_place, !plan.place?.text.isNullOrEmpty())
        val ink = listOf(R.id.widget_first_moment, R.id.widget_first_title, R.id.widget_first_place)
        paint(R.id.widget_first_ground, line, look(line), ink)
        opens(R.id.widget_first, line)
    }

    private fun RemoteViews.showSecond(second: Second, line: DayLine) {
        second.title.showIn(this, R.id.widget_second_title)
        second.details.showIn(this, R.id.widget_second_details)
        showIf(R.id.widget_second_details, second.details.text.isNotEmpty())
        val ink = listOf(R.id.widget_second_title, R.id.widget_second_details)
        paint(R.id.widget_second_ground, line, look(line), ink)
        opens(R.id.widget_second, line)
    }

    private fun look(line: DayLine): Look = agenda.timetable.lookOf(line, now)
}

/** A line may end after "Sen 8 Feb," and not after "Sen". */
private fun String.keptTogether(): String = replace(Regex("(?<!,) "), "\u00A0")
