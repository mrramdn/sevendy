package io.github.mrramdn.sevendy.campus

import android.Manifest.permission.ACCESS_BACKGROUND_LOCATION
import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.content.pm.PackageManager
import android.location.Address
import android.location.Location
import android.location.LocationManager
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.TextView
import androidx.annotation.IdRes
import androidx.core.view.isVisible
import com.google.android.material.textfield.TextInputLayout
import io.github.mrramdn.sevendy.NO_APP
import io.github.mrramdn.sevendy.Pictures
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.Sample
import io.github.mrramdn.sevendy.SevendyApp
import io.github.mrramdn.sevendy.data.Campus
import io.github.mrramdn.sevendy.settings.SettingsActivity
import io.github.mrramdn.sevendy.settings.forgetOldApp
import io.github.mrramdn.sevendy.ui.OptionRow
import io.github.mrramdn.sevendy.waitForLine
import io.github.mrramdn.sevendy.waitUntil
import java.time.Duration
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowAlarmManager
import org.robolectric.shadows.ShadowSystemClock

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "in-rID-w390dp-h848dp-xhdpi", shadows = [FakeGeocoder::class])
class CampusSheetTest {

    private val app = RuntimeEnvironment.getApplication() as SevendyApp

    private val anggrek = address("Binus University Anggrek", "Jl. Kebon Jeruk Raya No.27, Jakarta Barat", -6.2018)
    private val syahdan = address("Binus University Syahdan", "Jl. K. H. Syahdan No.9, Jakarta Barat", -6.2002)
    private val alamSutera = address("Binus University Alam Sutera", "Jl. Jalur Sutera Barat Kav. 21, Tangerang", -6.22)

    private fun address(name: String, street: String, latitude: Double) = Address(Locale.ROOT).apply {
        featureName = name
        setAddressLine(0, "$name, $street")
        this.latitude = latitude
        longitude = 106.78
    }

    @Before
    fun setUp() {
        forgetOldApp()
        app.now = { Sample.now }
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        FakeGeocoder.isThere = true
        FakeGeocoder.found = listOf(anggrek, syahdan, alamSutera)
    }

    private lateinit var screen: SettingsActivity

    /** Taps the switch in the settings, and gives the sheet that comes from that. */
    private fun open(): View {
        screen = Robolectric.buildActivity(SettingsActivity::class.java).setup().get()
        screen.findViewById<View>(R.id.settings_distance).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        return sheet().requireView()
    }

    private fun sheet(): CampusSheet =
        screen.supportFragmentManager.fragments.filterIsInstance<CampusSheet>().single()

    private fun isSheetGone(): Boolean =
        screen.supportFragmentManager.fragments.filterIsInstance<CampusSheet>().isEmpty()

    private fun View.tap(@IdRes id: Int) {
        findViewById<View>(id).performClick()
    }

    private fun View.words(@IdRes id: Int): String = findViewById<TextView>(id).text.toString()

    private fun View.search(name: String) {
        findViewById<TextView>(R.id.campus_words).text = name
        findViewById<TextView>(R.id.campus_words).onEditorAction(EditorInfo.IME_ACTION_SEARCH)
    }

    private fun View.places(): List<View> {
        val list = findViewById<ViewGroup>(R.id.campus_places)
        return List(list.childCount) { list.getChildAt(it) }
    }

    private fun View.waitForPlaces() = waitUntil("there are results") { places().isNotEmpty() }

    private fun isOn(): Boolean = screen.findViewById<OptionRow>(R.id.settings_distance).isOn

    @Test
    fun `it begins with the question where the campus is`() {
        open()
        Pictures.save(screen, "campus-find-light")
        assertFalse(isOn())
    }

    @Test
    @Config(qualifiers = "+night")
    fun `the question in the dark`() {
        open()
        Pictures.save(screen, "campus-find-dark")
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-xhdpi")
    fun `the question on a small phone`() {
        open()
        Pictures.save(screen, "campus-find-small")
    }

    @Test
    @Config(qualifiers = "in-rID-w848dp-h390dp-land-xhdpi")
    fun `the question on a phone on its side`() {
        open()
        Pictures.save(screen, "campus-find-land")
    }

    @Test
    fun `the field has a name, also with something in it`() {
        val sheet = open()
        val field: TextInputLayout = sheet.findViewById(R.id.campus_field)
        assertEquals("Nama kampus atau alamat", field.hint)
        sheet.findViewById<TextView>(R.id.campus_words).text = "Binus"
        assertEquals("Nama kampus atau alamat", field.hint)
        sheet.tap(R.id.campus_search)
        sheet.waitForPlaces()
    }

    @Test
    fun `the campus that is chosen from the results is saved`() {
        val sheet = open()
        sheet.search("binus")
        sheet.waitForPlaces()
        assertFalse(sheet.findViewById<View>(R.id.campus_use).isEnabled)

        sheet.places()[0].performClick()
        waitUntil("it can be used") { sheet.findViewById<View>(R.id.campus_use).isEnabled }
        assertTrue(sheet.places()[0].isSelected)
        Pictures.save(screen, "campus-results-light")

        sheet.tap(R.id.campus_use)
        assertEquals(Campus("Binus University Anggrek", -6.2018, 106.78), app.choices.campus)
        assertEquals("Izinkan lokasi", sheet.words(R.id.campus_allow_button))
        waitUntil("the switch is on") { isOn() }
    }

    @Test
    @Config(qualifiers = "+night")
    fun `the results in the dark`() {
        val sheet = open()
        sheet.search("binus")
        sheet.waitForPlaces()
        sheet.places()[1].performClick()
        Pictures.save(screen, "campus-results-dark")
    }

    @Test
    fun `the results with large text`() {
        RuntimeEnvironment.setFontScale(2f)
        val sheet = open()
        Pictures.save(screen, "campus-find-large")
        sheet.search("binus")
        sheet.waitForPlaces()
        sheet.places()[0].performClick()
        Pictures.save(screen, "campus-results-large")
    }

    @Test
    fun `nothing that has this name`() {
        FakeGeocoder.found = emptyList()
        val sheet = open()
        sheet.search("bnus")
        waitUntil("it says so") { sheet.findViewById<View>(R.id.campus_problem).isVisible }
        assertEquals(
            "Tidak ketemu. Coba tulis nama lengkapnya, atau tambahkan kotanya.", sheet.words(R.id.campus_problem),
        )
        Pictures.save(screen, "campus-not-found-light")
    }

    @Test
    fun `a phone that cannot search says so`() {
        FakeGeocoder.isThere = false
        val sheet = open()
        sheet.search("binus")
        waitUntil("it says so") { sheet.words(R.id.campus_problem).startsWith("Ponsel ini tidak bisa mencari") }
    }

    @Test
    fun `without internet it says so`() {
        FakeGeocoder.found = null
        val sheet = open()
        sheet.search("binus")
        waitUntil("it says so") { sheet.words(R.id.campus_problem).startsWith("Pencarian alamat tidak menjawab") }
    }

    @Test
    fun `the place where the phone is now`() {
        shadowOf(app).grantPermissions(ACCESS_COARSE_LOCATION, ACCESS_BACKGROUND_LOCATION)
        FakeGeocoder.isThere = false
        val locations = app.getSystemService(LocationManager::class.java)
        shadowOf(locations).setProviderEnabled(LocationManager.NETWORK_PROVIDER, true)
        val sheet = open()

        sheet.tap(R.id.campus_here)
        waitUntil("it is looking") { sheet.findViewById<View>(R.id.campus_looking).isVisible }
        Pictures.save(screen, "campus-looking-light")
        val here = Location(LocationManager.NETWORK_PROVIDER).apply {
            latitude = -6.2
            longitude = 106.8
            time = System.currentTimeMillis()
            elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
        }
        shadowOf(locations).simulateLocation(here)
        sheet.waitForPlaces()
        assertEquals("Lokasi pilihanmu", sheet.places().single().words(R.id.campus_place_name))

        sheet.tap(R.id.campus_use)
        assertEquals(Campus("Lokasi pilihanmu", -6.2, 106.8), app.choices.campus)
        // Everything is allowed already, so there is nothing more to ask.
        waitUntil("the sheet is gone") { isSheetGone() }
    }

    @Test
    fun `a second time within ten minutes it is there at once, and later the phone looks again`() {
        shadowOf(app).grantPermissions(ACCESS_COARSE_LOCATION)
        FakeGeocoder.isThere = false
        val locations = app.getSystemService(LocationManager::class.java)
        shadowOf(locations).setProviderEnabled(LocationManager.NETWORK_PROVIDER, true)
        val before = Location(LocationManager.NETWORK_PROVIDER).apply {
            elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
        }
        shadowOf(locations).setLastKnownLocation(LocationManager.NETWORK_PROVIDER, before)
        ShadowSystemClock.advanceBy(Duration.ofMinutes(9))
        val sheet = open()
        sheet.tap(R.id.campus_here)
        sheet.waitForPlaces()

        ShadowSystemClock.advanceBy(Duration.ofMinutes(2))
        sheet.tap(R.id.campus_here)
        waitUntil("it is looking") { sheet.findViewById<View>(R.id.campus_looking).isVisible }
    }

    private fun openAtPermission(): View {
        app.choices.campus = Campus("Binus Anggrek", -6.2, 106.8)
        shadowOf(app).grantPermissions(ACCESS_COARSE_LOCATION)
        return open()
    }

    @Test
    fun `then the permission for all the time`() {
        val sheet = openAtPermission()
        Pictures.save(screen, "campus-allow-light")
        sheet.tap(R.id.campus_allow_button)
        val asked = shadowOf(screen).lastRequestedPermission
        assertEquals(listOf(ACCESS_BACKGROUND_LOCATION), asked.requestedPermissions.toList())
    }

    @Test
    fun `without the page of the phone settings it says so, and the button asks again`() {
        val sheet = openAtPermission()
        sheet.tap(R.id.campus_allow_button)
        val asked = shadowOf(screen).lastRequestedPermission
        shadowOf(app).checkActivities(true)
        // Android did not show the question.
        screen.onRequestPermissionsResult(
            asked.requestCode, asked.requestedPermissions, intArrayOf(PackageManager.PERMISSION_DENIED),
        )
        waitForLine(sheet, NO_APP)
        Pictures.save(screen, "campus-no-page-light")
        assertFalse(isSheetGone())

        shadowOf(app).checkActivities(false)
        sheet.tap(R.id.campus_allow_button)
        assertNotSame(asked, shadowOf(screen).lastRequestedPermission)
    }

    @Test
    @Config(sdk = [29])
    fun `Android 10 has it in the question itself`() {
        val sheet = openAtPermission()
        assertEquals(
            "Pilih “Izinkan sepanjang waktu” di pertanyaan berikutnya.", sheet.words(R.id.campus_allow_how),
        )
        assertEquals("Izinkan lokasi", sheet.words(R.id.campus_allow_button))
    }

    @Test
    @Config(sdk = [28])
    fun `Android 9 needs no other permission`() {
        app.choices.campus = Campus("Binus Anggrek", -6.2, 106.8)
        shadowOf(app).grantPermissions(ACCESS_COARSE_LOCATION)
        screen = Robolectric.buildActivity(SettingsActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        val note = screen.findViewById<OptionRow>(R.id.settings_distance).words(R.id.option_note)
        assertTrue(note, note.endsWith("(Binus Anggrek)"))
    }

    @Test
    fun `the permission with large text`() {
        RuntimeEnvironment.setFontScale(2f)
        openAtPermission()
        Pictures.save(screen, "campus-allow-large")
    }

    @Test
    @Config(qualifiers = "+night")
    fun `the permission in the dark`() {
        openAtPermission()
        Pictures.save(screen, "campus-allow-dark")
    }

    @Test
    fun `without the permission it can stay on or go off`() {
        val sheet = openAtPermission()
        sheet.tap(R.id.campus_later)
        waitUntil("the sheet is gone") { isSheetGone() }
        assertTrue(isOn())
        val note = screen.findViewById<OptionRow>(R.id.settings_distance).words(R.id.option_note)
        assertEquals("Belum bisa dicek saat aplikasi tertutup. Ketuk untuk mengizinkan.", note)

        screen.findViewById<View>(R.id.settings_distance).performClick()
        sheet().requireView().tap(R.id.campus_off)
        waitUntil("the switch is off") { !isOn() }
        assertNull(app.choices.campus)
    }

    @Test
    fun `the results are still there after the phone was turned`() {
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        screen = controller.get()
        screen.findViewById<View>(R.id.settings_distance).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        sheet().requireView().search("binus")
        sheet().requireView().waitForPlaces()
        sheet().requireView().places()[1].performClick()

        screen = controller.recreate().get()
        val turned = sheet().requireView()
        waitUntil("the choice is there") { turned.places().size == 3 && turned.places()[1].isSelected }
        assertEquals("binus", turned.words(R.id.campus_words))
    }

    @Test
    fun `the field while somebody types in it`() {
        val sheet = open()
        sheet.findViewById<View>(R.id.campus_words).requestFocus()
        sheet.findViewById<TextView>(R.id.campus_words).text = "Binus Anggrek"
        Pictures.save(screen, "campus-typing-light")
    }

    @Test
    fun `the field with large text and a long address`() {
        RuntimeEnvironment.setFontScale(2f)
        val sheet = open()
        sheet.findViewById<View>(R.id.campus_words).requestFocus()
        sheet.findViewById<TextView>(R.id.campus_words).text = "Universitas Bina Nusantara, Kebon Jeruk"
        Pictures.save(screen, "campus-typing-large")
    }

    @Test
    fun `without the location it says so, and it goes on once that is allowed`() {
        val locations = app.getSystemService(LocationManager::class.java)
        shadowOf(locations).setProviderEnabled(LocationManager.NETWORK_PROVIDER, true)
        val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        screen = controller.get()
        screen.findViewById<View>(R.id.settings_distance).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        val sheet = sheet().requireView()

        sheet.tap(R.id.campus_here)
        val asked = shadowOf(screen).lastRequestedPermission
        screen.onRequestPermissionsResult(
            asked.requestCode, asked.requestedPermissions, intArrayOf(PackageManager.PERMISSION_DENIED),
        )
        waitUntil("it says so") { sheet.words(R.id.campus_problem).startsWith("Lokasi belum diizinkan") }
        // Android did not show the question, so the user can only allow it there.
        assertEquals(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS, shadowOf(screen).nextStartedActivity.action,
        )

        controller.pause()
        shadowOf(app).grantPermissions(ACCESS_COARSE_LOCATION)
        controller.resume()
        waitUntil("it is looking") { sheet.findViewById<View>(R.id.campus_looking).isVisible }
        assertFalse(sheet.findViewById<View>(R.id.campus_problem).isVisible)
    }
}
