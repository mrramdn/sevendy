package io.github.mrramdn.sevendy.settings

import android.content.Intent
import android.view.View
import android.widget.TextView
import io.github.mrramdn.sevendy.NO_APP
import io.github.mrramdn.sevendy.Pictures
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.waitForLine
import io.github.mrramdn.sevendy.waitUntil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "in-rID-w390dp-h848dp-xhdpi")
class AboutScreensTest {

    private fun privacy() = Robolectric.buildActivity(PrivacyActivity::class.java).setup().get()

    private fun licences(): LicencesActivity {
        val screen = Robolectric.buildActivity(LicencesActivity::class.java).setup().get()
        waitUntil("the licence is there") { screen.findViewById<TextView>(R.id.licences_ofl).length() > 0 }
        return screen
    }

    /** Longer than a phone, to see all of it in one picture. */
    @Test
    @Config(qualifiers = "w390dp-h2480dp-xhdpi")
    fun `the whole privacy policy`() = Pictures.save(privacy(), "privacy-light")

    @Test
    @Config(qualifiers = "+night")
    fun `the privacy policy in the dark`() = Pictures.save(privacy(), "privacy-dark")

    @Test
    fun `the privacy policy with large text`() {
        RuntimeEnvironment.setFontScale(2f)
        Pictures.save(privacy(), "privacy-large")
    }

    @Test
    fun `a tap on the address starts a mail to the team`() {
        val screen = privacy()
        screen.findViewById<View>(R.id.privacy_mail).performClick()
        val mail = shadowOf(screen).nextStartedActivity
        assertEquals(Intent.ACTION_SENDTO, mail.action)
        assertEquals("mailto", mail.data?.scheme)
        assertEquals(screen.getString(R.string.privacy_contact_address), mail.data?.schemeSpecificPart)
    }

    @Test
    fun `without a mail app it says so`() {
        val screen = privacy()
        shadowOf(screen.application).checkActivities(true)
        screen.findViewById<View>(R.id.privacy_mail).performClick()
        waitForLine(screen.window.decorView, NO_APP)
    }

    /** What stands in square brackets is still to be filled in, and must not reach anybody's phone. */
    @Test
    fun `nothing in the texts is still to be filled in`() {
        val left = File("src/main/res/values").listFiles { file -> file.name.startsWith("strings") }.orEmpty()
            .flatMap { file -> Regex(">([^<]*\\[[^<]*)<").findAll(file.readText()).map { it.groupValues[1] } }
        assertEquals(emptyList<String>(), left)
    }

    @Test
    fun `the licences`() {
        val screen = licences()
        val text = screen.findViewById<TextView>(R.id.licences_ofl).text
        assertTrue(text.startsWith("Copyright 2022 The Instrument Sans Project Authors"))
        assertTrue(text.trim().endsWith("OTHER DEALINGS IN THE FONT SOFTWARE."))
        Pictures.save(screen, "licences-light")
    }

    @Test
    @Config(qualifiers = "+night")
    fun `the licences in the dark`() = Pictures.save(licences(), "licences-dark")

    @Test
    fun `the licences with large text`() {
        RuntimeEnvironment.setFontScale(2f)
        Pictures.save(licences(), "licences-large")
    }

    @Test
    fun `a tap opens the page of a library`() {
        val screen = licences()
        screen.findViewById<View>(R.id.licences_font).performClick()
        assertEquals(
            "https://github.com/Instrument/instrument-sans", shadowOf(screen).nextStartedActivity.dataString,
        )
    }

    @Test
    fun `without a browser it says so`() {
        val screen = licences()
        shadowOf(screen.application).checkActivities(true)
        screen.findViewById<View>(R.id.licences_font).performClick()
        waitForLine(screen.window.decorView, NO_APP)
        Pictures.save(screen, "licences-no-browser-light")
    }
}
