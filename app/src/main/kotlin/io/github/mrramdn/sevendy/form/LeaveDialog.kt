package io.github.mrramdn.sevendy.form

import android.app.Dialog
import android.os.Bundle
import androidx.core.os.bundleOf
import androidx.fragment.app.DialogFragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.github.mrramdn.sevendy.R

private const val IS_TO_AGENDA = "is_to_agenda"

/** "Buang isian ini?" A fragment, so that the question is still there after the phone was turned. */
class LeaveDialog : DialogFragment() {

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog = MaterialAlertDialogBuilder(requireContext())
        .setTitle(R.string.form_leave_title)
        .setNegativeButton(R.string.form_leave_stay, null)
        .setPositiveButton(R.string.form_leave_discard) { _, _ ->
            (requireActivity() as FormActivity).leave(requireArguments().getBoolean(IS_TO_AGENDA))
        }
        .create()

    companion object {
        const val TAG = "leave"

        fun of(isToAgenda: Boolean) = LeaveDialog().apply { arguments = bundleOf(IS_TO_AGENDA to isToAgenda) }
    }
}
