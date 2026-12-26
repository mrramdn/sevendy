package io.github.mrramdn.sevendy.remind

import android.Manifest.permission.POST_NOTIFICATIONS
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.os.Build
import androidx.activity.result.ActivityResultCaller
import io.github.mrramdn.sevendy.ui.PermissionAnswer
import io.github.mrramdn.sevendy.ui.PermissionQuestion

/**
 * What a button that turns the reminders on does: ask for the permission, or [open] the settings of the phone when that
 * is the only place where it can still be changed. Make it together with the activity or fragment it belongs to.
 */
@SuppressLint("InlinedApi") // Only asked on Android 13, which is the first one with this permission.
class TurnOnReminders(
    caller: ActivityResultCaller,
    private val screen: () -> Activity,
    private val open: (Intent) -> Unit,
    private val onAnswer: () -> Unit = {},
) {
    private val question = PermissionQuestion(caller, screen, POST_NOTIFICATIONS) { answer ->
        if (answer == PermissionAnswer.NOT_ASKED) openSettings()
        onAnswer()
    }

    fun ask() {
        val canAsk = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !Notifications.areOn(screen())
        if (canAsk) question.ask() else openSettings()
    }

    private fun openSettings() {
        ReminderStatus.of(screen())?.let { open(it.settings(screen())) }
    }
}
