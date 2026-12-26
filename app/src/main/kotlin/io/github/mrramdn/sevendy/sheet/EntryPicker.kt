package io.github.mrramdn.sevendy.sheet

import android.app.Dialog
import android.os.Bundle
import androidx.core.os.bundleOf
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.setFragmentResult
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.github.mrramdn.sevendy.R

/** "Jadwal yang mana?": every entry that the message can be about. Gives the id of the one that was tapped. */
class EntryPicker : DialogFragment() {

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val given = requireArguments()
        val ids = checkNotNull(given.getLongArray(IDS))
        return MaterialAlertDialogBuilder(requireContext(), R.style.ThemeOverlay_Sevendy_EntryPicker)
            .setTitle(R.string.sheet_which_entry)
            .setItems(given.getStringArray(NAMES)) { _, index ->
                setFragmentResult(RESULT, bundleOf(ITEM to given.getInt(ITEM), PICKED to ids[index]))
            }
            .setNegativeButton(R.string.close, null)
            .create()
    }

    companion object {
        const val RESULT = "entry"
        const val ITEM = "item"
        const val PICKED = "picked"
        private const val IDS = "ids"
        private const val NAMES = "names"

        /** [entries] are the names to show, by id. [item] comes back with what was picked. */
        fun of(item: Int, entries: Map<Long, String>) = EntryPicker().apply {
            arguments = bundleOf(
                ITEM to item, IDS to entries.keys.toLongArray(), NAMES to entries.values.toTypedArray(),
            )
        }
    }
}
