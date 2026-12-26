package io.github.mrramdn.sevendy.timetable

import android.app.Activity
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.util.Pair
import androidx.fragment.app.DialogFragment
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.datepicker.DateSelector
import com.google.android.material.datepicker.MaterialDatePicker
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.Sample
import io.github.mrramdn.sevendy.SevendyApp
import io.github.mrramdn.sevendy.core.Agenda
import io.github.mrramdn.sevendy.core.Break
import io.github.mrramdn.sevendy.form.FormContract
import io.github.mrramdn.sevendy.form.FormRequest
import io.github.mrramdn.sevendy.form.FormResult
import io.github.mrramdn.sevendy.ui.BlockView
import io.github.mrramdn.sevendy.ui.toPicker
import io.github.mrramdn.sevendy.waitUntil
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

// What the tests of the timetable have in common.

private val app get() = RuntimeEnvironment.getApplication() as SevendyApp

val exams = Break(LocalDate.of(2027, 3, 1), LocalDate.of(2027, 3, 13))

fun agenda(): Agenda = runBlocking { app.store.agenda() }

fun fill(breaks: List<Break> = listOf(exams)) {
    Sample.fill(app)
    Sample.save(app) { agenda().withBreaks(breaks) }
}

fun open(): TimetableActivity {
    val screen = Robolectric.buildActivity(TimetableActivity::class.java).setup().get()
    waitUntil("something is shown") {
        screen.list.blocks().isNotEmpty() || screen.findViewById<View>(R.id.timetable_empty).isShown
    }
    return screen
}

val TimetableActivity.list: RecyclerView get() = findViewById(R.id.timetable_list)

fun idle() = shadowOf(Looper.getMainLooper()).idle()

fun View.blocks(): List<BlockView> = when (this) {
    is BlockView -> listOf(this)
    is ViewGroup -> (0 until childCount).flatMap { getChildAt(it).blocks() }
    else -> emptyList()
}

fun TimetableActivity.block(name: String): BlockView =
    list.blocks().first { it.contentDescription.startsWith(name) }

fun TimetableActivity.note(id: Int): String =
    findViewById<View>(id).findViewById<TextView>(R.id.option_note).text.toString()

fun TimetableActivity.words(id: Int): String = findViewById<TextView>(id).text.toString()

/** The button at the bottom that says [words]. */
fun TimetableActivity.button(words: String): View {
    val found = ArrayList<View>()
    findViewById<View>(R.id.timetable_actions).findViewsWithText(found, words, View.FIND_VIEWS_WITH_TEXT)
    return found.single { it is Button }
}

fun TimetableActivity.tap(words: String) {
    button(words).performClick()
    idle()
}

/** A tap on "Masa kuliah", and the question that comes when the term has gone on for some weeks. */
fun TimetableActivity.askAboutTerm(): AlertDialog {
    findViewById<View>(R.id.timetable_term).performClick()
    idle()
    return question()
}

fun TimetableActivity.question(): AlertDialog =
    (supportFragmentManager.findFragmentByTag(TermDialog.TAG) as DialogFragment).requireDialog() as AlertDialog

val AlertDialog.ways: List<String> get() = List(listView.count) { listView.getItemAtPosition(it).toString() }

fun AlertDialog.choose(words: String) {
    val place = ways.indexOf(words)
    listView.performItemClick(listView.getChildAt(place), place, place.toLong())
    idle()
}

/** The form that was opened, and what comes back from it. */
fun TimetableActivity.answer(change: (FormRequest) -> FormResult): FormRequest {
    val opened = shadowOf(this).nextStartedActivityForResult
    val request = FormContract.requestOf(opened.intent)
    shadowOf(this).receiveResult(opened.intent, Activity.RESULT_OK, FormContract.resultOf(change(request)))
    idle()
    return request
}

fun TimetableActivity.pick(from: LocalDate, to: LocalDate) = pick(Pair(from.toPicker(), to.toPicker()))

fun TimetableActivity.pick(day: LocalDate) = pick(day.toPicker())

private fun <T> TimetableActivity.pick(selection: T) {
    val picker = supportFragmentManager.fragments.filterIsInstance<MaterialDatePicker<*>>().single()
    val method = MaterialDatePicker::class.java.getDeclaredMethod("getDateSelector").apply { isAccessible = true }
    @Suppress("UNCHECKED_CAST")
    (method.invoke(picker) as DateSelector<T>).setSelection(checkNotNull(selection))
    picker.requireDialog().findViewById<View>(com.google.android.material.R.id.confirm_button).performClick()
    idle()
}
