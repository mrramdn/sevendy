package io.github.mrramdn.sevendy.ui

import android.app.Application
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ScreenOpenerTest {

    private val owner = object : LifecycleOwner {
        override val lifecycle = LifecycleRegistry(this)
    }
    private val screens = ScreenOpener(owner, screen = { error("Every app is there") })
    private var opened = 0

    private fun tap() = screens.open { opened++ }

    private fun letPass(seconds: Long) = ShadowSystemClock.advanceBy(Duration.ofSeconds(seconds))

    @Before
    fun comeInSight() = owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)

    @Test
    fun `the second of two quick taps opens nothing`() {
        repeat(2) { tap() }
        assertEquals(1, opened)
    }

    @Test
    fun `on a slow phone a later tap opens nothing either, as long as this screen is not back`() {
        tap()
        owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        letPass(seconds = 5)
        tap()
        assertEquals(1, opened)
        owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        tap()
        assertEquals(2, opened)
    }

    /** A map, for example. This screen is never left then. */
    @Test
    fun `what opens in the other half of a split screen does not stand in the way`() {
        tap()
        letPass(seconds = 2)
        tap()
        assertEquals(2, opened)
    }
}
