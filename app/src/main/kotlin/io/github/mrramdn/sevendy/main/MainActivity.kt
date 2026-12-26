package io.github.mrramdn.sevendy.main

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.viewModels
import androidx.appcompat.widget.PopupMenu
import androidx.core.net.toUri
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.commitNow
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.SevendyApp
import io.github.mrramdn.sevendy.core.EventForm
import io.github.mrramdn.sevendy.core.Kind
import io.github.mrramdn.sevendy.core.Wording
import io.github.mrramdn.sevendy.core.byDay
import io.github.mrramdn.sevendy.core.monday
import io.github.mrramdn.sevendy.core.weekDays
import io.github.mrramdn.sevendy.course.CourseContract
import io.github.mrramdn.sevendy.details.DetailsSheet
import io.github.mrramdn.sevendy.details.ShowsEntries
import io.github.mrramdn.sevendy.form.FormContract
import io.github.mrramdn.sevendy.form.FormEnd
import io.github.mrramdn.sevendy.form.FormRequest
import io.github.mrramdn.sevendy.form.FormResult
import io.github.mrramdn.sevendy.note.NoteContract
import io.github.mrramdn.sevendy.note.NoteRequest
import io.github.mrramdn.sevendy.remind.Notifications
import io.github.mrramdn.sevendy.settings.SettingsActivity
import io.github.mrramdn.sevendy.sheet.SheetActivity
import io.github.mrramdn.sevendy.timetable.TimetableActivity
import io.github.mrramdn.sevendy.ui.IndonesianActivity
import io.github.mrramdn.sevendy.ui.ScreenOpener
import io.github.mrramdn.sevendy.ui.after
import io.github.mrramdn.sevendy.ui.keepClearOfBars
import io.github.mrramdn.sevendy.ui.scrollToFirstRow
import io.github.mrramdn.sevendy.ui.showWhatIsSaid
import io.github.mrramdn.sevendy.ui.whileSeen
import io.github.mrramdn.sevendy.widget.WidgetActivity

/** The four places of the app, and below each of them the ways to add something. */
class MainActivity : IndonesianActivity(R.layout.activity_main), ShowsEntries {

    override val model: MainViewModel by viewModels()

    private val screens = ScreenOpener(this, { findViewById(R.id.screen) }, above = R.id.bottom)
    private val form = registerForActivityResult(FormContract()) { if (it != null) add(it) }
    private val note = registerForActivityResult(NoteContract()) { if (it != null) model.sayNoteIsDeleted(it) }
    private val course = registerForActivityResult(CourseContract()) { if (it != null) model.say(it) }
    private val picture = registerForActivityResult(PickVisualMedia()) {
        if (it != null) startActivity(SheetActivity.picture(this, it))
    }

    private lateinit var mark: View
    private lateinit var title: TextView
    private lateinit var ranges: MaterialButtonToggleGroup
    private lateinit var previous: View
    private lateinit var next: View
    private lateinit var backToNow: MaterialButton
    private lateinit var actions: View
    private lateinit var write: MaterialButton
    private lateinit var paste: View
    private lateinit var writeNote: View
    private lateinit var places: PlaceBar
    private var hasBegun = false
    private var hasKeyboard = false

    /** From every other place back leads to "Beranda" first. */
    private val backHome = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = model.goTo(Place.HOME)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // After a tap on a reminder the icon is another intent than the one of the task, and Android would put a second
        // agenda above a form that is still open. What is below is what they left there.
        if (!isTaskRoot && intent.data == null) return finish()
        findViewById<View>(R.id.screen).keepClearOfBars(top = true, bottom = true, keyboard = true)
        mark = findViewById(R.id.mark)
        title = findViewById(R.id.title)
        ranges = findViewById(R.id.ranges)
        previous = findViewById(R.id.previous)
        next = findViewById(R.id.next)
        backToNow = findViewById(R.id.back_to_now)
        actions = findViewById(R.id.actions)
        write = findViewById(R.id.write)
        paste = findViewById(R.id.paste)
        writeNote = findViewById(R.id.write_note)
        places = findViewById(R.id.places)
        setUpButtons()
        makeRoomForKeyboard()
        onBackPressedDispatcher.addCallback(this, backHome)

        whileSeen(model.shown) { show(it) }
        whileSeen(model.toOpen) { DetailsSheet.open(supportFragmentManager, it) }
        showWhatIsSaid(model, above = findViewById(R.id.bottom))
        // Neither turning the phone nor coming back from the list of recent apps may open an entry once more.
        val isFromRecents = intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (savedInstanceState == null && !isFromRecents) openFrom(intent)
    }

    /** From a notification or the widget, while the app was open already. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openFrom(intent)
    }

    private fun openFrom(intent: Intent) {
        if (intent.hasExtra(Notifications.EXTRA_EVENT_ID)) {
            model.open(intent.getLongExtra(Notifications.EXTRA_EVENT_ID, 0))
        } else if (intent.dataString == AGENDA) {
            model.goTo(Place.AGENDA)
        }
        Place.entries.find { it.name == intent.getStringExtra(EXTRA_PLACE) }?.let {
            closeDetails()
            model.goTo(it)
        }
    }

    /** It can still be open for another entry when a notification or a widget is tapped. */
    private fun closeDetails() {
        (supportFragmentManager.findFragmentByTag(DetailsSheet.TAG) as? DetailsSheet)?.dismiss()
    }

    private fun setUpButtons() {
        ranges.addOnButtonCheckedListener { _, id, isChecked ->
            if (isChecked) model.show(Range.entries.first { it.button == id })
        }
        previous.setOnClickListener { model.move(-1) }
        next.setOnClickListener { model.move(1) }
        backToNow.setOnClickListener { model.goToToday() }
        findViewById<View>(R.id.more).setOnClickListener { showMenu(it) }
        paste.setOnClickListener { open(SheetActivity.paste(this)) }
        writeNote.setOnClickListener {
            openNote(model.newNote())
            // The new one would not be in sight below the words that were searched for.
            model.search("")
        }
    }

    /** While somebody searches the notes, what was found needs the room of the buttons. */
    private fun makeRoomForKeyboard() {
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(android.R.id.content)) { _, insets ->
            hasKeyboard = insets.isVisible(WindowInsetsCompat.Type.ime())
            showBottom()
            insets
        }
    }

    private fun showBottom() {
        actions.isVisible = hasBegun && !hasKeyboard
        places.isVisible = hasBegun && !hasKeyboard
    }

    /** What stands at the bottom, and what a tap there does, depends on the place. */
    private fun showActions(place: Place) {
        val isAboutNotes = place == Place.NOTES
        write.isVisible = !isAboutNotes
        paste.isVisible = !isAboutNotes
        writeNote.isVisible = isAboutNotes
        val isAboutTasks = place == Place.TASKS
        write.setText(if (isAboutTasks) R.string.add_task else R.string.add_entry)
        write.setOnClickListener { write(if (isAboutTasks) EventForm(kind = Kind.DEADLINE) else EventForm()) }
        places.show(place)
        places.onPick = { if (it == place) goToTop() else model.goTo(it) }
        backHome.isEnabled = place != Place.HOME
    }

    /** A tap on the place that is open already: to its first line, or to today. */
    private fun goToTop() {
        val page = supportFragmentManager.findFragmentById(R.id.content)?.view
        val list = page as? RecyclerView ?: page?.findViewById(R.id.note_rows)
        if (list == null) model.goToToday() else list.scrollToFirstRow()
    }

    private fun showMenu(button: View) {
        val menu = PopupMenu(this, button)
        menu.inflate(R.menu.main)
        menu.menu.findItem(R.id.menu_widgets).isVisible = (application as SevendyApp).widgets.canBeUsed
        menu.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.menu_timetable -> open(TimetableActivity.intent(this))
                R.id.menu_widgets -> open(WidgetActivity.intent(this))
                R.id.menu_settings -> open(SettingsActivity.intent(this))
            }
            true
        }
        menu.show()
    }

    private fun show(shown: Shown) {
        val (_, place, range, day, today) = shown
        hasBegun = shown.hasBegun
        val isAgenda = hasBegun && place == Place.AGENDA
        val hasPages = isAgenda && range != Range.DAYS
        mark.isVisible = !hasBegun
        ranges.isVisible = isAgenda
        ranges.check(range.button)
        showBottom()
        showActions(if (hasBegun) place else Place.HOME)
        previous.isVisible = hasPages
        next.isVisible = hasPages
        val isAtBegin = if (range == Range.WEEK) shown.weekDay.monday() == shown.firstWeek else range.isSame(day, today)
        backToNow.isVisible = hasPages && !isAtBegin
        if (hasPages) {
            previous.contentDescription = getString(range.previous)
            next.contentDescription = getString(range.next)
            val beginsNextWeek = range == Range.WEEK && shown.firstWeek > today
            backToNow.setText(if (beginsNextWeek) R.string.to_next_week else range.backToNow)
        }

        val words = when {
            !hasBegun -> getString(R.string.app_name)
            place == Place.HOME -> Wording.date(today, today)
            place != Place.AGENDA -> getString(place.title)
            range == Range.DAYS -> Wording.month(today)
            range == Range.WEEK -> shown.week()
            else -> Wording.month(day, today)
        }
        // Only when they are other words, because a screen reader says them every time.
        if (title.text.toString() != words) {
            title.contentDescription = Wording.spoken(words)
            title.text = words
        }
        showContent(if (hasBegun) place.content ?: range.content else StartFragment::class.java)
    }

    /** "4–8 Jan", from the first to the last day that has a column. */
    private fun Shown.week(): String {
        val monday = weekDay.monday()
        val days = weekDays(monday, agenda.events.byDay(monday, monday.plusDays(6), agenda.timetable))
        return Wording.week(days.first(), days.last())
    }

    /** The one before it is put aside and not thrown away, so that it is still scrolled to the same line later. */
    private fun showContent(content: Class<out Fragment>) {
        val old = supportFragmentManager.findFragmentById(R.id.content)
        if (content.isInstance(old)) return
        // At once, or a second change could come before it and add the same page again.
        supportFragmentManager.commitNow {
            if (old != null) detach(old)
            val kept = supportFragmentManager.findFragmentByTag(content.name)
            if (kept != null) attach(kept) else add(R.id.content, content, null, content.name)
        }
    }

    fun open(screen: Intent) = screens.open { startActivity(screen) }

    fun openNote(request: NoteRequest) = screens.open { note.launch(request) }

    fun openCourse(classId: Long) = screens.open { course.launch(classId) }

    fun write(filled: EventForm) = screens.open { form.launch(FormRequest(filled, hasMore = true)) }

    private fun add(result: FormResult) {
        val today = model.now.value.toLocalDate()
        after(model.save(R.string.saved) { it.adding(result.form, today) }) { problem ->
            if (problem != null) {
                form.launch(FormRequest(result.opened, hasMore = true).again(result, getString(problem)))
            } else if (result.end == FormEnd.SAVE_AND_MORE) {
                form.launch(FormRequest.after(result.form, this))
            }
        }
    }

    fun pickPicture() = screens.open { picture.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }

    companion object {
        private const val AGENDA = "sevendy:agenda"

        /** From a page of Sevendy that lies above the agenda. It is closed, or it would only be in sight again. */
        fun agenda(context: Context): Intent = Intent(context, MainActivity::class.java)
            .setData(AGENDA.toUri())
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

        /** The same as a tap on the icon: Sevendy comes back as it was, also with a form that is still open. */
        fun intent(context: Context): Intent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setClass(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        /**
         * With everything about one entry. An agenda in sight takes it. Above anything else the address in it makes
         * Android open a second agenda, and going back leads to what was there, such as a form that is half filled in.
         */
        fun intent(context: Context, eventId: Long): Intent = intent(context)
            .setData("sevendy:$eventId".toUri())
            .putExtra(Notifications.EXTRA_EVENT_ID, eventId)

        private const val EXTRA_PLACE = "place"

        /** At one of its places. For everything else as with an entry. */
        fun intent(context: Context, place: Place): Intent = intent(context)
            .setData("sevendy:${place.name}".toUri())
            .putExtra(EXTRA_PLACE, place.name)
    }
}
