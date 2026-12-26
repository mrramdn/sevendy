package io.github.mrramdn.sevendy.campus

import android.Manifest.permission.ACCESS_BACKGROUND_LOCATION
import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.location.Location
import android.location.LocationManager
import android.location.LocationManager.NETWORK_PROVIDER
import android.os.Looper
import android.os.SystemClock
import io.github.mrramdn.sevendy.SevendyApp
import io.github.mrramdn.sevendy.data.Campus
import io.github.mrramdn.sevendy.waitUntil
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock

/** When a position that the phone knows already is used, and when it has to look again. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WhereaboutsTest {

    private val app = RuntimeEnvironment.getApplication() as SevendyApp
    private val locations = shadowOf(app.getSystemService(LocationManager::class.java))
    private val campus = Campus("Binus Anggrek", latitude = -6.2, longitude = 106.8)

    @Before
    fun setUp() {
        shadowOf(app).grantPermissions(ACCESS_COARSE_LOCATION, ACCESS_BACKGROUND_LOCATION)
        locations.setProviderEnabled(NETWORK_PROVIDER, true)
    }

    private fun positionAt(latitude: Double) = Location(NETWORK_PROVIDER).apply {
        this.latitude = latitude
        longitude = 106.8
        // The clock of the phone was wrong at that moment, and that must not matter.
        time = 0
        elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
    }

    private fun wasHere(latitude: Double, minutesAgo: Long) {
        locations.setLastKnownLocation(NETWORK_PROVIDER, positionAt(latitude))
        ShadowSystemClock.advanceBy(Duration.ofMinutes(minutesAgo))
    }

    private fun <T> begin(look: suspend () -> T): Deferred<T> {
        val answer = CoroutineScope(Dispatchers.Main).async { look() }
        shadowOf(Looper.getMainLooper()).idle()
        return answer
    }

    private fun findWithinTenMinutes() = begin { Whereabouts.find(app, Duration.ofMinutes(10)) }

    private fun isAsked(): Boolean = locations.getLocationUpdateListeners(NETWORK_PROVIDER).isNotEmpty()

    @Test
    fun `a recent position is the answer at once`() {
        wasHere(-6.3, minutesAgo = 9)
        assertEquals(-6.3, findWithinTenMinutes().getCompleted()?.latitude)
    }

    @Test
    fun `for one that is too old the phone looks again`() {
        wasHere(-6.3, minutesAgo = 11)
        val answer = findWithinTenMinutes()
        assertTrue(isAsked())
        locations.simulateLocation(positionAt(-6.4))
        waitUntil("there is an answer") { answer.isCompleted }
        assertEquals(-6.4, answer.getCompleted()?.latitude)
    }

    @Test
    fun `without any position it gives up after a while`() {
        val answer = findWithinTenMinutes()
        assertTrue(isAsked())
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(8))
        assertTrue(answer.isCompleted)
        assertNull(answer.getCompleted())
    }

    @Test
    fun `the distance takes a position of up to half an hour old`() {
        wasHere(-6.3, minutesAgo = 29)
        val kilometres = begin { Whereabouts.kilometresTo(app, campus) }.getCompleted()
        assertEquals(11.1, checkNotNull(kilometres), 0.1)

        ShadowSystemClock.advanceBy(Duration.ofMinutes(2))
        begin { Whereabouts.kilometresTo(app, campus) }
        assertTrue(isAsked())
    }
}
