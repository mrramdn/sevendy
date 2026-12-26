package io.github.mrramdn.sevendy.settings

import android.app.AlarmManager
import android.app.NotificationManager
import android.content.DialogInterface
import android.content.pm.PackageManager
import android.graphics.Rect
import android.location.LocationManager
import android.os.Looper
import android.provider.Settings
import android.view.View
import androidx.core.view.isVisible
import io.github.mrramdn.sevendy.NO_APP
import io.github.mrramdn.sevendy.Pictures
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.Sample
import io.github.mrramdn.sevendy.campus.changeCampus
import io.github.mrramdn.sevendy.core.EventForm
import io.github.mrramdn.sevendy.core.Kind
import io.github.mrramdn.sevendy.data.Campus
import io.github.mrramdn.sevendy.remind.Notifications
import io.github.mrramdn.sevendy.waitUntil
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowActivity
import org.robolectric.shadows.ShadowAlarmManager
import org.robolectric.shadows.ShadowBuild

/** What the settings say and switch. What they do with the data is in [SettingsDataTest]. */
class SettingsScreenTest : SettingsTest() {

    @Test
    fun `the settings`() {
        giveEverything()
        val screen = open()
        assertEquals("Diizinkan 4 Januari 2027", screen.row(R.id.settings_reading).note())
        assertTrue(screen.row(R.id.settings_distance).note().endsWith("dari kampus (Binus Anggrek)"))
        Pictures.save(screen, "settings-light")
        screen.scrollDown()
        Pictures.save(screen, "settings-end-light")
    }

    @Test
    @Config(qualifiers = "+night")
    fun `the settings in the dark`() {
        giveEverything()
        Pictures.save(open(), "settings-dark")
    }

    @Test
    fun `the settings with large text`() {
        RuntimeEnvironment.setFontScale(2f)
        notifications.off()
        val screen = open()
        Pictures.save(screen, "settings-large")
        screen.scrollDown()
        Pictures.save(screen, "settings-end-large")
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-xhdpi")
    fun `the settings on a small phone`() = Pictures.save(open(), "settings-small")

    @Test
    @Config(qualifiers = "w320dp-h568dp-xhdpi")
    fun `the reminders on the smallest phone with large text`() {
        RuntimeEnvironment.setFontScale(2f)
        val screen = open()
        assertEquals("15 menit sebelum mulai, juga untuk acara mingguan", screen.row(R.id.settings_classes).note())
        // Once before scrolling, because only the picture brings the bars of the phone, and they take room.
        Pictures.save(screen, "settings-smallest-large")
        val changes = screen.row(R.id.settings_changes)
        changes.requestRectangleOnScreen(Rect(0, 0, changes.width, changes.height), true)
        Pictures.save(screen, "settings-changes-smallest-large")
    }

    @Test
    @Config(qualifiers = "in-rID-w848dp-h390dp-land-xhdpi")
    fun `the settings on a phone on its side`() = Pictures.save(open(), "settings-land")

    private fun NotificationManager.off() = shadowOf(this).setNotificationsEnabled(false)

    @Test
    fun `it says that reminders are off until they are on`() {
        notifications.off()
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val screen = controller.get()
        assertTrue(screen.findViewById<View>(R.id.settings_trouble).isVisible)
        Pictures.save(screen, "settings-reminders-off-light")

        screen.tap(R.id.settings_test)
        screen.waitFor("Contohnya tidak bisa muncul. Izinkan notifikasi Sevendy dulu.")

        controller.pause()
        shadowOf(notifications).setNotificationsEnabled(true)
        controller.resume()
        waitUntil("the tray is gone") { !screen.findViewById<View>(R.id.settings_trouble).isVisible }
    }

    @Test
    fun `the button asks for the permission to notify`() {
        notifications.off()
        val screen = open()
        screen.tap(R.id.settings_trouble_button)
        val asked = shadowOf(screen).lastRequestedPermission
        assertEquals(listOf(android.Manifest.permission.POST_NOTIFICATIONS), asked.requestedPermissions.toList())
    }

    @Test
    @Config(sdk = [31])
    fun `before Android 13 the button opens the settings of the phone`() {
        notifications.off()
        val screen = open()
        screen.tap(R.id.settings_trouble_button)
        val opened = shadowOf(screen).nextStartedActivity
        assertEquals(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS, opened.action)
    }

    @Test
    fun `it says when reminders can be late`() {
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        val screen = open()
        waitUntil("the tray is there") { screen.findViewById<View>(R.id.settings_trouble).isVisible }
        Pictures.save(screen, "settings-late-light")

        screen.tap(R.id.settings_trouble_button)
        val opened = shadowOf(screen).nextStartedActivity
        assertEquals(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, opened.action)
    }

    @Test
    fun `a test reminder`() {
        val screen = open()
        screen.tap(R.id.settings_test)
        screen.waitFor("Contohnya muncul di notifikasi.")
        assertEquals(1, shadowOf(notifications).size())
    }

    @Test
    fun `a phone that stops reminders by itself says where to change that`() {
        ShadowBuild.setManufacturer("Xiaomi")
        val screen = open()
        assertTrue(screen.row(R.id.settings_autostart).isVisible)
        Pictures.save(screen, "settings-autostart-light")

        screen.tap(R.id.settings_autostart)
        val opened = shadowOf(screen).nextStartedActivity
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, opened.action)
        assertEquals("package:${app.packageName}", opened.dataString)
    }

    @Test
    @Config(qualifiers = "+night")
    fun `the same in the dark`() {
        ShadowBuild.setManufacturer("OPPO")
        Pictures.save(open(), "settings-autostart-dark")
    }

    @Test
    fun `the same with large text`() {
        RuntimeEnvironment.setFontScale(2f)
        ShadowBuild.setManufacturer("vivo")
        val screen = open()
        // Once before scrolling, because only the picture brings the bars of the phone, and they take room.
        Pictures.save(screen, "settings-autostart-large")
        val row = screen.row(R.id.settings_autostart)
        row.requestRectangleOnScreen(Rect(0, 0, row.width, row.height), true)
        Pictures.save(screen, "settings-autostart-large")
    }

    @Test
    fun `other phones have no such row`() {
        ShadowBuild.setManufacturer("samsung")
        assertFalse(open().row(R.id.settings_autostart).isVisible)
    }

    @Test
    fun `the weekly classes can be switched off`() {
        val screen = open()
        assertTrue(screen.row(R.id.settings_classes).isOn)
        screen.tap(R.id.settings_classes)
        waitUntil("the switch is off") { !screen.row(R.id.settings_classes).isOn }
        assertFalse(app.choices.remindsOfClasses)
    }

    @Test
    fun `switching off the distance forgets the campus`() {
        giveEverything()
        val screen = open()
        screen.tap(R.id.settings_distance)
        waitUntil("the switch is off") { !screen.row(R.id.settings_distance).isOn }
        assertNull(app.choices.campus)
    }

    @Test
    fun `reading is only allowed after the explanation`() {
        val screen = open()
        screen.tap(R.id.settings_reading)
        assertNull(app.consent.givenOn)
        Pictures.save(screen, "settings-consent-light")

        tapOnDialog(DialogInterface.BUTTON_POSITIVE)
        waitUntil("the switch is on") { screen.row(R.id.settings_reading).isOn }
        assertEquals(LocalDate.of(2027, 1, 4), app.consent.givenOn)

        screen.tap(R.id.settings_reading)
        waitUntil("the switch is off") { !screen.row(R.id.settings_reading).isOn }
        assertNull(app.consent.givenOn)
        assertEquals("Belum diizinkan", screen.row(R.id.settings_reading).note())
    }

    @Test
    fun `two quick taps ask once, and do not open the settings of the phone`() {
        notifications.off()
        val screen = open()
        screen.tap(R.id.settings_trouble_button)
        val asked = shadowOf(screen).lastRequestedPermission
        screen.tap(R.id.settings_trouble_button)
        shadowOf(Looper.getMainLooper()).idle()
        assertSame(asked, shadowOf(screen).lastRequestedPermission)
        assertFalse(screen.hasOpenedPhoneSettings())
    }

    @Test
    fun `a question that Android no longer shows opens the settings of the phone`() {
        notifications.off()
        val screen = open()
        screen.tap(R.id.settings_trouble_button)
        screen.refuse(shadowOf(screen).lastRequestedPermission)
        assertTrue(screen.hasOpenedPhoneSettings())
    }

    @Test
    fun `a no after the phone was turned is a no`() {
        notifications.off()
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        controller.get().tap(R.id.settings_trouble_button)
        val asked = shadowOf(controller.get()).lastRequestedPermission
        val turned = controller.recreate().get()
        turned.refuse(asked)
        assertFalse(turned.hasOpenedPhoneSettings())
    }

    /** The question for a permission is a screen of the system as well, and comes along in this list. */
    private fun SettingsActivity.hasOpenedPhoneSettings(): Boolean =
        generateSequence { shadowOf(this).nextStartedActivity }
            .any { it.action == Settings.ACTION_APP_NOTIFICATION_SETTINGS }

    private fun SettingsActivity.refuse(asked: ShadowActivity.PermissionsRequest) {
        onRequestPermissionsResult(
            asked.requestCode, asked.requestedPermissions, intArrayOf(PackageManager.PERMISSION_DENIED),
        )
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun `it says when one kind of reminder is off`() {
        val channel = notifications.getNotificationChannel(Notifications.EVENING_CHANNEL)
        channel.importance = NotificationManager.IMPORTANCE_NONE
        notifications.createNotificationChannel(channel)
        val screen = open()
        Pictures.save(screen, "settings-channel-off-light")
        screen.tap(R.id.settings_trouble_button)
        val opened = shadowOf(screen).nextStartedActivity
        assertEquals(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS, opened.action)
        assertEquals(Notifications.EVENING_CHANNEL, opened.getStringExtra(Settings.EXTRA_CHANNEL_ID))
    }

    @Test
    fun `two quick taps open a screen once`() {
        val screen = open()
        screen.tap(R.id.settings_privacy)
        screen.tap(R.id.settings_privacy)
        assertEquals(PrivacyActivity::class.java.name, shadowOf(screen).nextStartedActivity.component?.className)
        assertNull(shadowOf(screen).nextStartedActivity)
    }

    @Test
    fun `a phone without a file picker says so`() {
        val screen = open()
        shadowOf(app).checkActivities(true)
        screen.tap(R.id.settings_backup)
        screen.waitFor(NO_APP)
    }

    @Test
    fun `the next alarm follows the switches`() {
        val today = Sample.now.toLocalDate()
        val tomorrow = today.plusDays(1)
        val weekly = EventForm(
            kind = Kind.CLASS, title = "Basis Data", start = LocalTime.of(13, 0), end = LocalTime.of(14, 0),
            isWeekly = true, weekdays = setOf(tomorrow.dayOfWeek),
        )
        Sample.save(app) { app.store.agenda().adding(weekly, today) }
        val screen = open()
        waitUntil("a quarter of an hour before") { nextAlarm() == tomorrow.atTime(12, 45) }

        app.changeCampus(Campus("Binus Anggrek", -6.2, 106.8))
        waitUntil("an hour before") { nextAlarm() == tomorrow.atTime(12, 0) }

        screen.tap(R.id.settings_classes)
        waitUntil("no alarm") { nextAlarm() == null }
    }

    private fun nextAlarm(): LocalDateTime? {
        val alarm = shadowOf(app.getSystemService(AlarmManager::class.java)).peekNextScheduledAlarm() ?: return null
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(alarm.triggerAtMs), ZoneId.systemDefault())
    }

    @Test
    fun `it says so when the location of the phone is off, and a tap leads to where it is`() {
        giveEverything()
        val location = shadowOf(app.getSystemService(LocationManager::class.java))
        location.setLocationEnabled(false)
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val screen = controller.get()
        val row = screen.row(R.id.settings_distance)
        val words = "Lokasi ponselmu mati, jadi jaraknya tidak bisa dicek. Ketuk untuk menyalakan."
        waitUntil("it says so") { row.note() == words }
        assertTrue(row.isOn)
        Pictures.save(screen, "settings-location-off-light")

        shadowOf(app).checkActivities(true)
        screen.tap(R.id.settings_distance)
        screen.waitFor(NO_APP)
        shadowOf(app).checkActivities(false)
        repeat(2) { screen.tap(R.id.settings_distance) }
        assertEquals(Settings.ACTION_LOCATION_SOURCE_SETTINGS, shadowOf(screen).nextStartedActivity?.action)
        assertNull(shadowOf(screen).nextStartedActivity)
        assertEquals("Binus Anggrek", app.choices.campus?.name)

        controller.pause()
        location.setLocationEnabled(true)
        controller.resume()
        waitUntil("it can look again") { row.note().endsWith("dari kampus (Binus Anggrek)") }
    }
}
