package io.github.mrramdn.sevendy.note

import android.app.Dialog
import android.content.DialogInterface
import android.os.Bundle
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.activityViewModels
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.github.mrramdn.sevendy.R

/** "Buang yang belum tersimpan?", for whoever goes back on a phone without free space. */
class LeaveNoteDialog : DialogFragment() {

    private val model: NoteViewModel by activityViewModels()

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog = MaterialAlertDialogBuilder(requireContext())
        .setTitle(R.string.note_leave_title)
        .setMessage(R.string.note_leave_text)
        .setNegativeButton(R.string.note_leave_stay) { _, _ -> model.stay() }
        .setPositiveButton(R.string.note_leave_discard) { _, _ -> model.discard() }
        .create()

    override fun onCancel(dialog: DialogInterface) = model.stay()

    companion object {
        const val TAG = "leave"
    }
}
