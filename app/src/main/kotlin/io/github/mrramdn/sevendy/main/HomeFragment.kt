package io.github.mrramdn.sevendy.main

import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.recyclerview.widget.RecyclerView
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.Look
import io.github.mrramdn.sevendy.core.Wording
import io.github.mrramdn.sevendy.course.CourseBlockView
import io.github.mrramdn.sevendy.course.CourseRow
import io.github.mrramdn.sevendy.remind.TurnOnReminders
import io.github.mrramdn.sevendy.timetable.TimetableActivity
import io.github.mrramdn.sevendy.ui.Corners
import io.github.mrramdn.sevendy.ui.EntryRow
import io.github.mrramdn.sevendy.ui.Heading
import io.github.mrramdn.sevendy.ui.PageAdapter
import io.github.mrramdn.sevendy.ui.PageRow
import io.github.mrramdn.sevendy.ui.Palette
import io.github.mrramdn.sevendy.ui.Sentence
import io.github.mrramdn.sevendy.ui.paintBlock
import io.github.mrramdn.sevendy.ui.showChanging
import io.github.mrramdn.sevendy.ui.submit
import io.github.mrramdn.sevendy.ui.whileSeen
import io.github.mrramdn.sevendy.widget.WidgetActivity
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull

/** "Beranda": what goes on now, what must not be forgotten, and how it stands with the courses. */
class HomeFragment : Fragment(R.layout.page) {

    private val model: MainViewModel by activityViewModels()
    private val screen: MainActivity get() = requireActivity() as MainActivity
    private val reminders = TurnOnReminders(this, ::requireActivity, { screen.open(it) })

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val list = view as RecyclerView
        val page = PageAdapter(::show)
        list.showChanging(page)
        val rows = combine(
            model.agenda.filterNotNull(), model.notes.filterNotNull(), model.now, model.homeState,
        ) { agenda, notes, now, state -> agenda.homeRows(notes, now, state) }
        viewLifecycleOwner.whileSeen(rows) { list.submit(page, it) }
    }

    /** Not onStart: the question for the permission only pauses this screen. */
    override fun onResume() {
        super.onResume()
        model.lookAtPhone()
    }

    private fun show(row: PageRow, view: View) {
        when (row) {
            is RemindersOff -> {
                view.onTap(R.id.reminders_turn_on) { reminders.ask() }
                view.onTap(R.id.reminders_leave_off) { model.leaveRemindersOff() }
            }
            is TermOver -> {
                val lastDay = Wording.date(row.lastDay, row.today)
                view.findViewById<TextView>(R.id.term_title).text = getString(R.string.term_over, lastDay)
                view.onTap(R.id.term_new) { openTimetable() }
            }
            is FirstRow -> {
                (view as FirstBlockView).show(row, onNote = { screen.openNote(it) })
                view.setOnClickListener { model.open(row.event.id) }
            }
            is EntryRow -> row.showIn(view, onOpen = { model.open(it.id) }, onCheck = { model.check(it) })
            is Heading -> row.showIn(view)
            is Sentence -> row.showIn(view)
            is Later -> view.showOpen(getString(R.string.later), row.words, R.drawable.ic_down, Corners.LAST) {
                model.openLater()
            }
            is NoTimetable -> view.showOpen(
                getString(R.string.bring_timetable), getString(R.string.bring_timetable_note),
                R.drawable.ic_forward, Corners.ALONE,
            ) { openTimetable() }
            is OfferWidgets -> view.showOpen(
                getString(R.string.widget_offer), getString(R.string.widget_offer_note),
                R.drawable.ic_forward, Corners.ALONE,
            ) { screen.open(WidgetActivity.intent(requireContext())) }
            is CourseRow -> {
                (view as CourseBlockView).show(row)
                view.setOnClickListener { screen.openCourse(row.attendance.classId) }
            }
        }
    }

    /** A grey row that leads to more. */
    private fun View.showOpen(
        title: String, note: String, @DrawableRes arrow: Int, corners: Corners, onTap: () -> Unit,
    ) {
        findViewById<TextView>(R.id.open_title).text = title
        findViewById<TextView>(R.id.open_note).text = note
        findViewById<ImageView>(R.id.open_arrow).setImageResource(arrow)
        paintBlock(Palette(context).coat(Look.PAST, color = null), corners)
        setOnClickListener { onTap() }
    }

    private fun View.onTap(id: Int, act: () -> Unit) = findViewById<View>(id).setOnClickListener { act() }

    private fun openTimetable() = screen.open(TimetableActivity.intent(requireContext()))
}
