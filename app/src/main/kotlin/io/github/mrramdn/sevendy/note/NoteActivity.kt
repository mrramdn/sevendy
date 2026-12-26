package io.github.mrramdn.sevendy.note

import android.content.res.ColorStateList
import android.os.Bundle
import android.util.TypedValue
import android.view.Menu
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.activity.addCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.widget.PopupMenu
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat
import androidx.core.view.doOnLayout
import androidx.core.view.doOnNextLayout
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.core.widget.NestedScrollView
import androidx.core.widget.TextViewCompat
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.google.android.material.snackbar.Snackbar
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.Agenda
import io.github.mrramdn.sevendy.core.Look
import io.github.mrramdn.sevendy.core.Wording
import io.github.mrramdn.sevendy.core.attendance
import io.github.mrramdn.sevendy.sheet.SheetActivity
import io.github.mrramdn.sevendy.ui.IndonesianActivity
import io.github.mrramdn.sevendy.ui.Palette
import io.github.mrramdn.sevendy.ui.ScreenOpener
import io.github.mrramdn.sevendy.ui.dp
import io.github.mrramdn.sevendy.ui.hasLargeText
import io.github.mrramdn.sevendy.ui.keepClearOfBars
import io.github.mrramdn.sevendy.ui.lineAtBottom
import io.github.mrramdn.sevendy.ui.whileSeen
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull

private const val FROM = "from"
private const val TO = "to"
private const val SCROLLED = "scrolled"

/** On a wide screen all of it is one column of so many dp. Longer lines are hard to read. */
private const val WIDEST = 640

/** On a lower screen the keyboard leaves room for the note, or for the button below it, but not for both. */
private const val LOW_SCREEN = 480

/** One note: which course and day it belongs to, and below that only its text. It saves itself. */
class NoteActivity : IndonesianActivity(R.layout.note_activity) {

    private val model: NoteViewModel by viewModels {
        viewModelFactory {
            initializer { NoteViewModel(application, createSavedStateHandle(), NoteRequest.from(intent)) }
        }
    }

    private val screens = ScreenOpener(this, { findViewById(R.id.note_screen) })

    private lateinit var top: View
    private lateinit var course: TextView
    private lateinit var day: TextView
    private lateinit var saved: TextView
    private lateinit var problem: TextView
    private lateinit var scroll: NestedScrollView
    private lateinit var field: NoteField
    private lateinit var find: View

    /** The [ShownNote.reading] that the field has taken over. */
    private var reading = 0
    private var hasKeyboard = false
    private var full: Snackbar? = null

    /** Where the cursor was, and how far it was scrolled, until the text is there again. */
    private var place: Bundle? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        place = savedInstanceState
        top = findViewById(R.id.note_top)
        course = findViewById(R.id.note_course_name)
        day = findViewById(R.id.note_day)
        saved = findViewById(R.id.note_saved)
        problem = findViewById(R.id.note_problem)
        scroll = findViewById(R.id.note_scroll)
        field = findViewById(R.id.note_text)
        find = findViewById(R.id.note_find)
        standInColumn()
        keepClear()
        setUpButtons()
        field.onType = model::type
        field.onFull = ::sayItIsFull
        if (savedInstanceState == null && NoteRequest.from(intent).id == 0L) beginTyping()

        val shown = combine(model.shown.filterNotNull(), model.agenda.filterNotNull(), ::Pair)
        whileSeen(shown) { (note, agenda) -> show(note, agenda) }
        whileSeen(model.closing.filterNotNull()) { close(it) }
    }

    override fun onStart() {
        super.onStart()
        model.read()
    }

    override fun onStop() {
        model.save()
        super.onStop()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        // Without this the text comes back later than the place in it.
        val isEmpty = reading == 0
        outState.putInt(FROM, if (isEmpty) place?.getInt(FROM) ?: 0 else field.selectionStart)
        outState.putInt(TO, if (isEmpty) place?.getInt(TO) ?: 0 else field.selectionEnd)
        outState.putInt(SCROLLED, if (isEmpty) place?.getInt(SCROLLED) ?: 0 else scroll.scrollY)
    }

    /** The field itself stays as wide as the screen, so that a tap beside the text reaches it too. */
    private fun standInColumn() {
        val side = (field.dp(resources.configuration.screenWidthDp - WIDEST.toFloat()) / 2).toInt()
        if (side <= 0) return
        for (part in listOf(top, field)) {
            part.updatePadding(left = part.paddingLeft + side, right = part.paddingRight + side)
        }
        find.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            marginStart += side
            marginEnd += side
        }
    }

    private fun keepClear() {
        top.keepClearOfBars(top = true)
        findViewById<View>(R.id.note_body).keepClearOfBars(bottom = true, keyboard = true)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.note_screen)) { _, insets ->
            hasKeyboard = insets.isVisible(WindowInsetsCompat.Type.ime())
            showFind()
            insets
        }
        scroll.addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
            // The keyboard takes half of the page, and the cursor can be in that half.
            if (bottom - top < oldBottom - oldTop && field.isFocused) {
                scroll.post { field.bringPointIntoView(field.selectionEnd) }
            }
        }
    }

    private fun setUpButtons() {
        onBackPressedDispatcher.addCallback(this) { leave() }
        findViewById<View>(R.id.note_back).setOnClickListener { leave() }
        val button = findViewById<View>(R.id.note_course)
        button.setOnClickListener { pickCourse(it) }
        ViewCompat.setAccessibilityDelegate(button, AsButton)
        findViewById<View>(R.id.note_more).setOnClickListener { showMenu(it) }
        find.setOnClickListener { findDates() }
    }

    private fun beginTyping() {
        val keyboard = WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
        window.setSoftInputMode(keyboard or WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        field.requestFocus()
    }

    private fun show(shown: ShownNote, agenda: Agenda) {
        val note = shown.note
        val coat = Palette(this).coat(Look.QUIET, agenda.timetable.colorOf(note.course))
        top.setBackgroundColor(coat.ground)
        val ink = ColorStateList.valueOf(coat.ink)
        TextViewCompat.setCompoundDrawableTintList(course, ink)
        for (id in listOf(R.id.note_back, R.id.note_more)) findViewById<ImageButton>(id).imageTintList = ink
        showCourse(note.course.ifEmpty { getString(R.string.no_course) })
        for (words in listOf(course, day, saved, problem)) words.setTextColor(coat.ink)
        day.text = Wording.date(note.date, model.now.value.toLocalDate())
        saved.isVisible = shown.isSaved && !shown.hasNoRoom
        problem.isVisible = shown.hasNoRoom
        if (shown.reading != reading) take(shown)
        showFind()
    }

    /** With letters that become smaller when a word is wider than the line, or it would go on in the next one. */
    private fun showCourse(name: String) {
        if (course.text.toString() == name) return
        course.text = name
        TextViewCompat.setTextAppearance(course, R.style.Text_Sevendy_Name)
        findViewById<View>(R.id.note_course).doOnLayout { button ->
            val room = button.width - button.paddingStart - button.paddingEnd - course.compoundPaddingEnd
            val widest = name.split(' ').maxOf { course.paint.measureText(it) }
            if (widest <= room) return@doOnLayout
            course.post { course.setTextSize(TypedValue.COMPLEX_UNIT_PX, course.textSize * room / widest) }
        }
    }

    /** The text is another one than what was typed here. */
    private fun take(shown: ShownNote) {
        reading = shown.reading
        field.show(shown.note.text)
        val old = place
        place = null
        if (old != null) {
            val end = field.length()
            field.setSelection(old.getInt(FROM).coerceIn(0, end), old.getInt(TO).coerceIn(0, end))
            scroll.doOnNextLayout { it.scrollY = old.getInt(SCROLLED) }
        } else if (shown.note.id != 0L) {
            // It was there already, so it is there to be read first.
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            field.stopTyping()
            scroll.scrollTo(0, 0)
        } else {
            field.setSelection(field.length())
        }
    }

    private fun showFind() {
        val isLow = hasLargeText || resources.configuration.screenHeightDp < LOW_SCREEN
        find.isVisible = !field.text.isNullOrBlank() && !(hasKeyboard && isLow)
    }

    private fun sayItIsFull() {
        if (full?.isShownOrQueued == true) return
        full = scroll.lineAtBottom(R.string.note_too_long, above = find.takeIf { it.isVisible }).also { it.show() }
    }

    private fun leave() = model.leave()

    private fun close(closing: Closing) {
        when (closing) {
            is Closing.Done -> {
                if (closing.undo != null) setResult(RESULT_OK, NoteContract.deleted(closing.undo))
                finish()
            }
            Closing.Gone -> {
                Toast.makeText(this, R.string.note_gone, Toast.LENGTH_LONG).show()
                finish()
            }
            Closing.NoRoom -> if (supportFragmentManager.findFragmentByTag(LeaveNoteDialog.TAG) == null) {
                LeaveNoteDialog().show(supportFragmentManager, LeaveNoteDialog.TAG)
            }
        }
    }

    /** The courses of this term, and the one of the note when that is none of them any more. */
    private fun pickCourse(button: View) {
        val agenda = model.agenda.value ?: return
        val now = model.shown.value?.note?.course ?: return
        val courses = agenda.attendance(model.now.value).map { it.course }
        val hasOld = now.isEmpty() || courses.any { it.equals(now, ignoreCase = true) }
        val choices = (if (hasOld) courses else courses + now) + ""
        val menu = PopupMenu(this, button)
        choices.forEachIndexed { index, name ->
            menu.menu.add(Menu.FIRST, index, index, name.ifEmpty { getString(R.string.no_course) })
                .isChecked = name.equals(now, ignoreCase = true)
        }
        menu.menu.setGroupCheckable(Menu.FIRST, true, true)
        menu.setOnMenuItemClickListener { item ->
            model.moveTo(choices[item.itemId])
            true
        }
        menu.show()
    }

    private fun showMenu(button: View) {
        val menu = PopupMenu(this, button)
        menu.inflate(R.menu.note)
        menu.setOnMenuItemClickListener {
            model.delete()
            true
        }
        menu.show()
    }

    /** "Cari jadwal di catatan ini" */
    private fun findDates() {
        val note = model.shown.value?.note ?: return
        model.save()
        field.stopTyping()
        screens.open { startActivity(SheetActivity.note(this, note)) }
    }

    /** The name and the day together are one button, and a screen reader says what a tap on it does. */
    private object AsButton : AccessibilityDelegateCompat() {
        override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfoCompat) {
            super.onInitializeAccessibilityNodeInfo(host, info)
            info.className = Button::class.java.name
            val words = host.context.getString(R.string.note_change_course)
            info.addAction(AccessibilityActionCompat(AccessibilityNodeInfoCompat.ACTION_CLICK, words))
        }
    }
}
