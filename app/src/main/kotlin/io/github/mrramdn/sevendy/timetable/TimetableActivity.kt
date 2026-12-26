package io.github.mrramdn.sevendy.timetable

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.viewModels
import androidx.appcompat.widget.PopupMenu
import androidx.core.view.isVisible
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.EventForm
import io.github.mrramdn.sevendy.core.Kind
import io.github.mrramdn.sevendy.core.WeeklyClass
import io.github.mrramdn.sevendy.core.Wording
import io.github.mrramdn.sevendy.core.lastParts
import io.github.mrramdn.sevendy.form.FormContract
import io.github.mrramdn.sevendy.form.FormEnd
import io.github.mrramdn.sevendy.form.FormRequest
import io.github.mrramdn.sevendy.form.FormResult
import io.github.mrramdn.sevendy.form.Weekly
import io.github.mrramdn.sevendy.sheet.SheetActivity
import io.github.mrramdn.sevendy.ui.DayAdapter
import io.github.mrramdn.sevendy.ui.IndonesianActivity
import io.github.mrramdn.sevendy.ui.ScreenOpener
import io.github.mrramdn.sevendy.ui.after
import io.github.mrramdn.sevendy.ui.keepClearOfBars
import io.github.mrramdn.sevendy.ui.showWhatIsSaid
import io.github.mrramdn.sevendy.ui.whileSeen

/** "Jadwal kuliah": the classes of every week, the term, and the days without classes. */
class TimetableActivity : IndonesianActivity(R.layout.timetable_activity) {

    private val model: TimetableViewModel by viewModels()

    private val screens = ScreenOpener(this, { findViewById(R.id.timetable_screen) }, above = R.id.timetable_actions)
    private val newClass = registerForActivityResult(FormContract()) { if (it != null) add(it) }
    private val editedClass = registerForActivityResult(FormContract()) { if (it != null) finishEditing(it) }
    private val picture = registerForActivityResult(PickVisualMedia()) {
        if (it != null) startActivity(SheetActivity.picture(this, it))
    }

    private lateinit var pickers: PeriodPickers
    private lateinit var head: HeadAdapter
    private lateinit var days: DayAdapter
    private lateinit var list: RecyclerView
    private lateinit var empty: View

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        findViewById<View>(R.id.timetable_screen).keepClearOfBars(top = true, bottom = true)
        setTitle(R.string.timetable)
        empty = findViewById(R.id.timetable_empty)
        list = findViewById(R.id.timetable_list)
        pickers = PeriodPickers(supportFragmentManager, model)
        head = HeadAdapter(onTerm = { changeTerm() }, onBreaks = { showBreaks() })
        days = DayAdapter(onOpen = { event -> model.find(event.id)?.let { screens.open { edit(it) } } })
        list.adapter = ConcatAdapter(head, days)

        whileSeen(model.shown) { show(it) }
        showWhatIsSaid(model, above = findViewById(R.id.timetable_actions))
    }

    private fun show(shown: ShownTimetable) {
        val (timetable, today) = shown
        val isOver = timetable.isOver(today)
        empty.isVisible = timetable.classes.isEmpty()
        list.isVisible = !empty.isVisible
        days.submitList(timetable.weekRows(today, resources))
        // A training of your own has nothing to do with the term or with the days without lectures.
        head.show(timetable.term?.let { term ->
            Head(
                term = if (isOver) {
                    getString(R.string.timetable_over, Wording.fullDate(term.lastDay))
                } else {
                    Wording.period(term.firstDay, term.lastDay)
                },
                breaks = if (timetable.breaks.isEmpty()) {
                    getString(R.string.timetable_no_breaks)
                } else {
                    Wording.list(timetable.breaks.map { it.words(today) })
                },
                isOver = isOver,
            )
        })
        // Whoever has no classes for these weeks needs all of them, and a picture has all of them at once.
        if (isOver || timetable.term == null) {
            show(R.id.timetable_main, R.string.timetable_sources, ::showSources)
            show(R.id.timetable_second, R.string.timetable_add) { addFirstClass() }
        } else {
            show(R.id.timetable_main, R.string.timetable_add) { addFirstClass() }
            show(R.id.timetable_second, R.string.timetable_sources, ::showSources)
        }
    }

    private fun show(button: Int, words: Int, onTap: (View) -> Unit) = findViewById<MaterialButton>(button).run {
        setText(words)
        setOnClickListener(onTap)
    }

    private fun changeTerm() {
        val timetable = model.timetable
        // In its first weeks both days are easily wrong, and there is nothing yet to lose.
        if (timetable.term?.isSettled(model.today) != true) return pickers.pickTerm()
        if (supportFragmentManager.findFragmentByTag(TermDialog.TAG) != null) return
        TermDialog.of(timetable.isOver(model.today), classes = timetable.ofLastTerm.lastParts().size)
            .showNow(supportFragmentManager, TermDialog.TAG)
    }

    fun pickFirstDay() = pickers.pickFirstDay()

    fun pickLastDay() = pickers.pickLastDay()

    fun pickNextTerm() = pickers.pickNextTerm()

    private fun addFirstClass() =
        screens.open { addClass(FormRequest(EventForm(kind = Kind.CLASS, isWeekly = true), hasMore = true)) }

    private fun addClass(request: FormRequest) =
        newClass.launch(request.copy(title = R.string.timetable_add, weekly = Weekly.ALWAYS))

    private fun add(result: FormResult) {
        after(model.add(result.form)) { problem ->
            if (problem != null) {
                addClass(FormRequest(result.opened, hasMore = true).again(result, getString(problem)))
            } else if (result.end == FormEnd.SAVE_AND_MORE) {
                addClass(FormRequest.after(result.form, this))
            }
        }
    }

    private fun edit(weekly: WeeklyClass) {
        model.edit(weekly)
        editedClass.launch(formFor(weekly))
    }

    private fun finishEditing(result: FormResult) {
        after(model.finishEditing(result)) { problem ->
            val weekly = model.edited
            if (problem != null && weekly != null && result.end != FormEnd.DELETE) {
                editedClass.launch(formFor(weekly).again(result, getString(problem)))
            }
        }
    }

    private fun showBreaks() {
        if (supportFragmentManager.findFragmentByTag(BreaksSheet.TAG) != null) return
        BreaksSheet().showNow(supportFragmentManager, BreaksSheet.TAG)
    }

    fun pickBreak() = pickers.pickBreak()

    private fun showSources(button: View) {
        val menu = PopupMenu(this, button)
        menu.inflate(R.menu.timetable_sources)
        menu.setOnMenuItemClickListener { item ->
            screens.open {
                if (item.itemId == R.id.timetable_picture) {
                    picture.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
                } else {
                    startActivity(SheetActivity.paste(this))
                }
            }
            true
        }
        menu.show()
    }

    companion object {
        fun intent(context: Context) = Intent(context, TimetableActivity::class.java)
    }
}
