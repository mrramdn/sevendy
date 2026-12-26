package io.github.mrramdn.sevendy.settings

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.activity.viewModels
import androidx.annotation.IdRes
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.fragment.app.DialogFragment
import com.google.android.material.button.MaterialButton
import io.github.mrramdn.sevendy.BuildConfig
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.campus.CampusSheet
import io.github.mrramdn.sevendy.core.Wording
import io.github.mrramdn.sevendy.data.BackupFile
import io.github.mrramdn.sevendy.remind.ReminderStatus
import io.github.mrramdn.sevendy.remind.TurnOnReminders
import io.github.mrramdn.sevendy.remind.stopsApps
import io.github.mrramdn.sevendy.ui.IndonesianActivity
import io.github.mrramdn.sevendy.ui.OptionRow
import io.github.mrramdn.sevendy.ui.PermissionQuestion
import io.github.mrramdn.sevendy.ui.ScreenOpener
import io.github.mrramdn.sevendy.ui.keepClearOfBars
import io.github.mrramdn.sevendy.ui.showWhatIsSaid
import io.github.mrramdn.sevendy.ui.whileSeen

/** "Pengaturan": the reminders, what happens with the data, and what the app is made of. */
class SettingsActivity : IndonesianActivity(R.layout.settings_screen) {

    private val model: SettingsViewModel by viewModels()

    private val screens = ScreenOpener(this, { findViewById(R.id.settings_screen) }, above = R.id.settings_bottom)
    private val reminders = TurnOnReminders(this, { this }, open = { page -> screens.open { startActivity(page) } })
    private val backupPlace = registerForActivityResult(CreateDocument(BackupFile.TYPE)) {
        if (it != null) model.saveBackup(it)
    }
    private val backupFile = registerForActivityResult(OpenDocument()) { if (it != null) model.open(it) }

    private lateinit var classes: OptionRow
    private lateinit var distance: OptionRow
    private lateinit var reading: OptionRow

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        findViewById<View>(R.id.settings_screen).keepClearOfBars(top = true, bottom = true)
        classes = findViewById(R.id.settings_classes)
        distance = findViewById(R.id.settings_distance)
        reading = findViewById(R.id.settings_reading)
        setUpReminders()
        setUpData()
        setUpAbout()

        whileSeen(model.state) { show(it) }
        whileSeen(model.toConfirm) { show(RestoreDialog.of(it)) }
        showWhatIsSaid(model, above = findViewById(R.id.settings_bottom))
        supportFragmentManager.setFragmentResultListener(CampusSheet.CHANGED, this) { _, _ -> model.lookAgain() }
        // Not once more after turning the phone: then the file picker is still open, or was closed already.
        if (savedInstanceState == null && intent.action == ACTION_RESTORE) pickBackup()
    }

    /** Not onStart: the question for a permission only pauses this screen. */
    override fun onResume() {
        super.onResume()
        model.lookAgain()
    }

    private fun setUpReminders() {
        onTap(R.id.settings_trouble_button) { reminders.ask() }
        classes.setOnClickListener { model.remindOfClasses(!classes.isOn) }
        distance.setOnClickListener {
            when (model.state.value.distance) {
                DistanceCheck.OFF, DistanceCheck.NEEDS_PERMISSION -> show(CampusSheet())
                DistanceCheck.LOCATION_OFF -> screens.open {
                    startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                }
                DistanceCheck.NEEDS_CLASSES, DistanceCheck.ON -> model.forgetCampus()
            }
        }
        onTap(R.id.settings_test) { model.showTestReminder() }
        val autostart = findViewById<View>(R.id.settings_autostart)
        autostart.isVisible = stopsApps(Build.MANUFACTURER)
        autostart.setOnClickListener { screens.open { startActivity(PermissionQuestion.settings(this)) } }
        showOnly(R.id.settings_changes)
    }

    private fun setUpData() {
        reading.setOnClickListener { if (reading.isOn) model.stopReading() else show(ConsentDialog()) }
        onTap(R.id.settings_backup) { pickPlaceForBackup() }
        onTap(R.id.settings_restore) { pickBackup() }
        val forget: OptionRow = findViewById(R.id.settings_forget)
        forget.colorName(ContextCompat.getColor(this, R.color.danger))
        forget.setOnClickListener { show(ForgetDialog()) }
    }

    private fun setUpAbout() {
        onTap(R.id.settings_privacy) { screens.open { startActivity(Intent(this, PrivacyActivity::class.java)) } }
        onTap(R.id.settings_licences) { screens.open { startActivity(Intent(this, LicencesActivity::class.java)) } }
        findViewById<OptionRow>(R.id.settings_version).showNote(BuildConfig.VERSION_NAME)
        showOnly(R.id.settings_version)
    }

    private fun onTap(@IdRes id: Int, act: () -> Unit) {
        findViewById<View>(id).setOnClickListener { act() }
    }

    /** This row only tells something. A keyboard skips it, and a screen reader still says both lines at once. */
    private fun showOnly(@IdRes id: Int) {
        val row = findViewById<View>(id)
        row.isFocusable = false
        ViewCompat.setScreenReaderFocusable(row, true)
    }

    private fun show(dialog: DialogFragment) {
        val name = dialog.javaClass.name
        // Two quick taps open it once.
        if (supportFragmentManager.findFragmentByTag(name) == null) dialog.showNow(supportFragmentManager, name)
    }

    private fun show(state: SettingsState) {
        showTrouble(state.trouble)
        classes.isOn = state.remindsOfClasses
        distance.isOn = state.campus != null
        distance.showNote(
            when (state.distance) {
                DistanceCheck.OFF -> getString(R.string.settings_distance_note)
                DistanceCheck.NEEDS_CLASSES -> getString(R.string.settings_distance_needs_classes)
                DistanceCheck.NEEDS_PERMISSION -> getString(R.string.settings_distance_needs_permission)
                DistanceCheck.LOCATION_OFF -> getString(R.string.settings_distance_location_off)
                DistanceCheck.ON -> getString(R.string.settings_distance_on, state.campus?.name)
            },
        )
        val day = state.consentGivenOn
        reading.isOn = day != null
        reading.showNote(
            if (day == null) {
                getString(R.string.settings_reading_off)
            } else {
                getString(R.string.settings_reading_on, Wording.fullDate(day))
            },
        )
    }

    private fun showTrouble(trouble: ReminderStatus?) {
        findViewById<View>(R.id.settings_trouble).isVisible = trouble != null
        val (title, text, button) = when (trouble) {
            ReminderStatus.NOTIFICATIONS_OFF -> Triple(
                R.string.settings_off_title, R.string.settings_off_text, R.string.settings_off_button,
            )
            ReminderStatus.CHANNEL_OFF -> Triple(
                R.string.settings_channel_title, R.string.settings_channel_text, R.string.settings_open_phone,
            )
            ReminderStatus.INEXACT -> Triple(
                R.string.settings_inexact_title, R.string.settings_inexact_text, R.string.settings_open_phone,
            )
            null -> return
        }
        findViewById<TextView>(R.id.settings_trouble_title).setText(title)
        findViewById<TextView>(R.id.settings_trouble_text).setText(text)
        findViewById<MaterialButton>(R.id.settings_trouble_button).setText(button)
    }

    fun pickPlaceForBackup() = screens.open { backupPlace.launch(BackupFile.name(model.today())) }

    /** Not only JSON: some apps that keep files, such as chats, no longer know what kind of file it was. */
    private fun pickBackup() = screens.open { backupFile.launch(arrayOf("*/*")) }

    companion object {
        private const val ACTION_RESTORE = "io.github.mrramdn.sevendy.RESTORE"

        fun intent(context: Context) = Intent(context, SettingsActivity::class.java)

        /** Begins with the choice of a backup to put back. */
        fun restore(context: Context) = intent(context).setAction(ACTION_RESTORE)
    }
}
