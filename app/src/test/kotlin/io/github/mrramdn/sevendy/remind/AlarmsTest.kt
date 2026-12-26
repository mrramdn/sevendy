package io.github.mrramdn.sevendy.remind

import android.app.AlarmManager
import io.github.mrramdn.sevendy.main.MainActivity
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowAlarmManager
import org.robolectric.shadows.ShadowBuild

@RunWith(RobolectricTestRunner::class)
class AlarmsTest {

    private val app = RuntimeEnvironment.getApplication()
    private val alarms = shadowOf(app.getSystemService(AlarmManager::class.java))
    private val moment = LocalDateTime.of(2027, 1, 4, 13, 5)
    private val millis = moment.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    @Before
    fun setUp() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        // Without the alarm that the app sets when it starts.
        Alarms.set(app, null)
    }

    @Test
    fun `an ordinary phone gets an exact alarm`() {
        ShadowBuild.setManufacturer("Google")
        Alarms.set(app, moment)
        val alarm = alarms.scheduledAlarms.single()
        assertEquals(millis, alarm.triggerAtMs)
        assertNull(alarm.alarmClockInfo)
    }

    @Test
    fun `a phone that freezes apps gets the alarm of an alarm clock, and only one`() {
        ShadowBuild.setManufacturer("Xiaomi")
        Alarms.set(app, moment.minusHours(1))
        Alarms.set(app, moment)
        val alarm = alarms.scheduledAlarms.single()
        assertEquals(millis, alarm.triggerAtMs)
        val clock = alarm.alarmClockInfo
        assertNotNull(clock)
        val opens = shadowOf(clock?.showIntent).savedIntent
        assertEquals(MainActivity::class.java.name, opens.component?.className)

        Alarms.set(app, null)
        assertTrue(alarms.scheduledAlarms.isEmpty())
    }

    @Test
    fun `some makers are known to stop apps`() {
        for (maker in listOf("Xiaomi", "Redmi", "POCO", "OPPO", "vivo", "realme", "HUAWEI")) {
            assertTrue(maker, stopsApps(maker))
        }
        for (maker in listOf("samsung", "Google", "INFINIX", "")) assertFalse(maker, stopsApps(maker))
    }
}
