package io.github.mrramdn.sevendy.settings

import android.app.Dialog
import android.content.Intent
import android.os.Bundle
import androidx.core.net.toUri
import androidx.core.os.bundleOf
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.activityViewModels
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.Wording

private const val FILE = "file"
private const val CLASSES = "classes"
private const val EVENTS = "events"
private const val NOTES = "notes"

/** What happens with a message, before the user allows that it is read. */
class ConsentDialog : DialogFragment() {

    private val model: SettingsViewModel by activityViewModels()

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog =
        MaterialAlertDialogBuilder(requireContext(), R.style.ThemeOverlay_Settings_Dialog)
            .setTitle(R.string.consent_title)
            .setMessage(R.string.settings_consent_text)
            .setPositiveButton(R.string.settings_allow) { _, _ -> model.allowReading() }
            .setNegativeButton(R.string.close, null)
            .setNeutralButton(R.string.settings_privacy) { _, _ ->
                startActivity(Intent(requireContext(), PrivacyActivity::class.java))
            }
            .create()
}

/** What is in a backup, before it takes the place of everything there is. */
class RestoreDialog : DialogFragment() {

    private val model: SettingsViewModel by activityViewModels()

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val file = checkNotNull(requireArguments().getString(FILE)).toUri()
        return MaterialAlertDialogBuilder(requireContext(), R.style.ThemeOverlay_Settings_Dialog)
            .setTitle(R.string.settings_restore_title)
            .setMessage(words())
            .setPositiveButton(R.string.settings_restore_now) { _, _ -> model.restore(file) }
            .setNegativeButton(R.string.close, null)
            .create()
    }

    private fun words(): String {
        val parts = listOf(
            R.string.settings_restore_classes to CLASSES,
            R.string.settings_restore_events to EVENTS,
            R.string.settings_restore_notes to NOTES,
        ).map { (words, part) -> words to requireArguments().getInt(part) }.filter { (_, count) -> count > 0 }
        if (parts.isEmpty()) return getString(R.string.settings_restore_nothing)
        return getString(R.string.settings_restore_text, Wording.list(parts.map { (words, n) -> getString(words, n) }))
    }

    companion object {
        fun of(backup: Opened) = RestoreDialog().apply {
            arguments = bundleOf(
                FILE to backup.file.toString(), CLASSES to backup.classes, EVENTS to backup.events,
                NOTES to backup.notes,
            )
        }
    }
}

/** The last chance to keep something, before everything is deleted. */
class ForgetDialog : DialogFragment() {

    private val model: SettingsViewModel by activityViewModels()

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog =
        MaterialAlertDialogBuilder(requireContext(), R.style.ThemeOverlay_Settings_Dialog_Danger)
            .setTitle(R.string.settings_forget_title)
            .setMessage(R.string.settings_forget_text)
            .setPositiveButton(R.string.settings_forget_now) { _, _ -> model.forgetEverything() }
            .setNegativeButton(R.string.close, null)
            .setNeutralButton(R.string.settings_backup_first) { _, _ ->
                (requireActivity() as SettingsActivity).pickPlaceForBackup()
            }
            .create()
}
