package io.github.mrramdn.sevendy.sheet

import android.animation.ValueAnimator
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import android.view.MenuItem
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.ListView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.view.children
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.ViewModelProvider
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.Sample
import io.github.mrramdn.sevendy.SevendyApp
import io.github.mrramdn.sevendy.core.Agenda
import io.github.mrramdn.sevendy.core.Changes
import io.github.mrramdn.sevendy.core.EventForm
import io.github.mrramdn.sevendy.core.FoundItem
import io.github.mrramdn.sevendy.core.ReadReply
import io.github.mrramdn.sevendy.form.FormActivity
import io.github.mrramdn.sevendy.form.FormContract
import io.github.mrramdn.sevendy.form.FormEnd
import io.github.mrramdn.sevendy.form.FormRequest
import io.github.mrramdn.sevendy.form.answer
import io.github.mrramdn.sevendy.net.ReadResult
import io.github.mrramdn.sevendy.net.Reason
import io.github.mrramdn.sevendy.ui.BlockView
import io.github.mrramdn.sevendy.waitUntil
import java.io.ByteArrayInputStream
import java.time.Duration
import kotlinx.coroutines.runBlocking
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter

/** Opens the sheet as another app does, and finds what is on it. */
class SheetOnScreen {

    val app = RuntimeEnvironment.getApplication() as SevendyApp
    lateinit var controller: ActivityController<SheetActivity>

    val activity: SheetActivity get() = controller.get()
    private val fragment get() = activity.supportFragmentManager.findFragmentByTag(SheetFragment.TAG) as SheetFragment
    val root: View get() = fragment.requireView()
    val model: SheetViewModel get() = ViewModelProvider(activity, SheetActivity.MODELS)[SheetViewModel::class.java]
    val state: SheetState get() = model.state.value
    val title: String get() = find<TextView>(R.id.sheet_title).text.toString()

    init {
        app.now = { Sample.now }
    }

    /** The sample week without its events, or everything in the messages would be there already. */
    fun fillTimetable() {
        Sample.fill(app)
        Sample.save(app) { Changes(removed = app.store.agenda().events.filter { it.id > 0 }) }
    }

    fun agree() = app.consent.give(Sample.now.toLocalDate())

    /** Claude finds [items] in whatever is sent. [inPicture] is the text it reads in a picture. */
    fun finds(vararg items: FoundItem, inPicture: String = "") {
        agree()
        app.send = { ReadResult.Found(ReadReply(items.toList(), inPicture)) }
    }

    fun fails(reason: Reason, requestId: String = "", retryAfter: Int? = null) {
        agree()
        app.send = { ReadResult.Failed(reason, requestId, retryAfter) }
    }

    fun share(text: String) =
        openFromOutside(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text))

    fun sharePicture(bytes: ByteArray, caption: String = "") {
        val uri = Uri.parse("content://chat/picture")
        shadowOf(app.contentResolver).registerInputStreamSupplier(uri) { ByteArrayInputStream(bytes) }
        open(SheetActivity.picture(app, uri).putExtra(Intent.EXTRA_TEXT, caption))
    }

    fun paste(text: String?) {
        val clipboard = app.getSystemService(ClipboardManager::class.java)
        if (text != null) clipboard.setPrimaryClip(ClipData.newPlainText("", text))
        open(SheetActivity.paste(app))
    }

    /** By the alias in the manifest, the only way in for another app. */
    fun openFromOutside(intent: Intent) =
        open(intent.setClassName(app, "io.github.mrramdn.sevendy.sheet.ShareTarget"))

    fun open(intent: Intent) {
        controller = Robolectric.buildActivity(SheetActivity::class.java, intent).setup().windowFocusChanged(true)
        waitForMessage()
    }

    /** Android ends the app in the background, and makes it again when the user comes back. */
    fun endAndReturn() {
        val intent = activity.intent
        val kept = Bundle()
        controller.pause().stop().saveInstanceState(kept).destroy()
        // The sheet has the focus then, and not the window of the activity below it.
        controller = Robolectric.buildActivity(SheetActivity::class.java, intent).setup(kept)
        waitForMessage()
    }

    /** The same behind a screen that was opened last. What that gives back is there before the sheet is shown. */
    fun endBehind(answer: (Intent) -> Intent) {
        val started = shadowOf(activity).nextStartedActivityForResult
        val intent = activity.intent
        val kept = Bundle()
        controller.pause().stop().saveInstanceState(kept).destroy()
        controller = Robolectric.buildActivity(SheetActivity::class.java, intent)
        // In one go, as a phone does it.
        shadowOf(Looper.getMainLooper()).runPaused {
            controller.create(kept).start().restoreInstanceState(kept)
            val data = answer(started.intent)
            activity.activityResultRegistry.dispatchResult(started.requestCode, Activity.RESULT_OK, data)
            controller.postCreate(kept).resume().visible().topActivityResumed(true)
        }
    }

    private fun waitForMessage() {
        waitUntil("the sheet is there") {
            activity.supportFragmentManager.findFragmentByTag(SheetFragment.TAG)?.view != null &&
                state != SheetState.Opening
        }
        settle()
    }

    /** Until the message is there, or the sheet is gone. */
    fun settle() = waitUntil("there is a title") {
        activity.supportFragmentManager.findFragmentByTag(SheetFragment.TAG) == null ||
            title.isNotEmpty() && title != activity.getString(R.string.sheet_opening)
    }

    fun <T : View> find(id: Int): T = root.findViewById(id)

    /** Everything in sight that says [words]. */
    fun saying(words: String): List<View> = root.all().filter {
        it.isShown && (it is TextView && it.text.toString() == words || it.contentDescription?.toString() == words)
    }.toList()

    fun sees(words: String): Boolean = saying(words).isNotEmpty()

    fun tap(words: String) {
        val view = checkNotNull(saying(words).firstOrNull()) { "Nothing says $words" }
        check(view.isClickable) { "Nobody can tap $words" }
        waitForNextTap()
        view.performClick()
        settle()
    }

    /** So long that it is no double tap. */
    fun waitForNextTap() =
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ViewConfiguration.getDoubleTapTimeout().toLong()))

    /** The button at the bottom that does what the sheet is for. */
    fun tapMain() {
        waitForNextTap()
        find<View>(R.id.sheet_main).performClick()
        settle()
    }

    fun agenda(): Agenda = runBlocking { app.store.agenda() }

    /** The form that was opened last. */
    fun form(): FormRequest {
        val started = checkNotNull(shadowOf(activity).peekNextStartedActivityForResult()) { "No form was opened" }
        check(started.intent.component?.className == FormActivity::class.java.name) { "${started.intent}" }
        return FormContract.requestOf(started.intent)
    }

    /** What the form gives back when the user is done with it. */
    fun answerForm(form: EventForm, end: FormEnd = FormEnd.SAVE) {
        val started = shadowOf(activity).nextStartedActivityForResult
        val data = FormContract.resultOf(FormContract.requestOf(started.intent).answer(form, end))
        controller.pause()
        shadowOf(activity).receiveResult(started.intent, Activity.RESULT_OK, data)
        controller.resume()
        settle()
    }

    /** Until the sheet has gone down, or would have. */
    fun waitForMovement() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))

    /** A setting of the phone. Things are then at their place at once. */
    fun askForLessMovement() = ReflectionHelpers.callStaticMethod<Unit>(
        ValueAnimator::class.java, "setDurationScale", ClassParameter.from(Float::class.javaPrimitiveType, 0f),
    )

    /** Taps [words] in the menu that is open. */
    fun tapInMenu(words: String) {
        val list = shadowOf(app).latestPopupWindow.contentView.all().filterIsInstance<ListView>().first()
        val place = (0 until list.adapter.count).first { (list.adapter.getItem(it) as MenuItem).title == words }
        list.performItemClick(list.adapter.getView(place, null, list), place, 0)
        settle()
    }

    /** Takes what a calendar or a clock stands on. */
    fun confirmPicker(tag: String, button: Int) {
        val pickers = fragment.childFragmentManager
        waitUntil("the picker is there") { pickers.findFragmentByTag(tag)?.view != null }
        (pickers.findFragmentByTag(tag) as DialogFragment).requireDialog().findViewById<View>(button).performClick()
        settle()
    }

    /** Picks [words] in the list of entries. */
    fun pickEntry(words: String) {
        waitUntil("the list is there") { fragment.childFragmentManager.findFragmentByTag(EntryPicker.RESULT) != null }
        val picker = fragment.childFragmentManager.findFragmentByTag(EntryPicker.RESULT) as DialogFragment
        val list = (picker.requireDialog() as AlertDialog).listView
        val place = (0 until list.adapter.count).first { list.adapter.getItem(it) == words }
        list.performItemClick(list.adapter.getView(place, null, list), place, 0)
        settle()
    }

    fun blocks(): List<BlockView> = root.all().filterIsInstance<BlockView>().filter { it.isShown }.toList()

    fun spoken(): List<String> = blocks().map { it.contentDescription.toString() }

    private fun View.all(): Sequence<View> =
        sequenceOf(this) + ((this as? ViewGroup)?.children?.flatMap { it.all() } ?: emptySequence())
}
