package io.github.mrramdn.sevendy.course

import android.app.Activity
import android.content.Intent
import android.view.View
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.children
import androidx.core.view.descendants
import androidx.recyclerview.widget.RecyclerView
import io.github.mrramdn.sevendy.Pictures
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.SevendyApp
import io.github.mrramdn.sevendy.core.Agenda
import io.github.mrramdn.sevendy.core.Event
import io.github.mrramdn.sevendy.form.FormContract
import io.github.mrramdn.sevendy.form.FormRequest
import io.github.mrramdn.sevendy.form.FormResult
import io.github.mrramdn.sevendy.waitUntil
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController

// What the tests of the page of a course have in common.

private val app get() = RuntimeEnvironment.getApplication() as SevendyApp

fun agenda(): Agenda = runBlocking { app.store.agenda() }

fun session(course: String, day: LocalDate): Event = agenda().events.single { it.title == course && it.date == day }

fun startCourse(name: String): ActivityController<CourseActivity> {
    val id = agenda().timetable.classes.first { it.name == name }.id
    val screen = Robolectric.buildActivity(CourseActivity::class.java, CourseActivity.intent(app, id)).create()
    // On a phone the bars are there before the first drawing.
    val bars = Pictures.run { screen.get().insets() }
    ViewCompat.setOnApplyWindowInsetsListener(screen.get().window.decorView) { view, _ ->
        ViewCompat.onApplyWindowInsets(view, bars)
    }
    screen.start().postCreate(null).resume().visible()
    screen.get().waitUntilFilled()
    return screen
}

fun openCourse(name: String): CourseActivity = startCourse(name).get()

fun CourseActivity.waitUntilFilled() = waitUntil("the course is shown") { list.childCount > 0 }

val CourseActivity.list: RecyclerView get() = findViewById(R.id.course_list)

/** Everything that is written on the page, from top to bottom. */
fun CourseActivity.words(): List<String> =
    list.descendants.filterIsInstance<TextView>().filter { it.isShown }.map { it.text.toString() }.toList()

fun CourseActivity.square(date: String): TextView =
    list.children.filterIsInstance<SessionGrid>().single().children.map { it as TextView }.single { it.text == date }

fun CourseActivity.squares(): List<String> =
    list.children.filterIsInstance<SessionGrid>().single().children.map { (it as TextView).text.toString() }.toList()

fun View.state(): String = ViewCompat.getStateDescription(this).toString()

fun CourseActivity.tap(id: Int) = findViewById<View>(id).performClick()

fun Activity.said(): String? =
    window.decorView.findViewById<TextView>(com.google.android.material.R.id.snackbar_text)?.text?.toString()

fun Activity.undo() =
    window.decorView.findViewById<View>(com.google.android.material.R.id.snackbar_action).performClick()

/** The form that was opened, and what comes back from it. */
fun Activity.answerForm(change: (FormRequest) -> FormResult): FormRequest {
    var opened: Intent? = null
    waitUntil("the form is open") {
        opened = shadowOf(this).nextStartedActivityForResult?.intent
        opened != null
    }
    val request = FormContract.requestOf(checkNotNull(opened))
    shadowOf(this).receiveResult(opened, Activity.RESULT_OK, FormContract.resultOf(change(request)))
    return request
}
