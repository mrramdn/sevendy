package io.github.mrramdn.sevendy.remind

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import android.os.Looper
import io.github.mrramdn.sevendy.SevendyApp
import io.github.mrramdn.sevendy.core.Changes
import io.github.mrramdn.sevendy.core.Event
import io.github.mrramdn.sevendy.core.Kind
import io.github.mrramdn.sevendy.core.Timetable
import io.github.mrramdn.sevendy.core.WeeklyClass
import io.github.mrramdn.sevendy.waitUntil
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.TimeZone
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Reminders when the clock of the phone is set back or to another zone, and of a class without an hour. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ClockAndNoHourTest {

    private val app = RuntimeEnvironment.getApplication() as SevendyApp
    private val alarms = shadowOf(app.getSystemService(AlarmManager::class.java))
    private val notifications = app.getSystemService(NotificationManager::class.java)
    private val zone = TimeZone.getDefault()

    private val monday = LocalDate.of(2027, 1, 4)
    private val tuesday = monday.plusDays(1)
    private val quiz = Event(title = "Kuis", kind = Kind.EXAM, date = tuesday, start = LocalTime.of(10, 0))

    @After
    fun tearDown() = TimeZone.setDefault(zone)

    /** The titles of what the phone shows for the first time at [moment]. */
    private fun shownAt(moment: LocalDateTime): List<String> {
        notifications.cancelAll()
        app.now = { moment }
        runBlocking { ReminderWork.refresh(app) }
        return shadowOf(notifications).allNotifications
            .map { it.extras.getCharSequence(Notification.EXTRA_TITLE).toString() }
    }

    private fun save(changes: Changes) = runBlocking { app.store.apply(changes) }

    private fun nextAlarm(): LocalDateTime? = alarms.peekNextScheduledAlarm()?.let {
        LocalDateTime.ofInstant(Instant.ofEpochMilli(it.triggerAtMs), ZoneId.systemDefault())
    }

    @Test
    fun `a phone that is set back a day reminds again`() {
        shownAt(monday.atTime(8, 0))
        save(Changes(added = listOf(quiz)))
        assertEquals(listOf("Kuis"), shownAt(monday.atTime(19, 0)))
        assertEquals(emptyList<String>(), shownAt(tuesday.atTime(8, 0)))

        assertEquals(emptyList<String>(), shownAt(monday.atTime(8, 0)))
        assertEquals(monday.atTime(19, 0), nextAlarm())
        assertEquals(listOf("Kuis"), shownAt(monday.atTime(19, 0)))
        assertEquals(tuesday.atTime(9, 0), nextAlarm())
    }

    @Test
    fun `what was saved before the phone was set back keeps its reminders`() {
        shownAt(tuesday.atTime(8, 0))
        save(Changes(added = listOf(quiz)))

        shownAt(monday.atTime(8, 0))
        assertEquals(monday.atTime(19, 0), nextAlarm())
        assertEquals(listOf("Kuis"), shownAt(monday.atTime(19, 0)))
    }

    @Test
    fun `in another zone the reminder comes at the same hour`() {
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Jakarta"))
        shownAt(monday.atTime(20, 0))
        save(Changes(added = listOf(quiz)))
        shownAt(monday.atTime(20, 1))
        val inJakarta = checkNotNull(alarms.peekNextScheduledAlarm()).triggerAtMs

        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Jayapura"))
        app.sendBroadcast(Intent(Intent.ACTION_TIMEZONE_CHANGED).setPackage(app.packageName))
        shadowOf(Looper.getMainLooper()).idle()
        waitUntil("the alarm is set again") { alarms.peekNextScheduledAlarm()?.triggerAtMs != inJakarta }
        assertEquals(tuesday.atTime(9, 0), nextAlarm())
    }

    @Test
    fun `a class without an hour is reminded of at seven, also after a week that is cancelled`() {
        val basdat = WeeklyClass(
            name = "Basis Data", weekday = DayOfWeek.TUESDAY, timeWords = "jam ke-3",
            firstDay = monday, lastDay = monday.plusWeeks(16),
        )
        shownAt(monday.atTime(8, 0))
        save(Timetable().changesTo(Timetable() + basdat, emptyList()))
        shownAt(monday.atTime(8, 1))
        assertEquals(tuesday.atTime(7, 0), nextAlarm())

        val agenda = runBlocking { app.store.agenda() }
        save(agenda.cancelling(agenda.events.first()))
        assertEquals(emptyList<String>(), shownAt(tuesday.atTime(7, 0)))
        assertEquals(tuesday.plusWeeks(1).atTime(7, 0), nextAlarm())
        assertEquals(listOf("Basis Data"), shownAt(tuesday.plusWeeks(1).atTime(7, 0)))
    }
}
