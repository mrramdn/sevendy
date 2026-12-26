package io.github.mrramdn.sevendy.remind

import android.Manifest.permission.ACCESS_BACKGROUND_LOCATION
import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import android.location.Location
import android.location.LocationManager
import android.os.Looper
import android.os.SystemClock
import io.github.mrramdn.sevendy.Sample
import io.github.mrramdn.sevendy.SevendyApp
import io.github.mrramdn.sevendy.core.Changes
import io.github.mrramdn.sevendy.core.Event
import io.github.mrramdn.sevendy.core.Kind
import io.github.mrramdn.sevendy.core.State
import io.github.mrramdn.sevendy.data.Campus
import io.github.mrramdn.sevendy.waitUntil
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager

/** From the alarm to what appears on the screen, the way it goes on a phone while the app is closed. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "in-rID-w390dp-h848dp-xhdpi")
class ReminderWorkTest {

    private val app = RuntimeEnvironment.getApplication() as SevendyApp
    private val alarms = shadowOf(app.getSystemService(AlarmManager::class.java))
    private val notifications = app.getSystemService(NotificationManager::class.java)
    private val locations = app.getSystemService(LocationManager::class.java)

    private val monday = LocalDate.of(2027, 1, 4)
    private val tuesday = monday.plusDays(1)
    private val wednesday = monday.plusDays(2)

    @Before
    fun setUp() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        Sample.fill(app)
        refreshAt(Sample.now)
    }

    private fun refreshAt(moment: LocalDateTime) {
        app.now = { moment }
        runBlocking { ReminderWork.refresh(app) }
    }

    /** The phone sends [intent] at [moment]. */
    private fun receive(moment: LocalDateTime, intent: Intent) {
        app.now = { moment }
        app.sendBroadcast(intent.setPackage(app.packageName))
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun alarmGoesOffAt(moment: LocalDateTime) = receive(moment, Intent(app, ReminderReceiver::class.java))

    private fun nextAlarm(): LocalDateTime? = alarms.peekNextScheduledAlarm()?.let {
        LocalDateTime.ofInstant(Instant.ofEpochMilli(it.triggerAtMs), ZoneId.systemDefault())
    }

    private fun onScreen(): List<Notification> = notifications.activeNotifications.map { it.notification }

    private fun Notification.words(name: String): String = extras.getCharSequence(name).toString()

    private fun waitFor(title: String, text: String): Notification {
        waitUntil("$title is on the screen") { onScreen().any { it.words(Notification.EXTRA_TITLE) == title } }
        val found = onScreen().single()
        assertEquals(text, found.words(Notification.EXTRA_TEXT))
        return found
    }

    @Test
    fun `the alarm brings the reminder and sets the next alarm`() {
        assertEquals(monday.atTime(13, 5), nextAlarm())

        alarmGoesOffAt(monday.atTime(13, 5))
        waitFor("Basis Data", "Hari ini 13.20, Ruang 401.")
        waitUntil("the next alarm is there") { nextAlarm() == monday.atTime(19, 0) }

        alarmGoesOffAt(monday.atTime(19, 0))
        waitFor("Kelas pengganti Basis Data", "Besok (Selasa) 13.00, Ruang 401. Bawa laptop.")
        waitUntil("the next alarm is there") { nextAlarm() == tuesday.atTime(7, 5) }
    }

    @Test
    fun `what the phone missed while it was off comes when it starts, and the alarm is back`() {
        Alarms.set(app, null)
        assertEquals(null, nextAlarm())

        receive(monday.atTime(21, 40), Intent(Intent.ACTION_BOOT_COMPLETED))
        waitFor("Kelas pengganti Basis Data", "Besok (Selasa) 13.00, Ruang 401. Bawa laptop.")
        waitUntil("the next alarm is there") { nextAlarm() == tuesday.atTime(7, 5) }
    }

    @Test
    fun `a deadline that is done has no second reminder`() {
        refreshAt(tuesday.atTime(18, 0))
        alarmGoesOffAt(tuesday.atTime(19, 0))
        val reminder = waitFor("Laporan praktikum", "Paling telat besok (Rabu) 23.59.")

        reminder.actions.single().actionIntent.send()
        waitUntil("it is off the screen") { onScreen().isEmpty() }
        val report = runBlocking { app.store.agenda() }.events.single { it.title == "Laporan praktikum" }
        assertEquals(State.DONE, report.state)

        refreshAt(wednesday.atTime(20, 0))
        // At 19.00 the task for Thursday was reminded of, and nothing of the report at 20.00.
        assertEquals(listOf("Tugas 3 Statistika"), onScreen().map { it.words(Notification.EXTRA_TITLE) })
    }

    @Test
    fun `with notifications off a reminder waits`() {
        shadowOf(notifications).setNotificationsEnabled(false)
        refreshAt(monday.atTime(19, 0))
        assertEquals(emptyList<Notification>(), onScreen())

        shadowOf(notifications).setNotificationsEnabled(true)
        refreshAt(monday.atTime(19, 30))
        waitFor("Kelas pengganti Basis Data", "Besok (Selasa) 13.00, Ruang 401. Bawa laptop.")
    }

    /** The phone looks where it is an hour before Basis Data, and finds itself [north] of the campus. */
    private fun lookFrom(north: Double, answersAt: LocalDateTime = monday.atTime(12, 20)) {
        shadowOf(app).grantPermissions(ACCESS_COARSE_LOCATION, ACCESS_BACKGROUND_LOCATION)
        shadowOf(locations).setProviderEnabled(LocationManager.NETWORK_PROVIDER, true)
        app.choices.campus = Campus("Binus Anggrek", -6.2018, 106.78)
        refreshAt(monday.atTime(12, 0))
        assertEquals(monday.atTime(12, 20), nextAlarm())

        val here = Location(LocationManager.NETWORK_PROVIDER).apply {
            latitude = -6.2018 + north
            longitude = 106.78
            time = System.currentTimeMillis()
            elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
        }
        alarmGoesOffAt(monday.atTime(12, 20))
        waitUntil("it asks where the phone is") { shadowOf(locations).locationRequests().isNotEmpty() }
        // Before it knows, because a phone can freeze the app in the middle of this.
        assertEquals(monday.atTime(13, 5), nextAlarm())
        app.now = { answersAt }
        shadowOf(locations).simulateLocation(here)
        waitUntil("it knows where the phone is") { shadowOf(locations).locationRequests().isEmpty() }
        // Waits until the one before it is done.
        refreshAt(answersAt)
    }

    private fun org.robolectric.shadows.ShadowLocationManager.locationRequests() =
        getLocationUpdateListeners(LocationManager.NETWORK_PROVIDER)

    @Test
    fun `far from the campus the reminder comes an hour before the class`() {
        lookFrom(north = 0.11)
        waitFor("Basis Data", "Hari ini 13.20, Ruang 401. Kamu masih sekitar 12 km dari kampus.")

        alarmGoesOffAt(monday.atTime(13, 5))
        waitUntil("the ordinary reminder takes its place") {
            onScreen().single().words(Notification.EXTRA_TEXT) == "Hari ini 13.20, Ruang 401."
        }
    }

    @Test
    fun `near the campus there is only the ordinary reminder`() {
        lookFrom(north = 0.01)
        assertEquals(emptyList<Notification>(), onScreen())
    }

    @Test
    fun `an answer that comes much later says nothing`() {
        lookFrom(north = 0.11, answersAt = monday.atTime(12, 50))
        assertEquals(emptyList<Notification>(), onScreen())
    }

    private fun forTuesday(title: String, hour: Int, vararg bring: String) = Event(
        title = title, kind = Kind.EXAM, date = tuesday, start = LocalTime.of(hour, 0), place = "Gedung A, Ruang 401",
        bring = bring.toList(),
    )

    @Test
    fun `the evening for several entries ends with what to bring, each thing once`() {
        val quiz = forTuesday("Kuis Statistika", 9, "kalkulator", "Laptop")
        Sample.save(app) { Changes(added = listOf(quiz, forTuesday("Kuis PBO", 15, "KTM"))) }
        alarmGoesOffAt(monday.atTime(19, 0))
        val closed = "09.00 Kuis Statistika, 13.00 Kelas pengganti Basis Data, 15.00 Kuis PBO"
        val evening = waitFor("Besok (Selasa)", closed)
        assertEquals(
            """
            09.00 Kuis Statistika, Gedung A, Ruang 401
            13.00 Kelas pengganti Basis Data, Ruang 401
            15.00 Kuis PBO, Gedung A, Ruang 401
            Bawa kalkulator, Laptop, dan KTM.
            """.trimIndent(),
            evening.words(Notification.EXTRA_BIG_TEXT),
        )
    }

    @Test
    fun `what to bring is still there when there are more entries than lines`() {
        Sample.save(app) { Changes(added = (7..12).map { forTuesday("Kuis $it", it, "KTM") }) }
        alarmGoesOffAt(monday.atTime(19, 0))
        waitUntil("it is on the screen") { onScreen().isNotEmpty() }
        val lines = onScreen().single().words(Notification.EXTRA_BIG_TEXT).lines()
        assertEquals(listOf("dan 2 jadwal lagi", "Bawa KTM dan laptop."), lines.takeLast(2))
        assertEquals(7, lines.size)
    }

    @Test
    fun `with large text there is room for fewer entries`() {
        RuntimeEnvironment.setFontScale(2f)
        Sample.save(app) { Changes(added = (7..12).map { forTuesday("Kuis $it", it, "KTM") }) }
        alarmGoesOffAt(monday.atTime(19, 0))
        waitUntil("it is on the screen") { onScreen().isNotEmpty() }
        val lines = onScreen().single().words(Notification.EXTRA_BIG_TEXT).lines()
        assertEquals(listOf("dan 5 jadwal lagi", "Bawa KTM dan laptop."), lines.takeLast(2))
        assertEquals(4, lines.size)
    }
}
