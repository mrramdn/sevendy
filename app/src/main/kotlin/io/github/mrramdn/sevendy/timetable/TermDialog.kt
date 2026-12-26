package io.github.mrramdn.sevendy.timetable

import android.app.Dialog
import android.os.Bundle
import androidx.core.os.bundleOf
import androidx.fragment.app.DialogFragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.Wording

private const val IS_OVER = "is_over"
private const val CLASSES = "classes"

/**
 * What to change about a term that has gone on for some weeks. The days are picked one at a time: a calendar for both
 * forgets the first day with the first tap, and with that day everything that was missed in the weeks before.
 *
 * When the term is over, the lectures can still go on, because its last day was often a guess of the app. Most students
 * have other classes in a new term, but not all of them.
 */
class TermDialog : DialogFragment() {

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val screen = requireActivity() as TimetableActivity
        val isOver = requireArguments().getBoolean(IS_OVER)
        val classes = requireArguments().getInt(CLASSES)
        val ways: List<Pair<String, () -> Unit>> = if (isOver) {
            val again = resources.getQuantityString(R.plurals.timetable_again, classes, Wording.number(classes))
            listOf(getString(R.string.timetable_longer) to screen::pickLastDay, again to screen::pickNextTerm)
        } else {
            listOf(
                getString(R.string.timetable_first_day) to screen::pickFirstDay,
                getString(R.string.timetable_last_day) to screen::pickLastDay,
            )
        }
        return MaterialAlertDialogBuilder(requireContext())
            .setTitle(if (isOver) R.string.timetable_over_title else R.string.timetable_term)
            .setItems(ways.map { it.first }.toTypedArray()) { _, way -> ways[way].second() }
            .setNegativeButton(R.string.close, null)
            .create()
    }

    companion object {
        const val TAG = "term_question"

        /** For a term with so many [classes]. */
        fun of(isOver: Boolean, classes: Int) =
            TermDialog().apply { arguments = bundleOf(IS_OVER to isOver, CLASSES to classes) }
    }
}
