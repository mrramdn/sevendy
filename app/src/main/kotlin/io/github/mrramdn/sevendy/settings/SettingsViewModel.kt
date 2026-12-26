package io.github.mrramdn.sevendy.settings

import android.app.Application
import android.database.SQLException
import android.database.sqlite.SQLiteConstraintException
import android.net.Uri
import androidx.lifecycle.viewModelScope
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.campus.Whereabouts
import io.github.mrramdn.sevendy.campus.changeCampus
import io.github.mrramdn.sevendy.core.Backup
import io.github.mrramdn.sevendy.data.BackupFile
import io.github.mrramdn.sevendy.data.Campus
import io.github.mrramdn.sevendy.data.ReadBackup
import io.github.mrramdn.sevendy.remind.Notifications
import io.github.mrramdn.sevendy.remind.ReminderStatus
import io.github.mrramdn.sevendy.remind.ReminderWork
import io.github.mrramdn.sevendy.ui.AgendaViewModel
import io.github.mrramdn.sevendy.ui.Said
import java.time.LocalDate
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** How everything on the screen stands now. */
data class SettingsState(
    /** What stands in the way of reminders, or null. */
    val trouble: ReminderStatus?,
    val remindsOfClasses: Boolean,
    val campus: Campus?,
    val distance: DistanceCheck,
    val consentGivenOn: LocalDate?,
)

/** How it stands with the reminder that comes earlier while the campus is still far away. */
enum class DistanceCheck {
    OFF,

    /** It is an earlier reminder of a weekly class, so without those there is nothing to do. */
    NEEDS_CLASSES,

    /** The app may not see the location while it is closed. */
    NEEDS_PERMISSION,

    /** Location is switched off for the whole phone. Only the user can switch it on. */
    LOCATION_OFF,
    ON,
}

internal fun distanceCheckOf(
    campus: Campus?,
    remindsOfClasses: Boolean,
    isAllowedInBackground: Boolean,
    isLocationOn: Boolean,
) = when {
    campus == null -> DistanceCheck.OFF
    !remindsOfClasses -> DistanceCheck.NEEDS_CLASSES
    !isAllowedInBackground -> DistanceCheck.NEEDS_PERMISSION
    !isLocationOn -> DistanceCheck.LOCATION_OFF
    else -> DistanceCheck.ON
}

/** A backup that was opened, and that is only put back once the user has seen what is in it. */
data class Opened(val file: Uri, val classes: Int, val events: Int, val notes: Int)

class SettingsViewModel(app: Application) : AgendaViewModel(app) {

    private val current = MutableStateFlow(look())
    val state: StateFlow<SettingsState> = current.asStateFlow()

    private val opened = Channel<Opened>(Channel.BUFFERED)

    /** The backups to ask about. */
    val toConfirm: Flow<Opened> = opened.receiveAsFlow()

    private fun look(): SettingsState {
        val choices = sevendy.choices
        val isAllowed = Whereabouts.isAllowedInBackground(sevendy)
        return SettingsState(
            trouble = ReminderStatus.of(sevendy),
            remindsOfClasses = choices.remindsOfClasses,
            campus = choices.campus,
            distance = distanceCheckOf(
                choices.campus, choices.remindsOfClasses, isAllowed, Whereabouts.isLocationOn(sevendy),
            ),
            consentGivenOn = sevendy.consent.givenOn,
        )
    }

    /** The user can come back from the settings of the phone, where nobody tells the app what changed. */
    fun lookAgain() {
        current.value = look()
    }

    fun remindOfClasses(isOn: Boolean) {
        sevendy.choices.remindsOfClasses = isOn
        // Not in viewModelScope: the alarm has to be right, also when the screen is closed at once.
        sevendy.scope.launch { ReminderWork.refresh(sevendy) }
        lookAgain()
    }

    fun forgetCampus() {
        sevendy.changeCampus(null)
        lookAgain()
    }

    fun showTestReminder() {
        val answer = when {
            !Notifications.areOn(sevendy) -> R.string.settings_test_off
            !Notifications.isOn(sevendy, Notifications.SAME_DAY_CHANNEL) -> R.string.settings_test_channel_off
            else -> {
                Notifications.showTest(sevendy)
                R.string.settings_test_shown
            }
        }
        say(Said(answer))
    }

    fun allowReading() {
        sevendy.consent.give(today())
        lookAgain()
    }

    fun stopReading() {
        sevendy.withdrawConsent()
        lookAgain()
    }

    fun today(): LocalDate = sevendy.now().toLocalDate()

    fun saveBackup(file: Uri) = finish {
        val isWritten = BackupFile.write(sevendy, file, sevendy.store.backup())
        say(Said(if (isWritten) R.string.settings_backup_saved else R.string.settings_backup_failed))
    }

    /** Asks before anything is replaced, or says what is wrong with the [file]. */
    fun open(file: Uri) = finish {
        val backup = read(file) ?: return@finish
        // A class that changed halfway the term is there twice.
        val classes = backup.timetable.classes.distinctBy { it.id }.size
        opened.send(Opened(file, classes, backup.events.size, backup.notes.size))
    }

    /** Reads the [file] once more: it can be long ago that it was opened, and the app may have been stopped since. */
    fun restore(file: Uri) = finish {
        val backup = read(file) ?: return@finish
        try {
            say(Said(R.string.settings_restored, undo = sevendy.store.restore(backup)))
        } catch (e: SQLiteConstraintException) {
            // Somebody changed the file: two entries with the same number, for example. Nothing was replaced.
            say(Said(R.string.settings_no_backup))
        } catch (e: SQLException) {
            say(Said(R.string.settings_no_room))
        }
    }

    private suspend fun read(file: Uri): Backup? {
        val problem = when (val read = BackupFile.read(sevendy, file)) {
            is ReadBackup.Found -> return read.backup
            ReadBackup.Failed.CANNOT_OPEN -> R.string.settings_cannot_open
            ReadBackup.Failed.NO_BACKUP -> R.string.settings_no_backup
            ReadBackup.Failed.FROM_NEWER_APP -> R.string.settings_newer_backup
        }
        say(Said(problem))
        return null
    }

    fun forgetEverything() = finish {
        try {
            sevendy.forgetEverything()
            lookAgain()
            say(Said(R.string.settings_forgotten))
        } catch (e: SQLException) {
            say(Said(R.string.settings_not_forgotten))
        }
    }

    /** What was begun is finished, also when the screen is closed right after the tap. */
    private fun finish(work: suspend () -> Unit) {
        viewModelScope.launch { withContext(NonCancellable) { work() } }
    }
}
