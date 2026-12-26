package io.github.mrramdn.sevendy.timetable

import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.fragment.app.activityViewModels
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.Break
import io.github.mrramdn.sevendy.ui.BottomSheet
import io.github.mrramdn.sevendy.ui.whileSeen
import java.time.LocalDate

/**
 * "Libur dan minggu ujian": the days on which no weekly class is held. It closes after each change, because "Urungkan"
 * comes at the bottom of the screen below it.
 */
class BreaksSheet : BottomSheet(R.layout.timetable_breaks_sheet) {

    private val model: TimetableViewModel by activityViewModels()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        view.findViewById<View>(R.id.breaks_close).setOnClickListener { dismiss() }
        view.findViewById<View>(R.id.breaks_add).setOnClickListener {
            dismiss()
            (requireActivity() as TimetableActivity).pickBreak()
        }
        val list = view.findViewById<ViewGroup>(R.id.breaks_list)
        viewLifecycleOwner.whileSeen(model.shown) { shown ->
            val breaks = shown.timetable.breaks
            view.findViewById<View>(R.id.breaks_none).isVisible = breaks.isEmpty()
            list.removeAllViews()
            for (each in breaks) list.addView(row(list, each, shown.today))
        }
    }

    private fun row(list: ViewGroup, each: Break, today: LocalDate): View {
        val row = layoutInflater.inflate(R.layout.timetable_break, list, false)
        val words = each.words(today)
        row.findViewById<TextView>(R.id.break_days).text = words
        val delete = row.findViewById<View>(R.id.break_delete)
        delete.contentDescription = getString(R.string.timetable_delete_named, words)
        delete.setOnClickListener {
            model.deleteBreak(each)
            dismiss()
        }
        return row
    }

    companion object {
        const val TAG = "breaks"
    }
}
