package io.github.mrramdn.sevendy.note

import android.os.Bundle
import android.os.Looper
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.ListView
import android.widget.TextView
import androidx.core.view.children
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.SevendyApp
import io.github.mrramdn.sevendy.core.Note
import io.github.mrramdn.sevendy.waitUntil
import java.time.Duration
import kotlinx.coroutines.runBlocking
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController

fun View.all(): Sequence<View> =
    sequenceOf(this) + ((this as? ViewGroup)?.children?.flatMap { it.all() } ?: emptySequence())

/** Opens the page of a note as the other screens do, and writes on it. */
class NoteOnScreen {

    val app = RuntimeEnvironment.getApplication() as SevendyApp
    lateinit var controller: ActivityController<NoteActivity>

    val activity: NoteActivity get() = controller.get()
    val field: NoteField get() = find(R.id.note_text)
    val notes: List<Note> get() = runBlocking { app.store.notes() }

    fun <T : View> find(id: Int): T = activity.findViewById(id)
    fun words(id: Int): String = find<TextView>(id).text.toString()

    /** [early] is typed before the page has looked for the note. */
    fun open(request: NoteRequest, early: String = "") {
        controller = Robolectric.buildActivity(NoteActivity::class.java, NoteContract().createIntent(app, request))
            .create()
        type(early)
        controller.start().postCreate(null).resume().visible().topActivityResumed(true)
        waitForText()
    }

    private fun waitForText() = waitUntil("the note is shown") { words(R.id.note_course_name).isNotEmpty() }

    /** At the cursor, as a keyboard does it. */
    fun type(words: String) {
        for (letter in words) field.text?.replace(field.selectionStart, field.selectionEnd, letter.toString())
    }

    /** Long enough for the note to save itself. */
    fun pause() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        settle()
    }

    /** Until what was begun is written. The store writes on another thread. */
    fun settle() = repeat(20) {
        shadowOf(Looper.getMainLooper()).idle()
        Thread.sleep(5)
    }

    fun turn() {
        controller.recreate()
        waitForText()
    }

    /** Android ends the app in the background, and makes it again when the user comes back. */
    fun endAndReturn() {
        val intent = activity.intent
        val kept = Bundle()
        controller.pause().stop().saveInstanceState(kept).destroy()
        settle()
        controller = Robolectric.buildActivity(NoteActivity::class.java, intent).setup(kept)
        waitForText()
    }

    /** Another page comes in front, and [change] happens there. */
    fun whileAway(change: suspend () -> Unit) {
        controller.pause().stop()
        settle()
        runBlocking { change() }
        controller.restart().start().resume()
        settle()
    }

    /** Back, and what the page gives to the one that opened it: the version for "Urungkan". */
    fun leave(): Int? {
        activity.onBackPressedDispatcher.onBackPressed()
        return end()
    }

    fun end(): Int? {
        waitUntil("the page is closed") { activity.isFinishing }
        val result = shadowOf(activity)
        val version = NoteContract().parseResult(result.resultCode, result.resultIntent)
        controller.pause().stop().destroy()
        settle()
        return version
    }

    /** What stands in the menu that is open. */
    fun menu(): List<MenuItem> = menuList().let { list ->
        (0 until list.adapter.count).map { list.adapter.getItem(it) as MenuItem }
    }

    private fun menuList(): ListView =
        shadowOf(app).latestPopupWindow.contentView.all().filterIsInstance<ListView>().first()

    fun tapInMenu(words: String) {
        val list = menuList()
        val place = menu().indexOfFirst { it.title == words }
        list.performItemClick(list.adapter.getView(place, null, list), place, 0)
        settle()
    }
}
