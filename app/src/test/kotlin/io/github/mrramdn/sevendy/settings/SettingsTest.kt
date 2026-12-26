package io.github.mrramdn.sevendy.settings

import android.app.Dialog
import android.app.NotificationManager
import android.content.Intent
import android.net.Uri
import android.os.Looper
import android.view.View
import android.widget.TextView
import androidx.annotation.IdRes
import androidx.appcompat.app.AlertDialog
import androidx.core.widget.NestedScrollView
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.Sample
import io.github.mrramdn.sevendy.SevendyApp
import io.github.mrramdn.sevendy.core.Agenda
import io.github.mrramdn.sevendy.data.Campus
import io.github.mrramdn.sevendy.ui.OptionRow
import io.github.mrramdn.sevendy.waitUntil
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowAlarmManager
import org.robolectric.shadows.ShadowDialog

/** The settings on a phone with an app of its own, and the hands that use them. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "in-rID-w390dp-h848dp-xhdpi")
abstract class SettingsTest {

    protected val app = RuntimeEnvironment.getApplication() as SevendyApp
    protected val notifications = app.getSystemService(NotificationManager::class.java)
    protected val file = Uri.parse("content://files/sevendy-2027-01-04.json")

    @Before
    fun setUp() {
        forgetOldApp()
        app.now = { Sample.now }
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
    }

    protected fun open(): SettingsActivity {
        val screen = Robolectric.buildActivity(SettingsActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        return screen
    }

    protected fun SettingsActivity.tap(@IdRes id: Int) {
        findViewById<View>(id).performClick()
    }

    protected fun SettingsActivity.row(@IdRes id: Int): OptionRow = findViewById(id)

    protected fun OptionRow.note(): String = findViewById<TextView>(R.id.option_note).text.toString()

    protected fun SettingsActivity.waitFor(words: String) = waitUntil("it says: $words") {
        findViewById<TextView>(com.google.android.material.R.id.snackbar_text)?.text == words
    }

    protected fun dialog(): AlertDialog = ShadowDialog.getLatestDialog() as AlertDialog

    protected fun Dialog.message(): String = findViewById<TextView>(android.R.id.message).text.toString()

    protected fun tapOnDialog(button: Int) = dialog().getButton(button).performClick()

    /** Gives back what the system's file picker would give. */
    protected fun SettingsActivity.pick() {
        val question = shadowOf(this).nextStartedActivityForResult
        shadowOf(this).receiveResult(question.intent, android.app.Activity.RESULT_OK, Intent().setData(file))
    }

    protected fun fileContains(json: String) =
        shadowOf(app.contentResolver).registerInputStreamSupplier(file) { json.byteInputStream() }

    protected fun agenda(): Agenda = runBlocking { app.store.agenda() }

    protected fun giveEverything() {
        app.consent.give(LocalDate.of(2027, 1, 4))
        app.choices.campus = Campus("Binus Anggrek", -6.2018, 106.7816)
        shadowOf(app).grantPermissions(
            android.Manifest.permission.ACCESS_COARSE_LOCATION, android.Manifest.permission.ACCESS_BACKGROUND_LOCATION,
        )
    }

    protected fun SettingsActivity.scrollDown() {
        val list = (findViewById<View>(R.id.settings_bottom).parent as android.view.ViewGroup).getChildAt(1)
        (list as NestedScrollView).fullScroll(View.FOCUS_DOWN)
        shadowOf(Looper.getMainLooper()).idle()
    }
}
