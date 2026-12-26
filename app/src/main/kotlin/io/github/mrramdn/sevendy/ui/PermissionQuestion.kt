package io.github.mrramdn.sevendy.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.activity.result.ActivityResultCaller
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.core.app.ActivityCompat
import androidx.core.net.toUri

enum class PermissionAnswer {
    ALLOWED,
    REFUSED,

    /** Android did not show the question any more. Only the settings of the phone can still change it. */
    NOT_ASKED,
}

/**
 * Asks for one [permission]. Make it together with the activity or fragment it belongs to. [screen] is a function,
 * because a fragment has no activity yet at that moment.
 */
class PermissionQuestion(
    caller: ActivityResultCaller,
    private val screen: () -> Activity,
    private val permission: String,
    private val onAnswer: (PermissionAnswer) -> Unit,
) {
    private var isAsking = false

    /** True to begin with: when the phone was turned under the question, it was shown, so it can have been refused. */
    private var couldExplain = true

    private val question = caller.registerForActivityResult(RequestPermission()) { isAllowed ->
        isAsking = false
        onAnswer(answerOf(isAllowed, couldExplain, canExplain()))
    }

    fun ask() {
        // Android answers a second question at once with no, and that would look like NOT_ASKED.
        if (isAsking) return
        isAsking = true
        couldExplain = canExplain()
        question.launch(permission)
    }

    private fun canExplain(): Boolean = ActivityCompat.shouldShowRequestPermissionRationale(screen(), permission)

    companion object {
        /** The page of Sevendy in the settings of the phone, with all its permissions. */
        fun settings(context: Context) =
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri())
    }
}

/**
 * Android wants an explanation from the first refusal until the last one. So when it wanted none before the question
 * and none after it, nobody can have refused just now.
 */
internal fun answerOf(isAllowed: Boolean, couldExplain: Boolean, canExplain: Boolean): PermissionAnswer = when {
    isAllowed -> PermissionAnswer.ALLOWED
    couldExplain || canExplain -> PermissionAnswer.REFUSED
    else -> PermissionAnswer.NOT_ASKED
}
