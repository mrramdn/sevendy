package io.github.mrramdn.sevendy.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.database.SQLException
import android.os.Bundle
import android.os.SystemClock
import android.widget.RemoteViews
import io.github.mrramdn.sevendy.SevendyApp
import io.github.mrramdn.sevendy.core.Kind
import io.github.mrramdn.sevendy.core.State
import io.github.mrramdn.sevendy.core.nextEnd
import io.github.mrramdn.sevendy.remind.ReminderReceiver
import java.time.Duration
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** So long a task that was ticked off in a widget stays there, for a second tap that takes it back. */
private val STAYS: Duration = Duration.ofMinutes(1)

/** Nobody sees what the first tap did and corrects it faster than this. */
private const val DOUBLE_TAP_MS = 600L

/** Android 12 makes a shorter window as long as this anyway. */
private const val WINDOW_MS = 10 * 60_000L

/** Draws all widgets of the app, and does what a tap on a check in one of them asks for. */
class Widgets(private val sevendy: SevendyApp) {

    /** Some devices have no widgets at all. */
    private val manager: AppWidgetManager? = sevendy.getSystemService(AppWidgetManager::class.java)

    val canBeUsed: Boolean get() = manager != null

    /** Whether the home screen of this phone lets an app offer its widgets. */
    val canBeOffered: Boolean get() = manager?.isRequestPinAppWidgetSupported == true

    /** One after the other, or an agenda that was read earlier could be drawn over a newer one. */
    private val drawing = Mutex()

    private val placings = MutableStateFlow(0)

    /** Goes up each time that Android says that a widget was put on the home screen. */
    val placed: StateFlow<Int> = placings.asStateFlow()

    /** The phone can have widgets, and there is none of Sevendy. */
    fun areMissing(): Boolean = canBeUsed && WidgetKind.entries.all { countOf(it) == 0 }

    fun countOf(kind: WidgetKind): Int = idsOf(kind).size

    private fun idsOf(kind: WidgetKind): IntArray =
        manager?.getAppWidgetIds(ComponentName(sevendy, kind.provider)) ?: IntArray(0)

    /** The home screen of this phone. Tests put one here that says yes and does nothing, as there are some. */
    var ask: (provider: ComponentName, whenPlaced: PendingIntent) -> Boolean =
        { provider, whenPlaced -> manager?.requestPinAppWidget(provider, null, whenPlaced) == true }

    /** Asks the home screen to take a widget. False when it does not even ask the user. */
    fun offer(kind: WidgetKind): Boolean =
        ask(ComponentName(sevendy, kind.provider), PlacedReceiver.intent(sevendy, kind))

    fun onPlaced() {
        placings.value++
    }

    /** Draws every widget again. Safe to call at any moment. */
    suspend fun redraw() {
        if (!canBeUsed || areMissing()) return
        drawing.withLock {
            val now = sevendy.now()
            val agenda = sevendy.store.agenda()
            val fontScale = sevendy.resources.configuration.fontScale
            for (kind in WidgetKind.entries) {
                val ids = idsOf(kind)
                if (ids.isEmpty()) continue
                val views = kind.views(sevendy, agenda, now, justTicked(now))
                for (id in ids) {
                    manager?.updateAppWidget(id, views.forBothWays(kind, manager.getAppWidgetOptions(id), fontScale))
                }
            }
            redrawAt(agenda.nextEnd(now))
        }
    }

    /** Upright a widget is narrow and high, and with the phone on its side the other way round. */
    private fun WidgetViews.forBothWays(kind: WidgetKind, options: Bundle, fontScale: Float): RemoteViews {
        // Some home screens never tell the size, or say zero. Then it is the one that the widget has at first.
        fun side(name: String, usual: Int) = options.getInt(name).takeIf { it > 0 } ?: usual
        fun size(width: String, height: String) =
            WidgetSize(side(width, kind.width), side(height, kind.height), fontScale)
        return RemoteViews(
            of(size(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)),
            of(size(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)),
        )
    }

    /**
     * Without this a class that is over could stand there for another half hour, and yesterday after midnight. It does
     * not wake the phone up: when it sleeps, nobody looks at its home screen, and the alarm comes as soon as it wakes.
     */
    private fun redrawAt(moment: LocalDateTime) {
        val fire = PendingIntent.getBroadcast(
            sevendy,
            0,
            // The action keeps it apart from the alarm of the reminders.
            Intent(sevendy, ReminderReceiver::class.java).setAction("io.github.mrramdn.sevendy.REDRAW"),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val millis = moment.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        sevendy.getSystemService(AlarmManager::class.java).setWindow(AlarmManager.RTC, millis, WINDOW_MS, fire)
    }

    /** What was checked in a widget, and when. Only in memory: after a restart of the app it is simply gone. */
    private val ticked = mutableMapOf<Long, LocalDateTime>()

    private fun justTicked(now: LocalDateTime): Set<Long> = synchronized(ticked) {
        ticked.values.removeAll { now !in it..it.plus(STAYS) }
        ticked.keys.toSet()
    }

    private val checking = Mutex()

    /** The entry that was checked last, and when, on the clock that nobody can change. */
    private var lastCheck: Pair<Long, Long>? = null

    /**
     * Marks a deadline as handed in, or as open again. Each tap says which of the two it wants, so that of two quick
     * ones the second changes nothing. An entry that is gone, or is like that already, stays as it is.
     */
    suspend fun check(eventId: Long, isDone: Boolean) = checking.withLock {
        // The widget can have been drawn again between two quick taps, and then the second one asks for the opposite.
        val isSecondTap = lastCheck?.let { (id, at) ->
            id == eventId && SystemClock.elapsedRealtime() - at < DOUBLE_TAP_MS
        }
        if (isSecondTap == true) return@withLock
        val agenda = sevendy.store.agenda()
        val event = agenda.events.find { it.id == eventId && it.kind == Kind.DEADLINE } ?: return@withLock
        if (event.state != if (isDone) State.ACTIVE else State.DONE) return@withLock
        // Before it is written, because the write already draws the widgets again. When it fails, a row that could not
        // be taken back is still there as well.
        synchronized(ticked) { ticked[eventId] = sevendy.now() }
        try {
            sevendy.store.apply(if (isDone) agenda.finishing(event) else agenda.reopening(event))
            if (!isDone) synchronized(ticked) { ticked -= eventId }
            lastCheck = eventId to SystemClock.elapsedRealtime()
        } catch (e: SQLException) {
            // The phone is full. The row stays as it was, so nobody thinks that it was saved.
        }
    }
}
