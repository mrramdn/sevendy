package io.github.mrramdn.sevendy.widget

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.DrawableRes
import androidx.annotation.IdRes
import io.github.mrramdn.sevendy.core.Agenda
import io.github.mrramdn.sevendy.core.DayLine
import io.github.mrramdn.sevendy.core.Look
import io.github.mrramdn.sevendy.core.Wording
import io.github.mrramdn.sevendy.core.text
import io.github.mrramdn.sevendy.remind.Notifications
import io.github.mrramdn.sevendy.ui.Palette
import java.time.LocalDate
import java.time.LocalDateTime

/** Describes a widget for the home screen, which is another app and draws it. */
abstract class WidgetViews(
    protected val context: Context,
    protected val agenda: Agenda,
    protected val now: LocalDateTime,
) {
    protected val today: LocalDate = now.toLocalDate()

    private val isDark = context.resources.configuration.isNight()
    private val light = Palette(context.inTheme(Configuration.UI_MODE_NIGHT_NO))
    private val dark = Palette(context.inTheme(Configuration.UI_MODE_NIGHT_YES))

    /** There is nothing that this widget could show. */
    abstract val isEmpty: Boolean

    abstract fun of(size: WidgetSize): RemoteViews

    /**
     * Puts [shape] in the block [ground] of an entry and paints it, with everything of [ink] that is written on it. The
     * shape has to be sent along: on the home screen of HyperOS, all shapes from a layout get the colour set last.
     */
    protected fun RemoteViews.paint(
        @IdRes ground: Int, @DrawableRes shape: Int, line: DayLine, look: Look, @IdRes ink: List<Int>,
    ) {
        setImageViewResource(ground, shape)
        val color = agenda.timetable.colorOf(line.event)
        val byDay = light.coat(look, color)
        val byNight = dark.coat(look, color)
        setColor(ground, "setColorFilter", byDay.ground, byNight.ground)
        for (id in ink) {
            setColor(id, "setTextColor", byDay.ink, byNight.ink)
        }
    }

    /** In the colour of what is written on that block. */
    protected fun RemoteViews.paintPicture(@IdRes id: Int, line: DayLine, look: Look) {
        fun ink(palette: Palette): Int = palette.coat(look, agenda.timetable.colorOf(line.event)).ink
        setColor(id, "setColorFilter", ink(light), ink(dark))
    }

    /** A tap opens the entry, and a screen reader says all of it. */
    protected fun RemoteViews.opens(@IdRes id: Int, line: DayLine, spoken: String = line.spoken()) {
        val event = line.event
        setContentDescription(id, spoken)
        setOnClickPendingIntent(id, Notifications.openApp(context, event.id.toInt(), event.id))
    }

    private fun DayLine.spoken(): String = "${Wording.date(event.date, today)}, ${text().spoken}"

    protected fun RemoteViews.showOrHide(@IdRes id: Int, words: String) {
        setTextViewText(id, words)
        showIf(id, words.isNotEmpty())
    }

    protected fun RemoteViews.showIf(@IdRes id: Int, isShown: Boolean) =
        setViewVisibility(id, if (isShown) View.VISIBLE else View.GONE)

    /** From Android 12 on the home screen takes the right one of the two itself, at once when the theme changes. */
    private fun RemoteViews.setColor(@IdRes id: Int, method: String, byDay: Int, byNight: Int) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            setColorInt(id, method, byDay, byNight)
        } else {
            setInt(id, method, if (isDark) byNight else byDay)
        }
    }
}

private fun Configuration.isNight(): Boolean =
    uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

/** [night] is one of Configuration.UI_MODE_NIGHT. */
private fun Context.inTheme(night: Int): Context {
    val theme = Configuration(resources.configuration)
    theme.uiMode = theme.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv() or night
    return createConfigurationContext(theme)
}
