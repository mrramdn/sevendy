package io.github.mrramdn.sevendy.course

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.os.Bundle
import android.text.TextUtils
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.view.children
import androidx.core.view.doOnPreDraw
import androidx.core.view.updatePadding
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.EventForm
import io.github.mrramdn.sevendy.core.Kind
import io.github.mrramdn.sevendy.core.Look
import io.github.mrramdn.sevendy.core.WeeklyClass
import io.github.mrramdn.sevendy.details.DetailsSheet
import io.github.mrramdn.sevendy.details.ShowsEntries
import io.github.mrramdn.sevendy.form.FormContract
import io.github.mrramdn.sevendy.form.FormEnd
import io.github.mrramdn.sevendy.form.FormRequest
import io.github.mrramdn.sevendy.form.FormResult
import io.github.mrramdn.sevendy.main.words
import io.github.mrramdn.sevendy.note.NoteBlockView
import io.github.mrramdn.sevendy.note.NoteContract
import io.github.mrramdn.sevendy.note.NoteRequest
import io.github.mrramdn.sevendy.note.NoteRow
import io.github.mrramdn.sevendy.timetable.TimetableActivity
import io.github.mrramdn.sevendy.timetable.formFor
import io.github.mrramdn.sevendy.ui.EntryRow
import io.github.mrramdn.sevendy.ui.Heading
import io.github.mrramdn.sevendy.ui.IndonesianActivity
import io.github.mrramdn.sevendy.ui.PageAdapter
import io.github.mrramdn.sevendy.ui.PageRow
import io.github.mrramdn.sevendy.ui.Palette
import io.github.mrramdn.sevendy.ui.ScreenOpener
import io.github.mrramdn.sevendy.ui.Sentence
import io.github.mrramdn.sevendy.ui.TopBar
import io.github.mrramdn.sevendy.ui.after
import io.github.mrramdn.sevendy.ui.dp
import io.github.mrramdn.sevendy.ui.keepClearOfBars
import io.github.mrramdn.sevendy.ui.showChanging
import io.github.mrramdn.sevendy.ui.showWhatIsSaid
import io.github.mrramdn.sevendy.ui.submit
import io.github.mrramdn.sevendy.ui.whileSeen

internal const val CLASS_ID = "class_id"

/** On a wide screen the page is not wider than this, in dp. */
private const val WIDEST = 640

/** Everything about one course: its classes and which of them were missed, what is coming, and its notes. */
class CourseActivity : IndonesianActivity(R.layout.course_activity), ShowsEntries {

    override val model: CourseViewModel by viewModels()

    private val screens = ScreenOpener(this, { findViewById(R.id.course_screen) }, above = R.id.course_actions)
    private val newTask = registerForActivityResult(FormContract()) { if (it != null) add(it) }
    private val editedClass = registerForActivityResult(FormContract()) { if (it != null) finishEditing(it) }
    private val note = registerForActivityResult(NoteContract()) { if (it != null) model.sayNoteIsDeleted(it) }

    private val page = PageAdapter(::show)
    private val ground = HeadGround()
    private lateinit var bar: View
    private lateinit var top: TopBar
    private lateinit var list: RecyclerView
    private var name = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        bar = findViewById(R.id.course_bar)
        top = findViewById(R.id.course_top)
        // A second line would push the page down while it is scrolled. The whole name stands in the page itself.
        top.findViewById<TextView>(R.id.top_title).run {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        list = findViewById(R.id.course_list)
        val actions: View = findViewById(R.id.course_actions)
        // Each for itself, because the colour of the course goes on behind the bars of the phone.
        val side = resources.displayMetrics.density * maxOf(0, resources.configuration.screenWidthDp - WIDEST) / 2
        for (part in listOf(bar, list, actions)) {
            part.updatePadding(left = part.paddingLeft + side.toInt(), right = part.paddingRight + side.toInt())
        }
        bar.keepClearOfBars(top = true)
        list.keepClearOfBars()
        actions.keepClearOfBars(bottom = true)

        list.addItemDecoration(ground)
        list.showChanging(page)
        list.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) = showNameWhenAway()
        })
        var isNew = savedInstanceState == null
        whileSeen(model.shown) { course ->
            if (course == null) return@whileSeen close()
            show(course)
            if (isNew) list.doOnPreDraw { showThisWeek(course.rows) }
            isNew = false
        }
        whileSeen(model.toOpen) { DetailsSheet.open(supportFragmentManager, it, hasCourse = false) }
        showWhatIsSaid(model, above = actions)
    }

    private suspend fun close() {
        // This screen cannot show it any more, and the one below it can.
        model.lastWords()?.let { setResult(RESULT_OK, CourseContract.closedAfter(it)) }
        finish()
    }

    private fun show(course: ShownCourse) {
        val coat = Palette(this).coat(Look.QUIET, course.color)
        val change: MaterialButton = findViewById(R.id.course_change)
        name = course.name
        title = name
        bar.setBackgroundColor(coat.ground)
        ground.color = coat.ground
        top.findViewById<TextView>(R.id.top_title).setTextColor(coat.ink)
        top.findViewById<ImageButton>(R.id.top_back).setColorFilter(coat.ink)
        change.setTextColor(coat.ink)
        change.setOnClickListener { screens.open { change(course.classes) } }
        findViewById<View>(R.id.course_add_task).setOnClickListener {
            screens.open { newTask.launch(taskRequest(name)) }
        }
        findViewById<MaterialButton>(R.id.course_write_note).run {
            setText(course.note.words)
            setOnClickListener { open(course.note) }
        }
        list.submit(page, course.rows)
        list.doOnPreDraw { showNameWhenAway() }
    }

    private fun show(row: PageRow, view: View) {
        when (row) {
            is CourseHead -> row.showIn(view)
            is Heading -> row.showIn(view)
            is SessionsRow -> (view as SessionGrid).show(row) { model.mark(it) }
            is Sentence -> row.showIn(view)
            is EntryRow -> row.showIn(view, onOpen = { model.open(it.id) }, onCheck = { model.check(it) })
            is NoteRow -> {
                (view as NoteBlockView).show(row)
                view.setOnClickListener { open(row.note.run { NoteRequest(id, course, date) }) }
            }
        }
    }

    /** The name goes up with the page. From then on it stands in the bar. */
    private fun showNameWhenAway() {
        val large: TextView? = list.findViewById(R.id.course_title)
        val isAway = large == null || large.bottom - large.lineHeight / 2 + (large.parent as View).top <= 0
        top.show(if (isAway) name else "")
    }

    /** With large text or several classes a week the date of today can be further down than the screen reaches. */
    private fun showThisWeek(rows: List<PageRow>, isSecondTry: Boolean = false) {
        val place = rows.indexOfFirst { it is SessionsRow }
        val index = (rows.getOrNull(place) as SessionsRow?)?.squares?.indexOfFirst { it.event.date >= it.today } ?: -1
        if (index < 0) return
        val grid = list.findViewHolderForAdapterPosition(place)?.itemView as ViewGroup?
        if (grid == null) {
            if (isSecondTry) return
            // The squares can be higher than the screen, so it is about their beginning and not about their end.
            (list.layoutManager as LinearLayoutManager).scrollToPositionWithOffset(place - 1, list.dp(8f).toInt())
            list.doOnPreDraw { showThisWeek(rows, isSecondTry = true) }
        } else {
            val square = grid.getChildAt(index)
            val hidden = grid.top + square.bottom + list.dp(24f).toInt() - list.height
            // Down to the heading above them, so that no line is cut in half at the top.
            val heading = (list.findViewHolderForAdapterPosition(place - 1)?.itemView?.top ?: 0) - list.dp(8f).toInt()
            // A list on a phone on its side can be lower than the heading and one row of squares.
            if (hidden > 0) list.scrollBy(0, maxOf(hidden, heading).coerceAtMost(grid.top + square.top))
        }
    }

    private fun open(request: NoteRequest) = screens.open { note.launch(request) }

    /** The form of its class, or all classes when there are several to choose from. */
    private fun change(classes: List<WeeklyClass>) {
        val weekly = classes.singleOrNull() ?: return startActivity(TimetableActivity.intent(this))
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

    private fun taskRequest(course: String) =
        FormRequest(EventForm(kind = Kind.DEADLINE, course = course), hasMore = true)

    private fun add(result: FormResult) {
        after(model.add(result.form)) { problem ->
            if (problem != null) {
                newTask.launch(FormRequest(result.opened, hasMore = true).again(result, getString(problem)))
            } else if (result.end == FormEnd.SAVE_AND_MORE) {
                val more = FormRequest.after(result.form, this)
                newTask.launch(more.copy(form = more.form.copy(course = result.opened.course)))
            }
        }
    }

    companion object {
        /** The course of the weekly class with this number. */
        fun intent(context: Context, classId: Long): Intent =
            Intent(context, CourseActivity::class.java).putExtra(CLASS_ID, classId)
    }
}

/** The colour behind the head of the page, from one side of the screen to the other. */
private class HeadGround : RecyclerView.ItemDecoration() {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val place = Rect()
    var color: Int by paint::color

    override fun onDraw(canvas: Canvas, parent: RecyclerView, state: RecyclerView.State) {
        val head = parent.children.find { it.id == R.id.course_head } ?: return
        val corner = parent.resources.getDimension(R.dimen.block_corner)
        head.getHitRect(place)
        // Its round corners at the top are above the list, where nobody sees them.
        canvas.drawRoundRect(
            0f, place.top - corner, parent.width.toFloat(), place.bottom.toFloat(), corner, corner, paint,
        )
    }
}
