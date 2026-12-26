package io.github.mrramdn.sevendy.form

import android.os.Bundle
import android.os.Looper
import android.view.View
import android.widget.AutoCompleteTextView
import android.widget.EditText
import android.widget.TextView
import com.google.android.material.datepicker.DateSelector
import com.google.android.material.datepicker.MaterialDatePicker
import com.google.android.material.textfield.TextInputLayout
import com.google.android.material.timepicker.MaterialTimePicker
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.core.EventForm
import io.github.mrramdn.sevendy.core.Kind
import io.github.mrramdn.sevendy.ui.toPicker
import io.github.mrramdn.sevendy.waitUntil
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertTrue
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController

// What the tests of the form have in common: a few filled in forms, and what a finger does.

val meeting = EventForm(
    title = "Rapat himpunan", date = LocalDate.of(2027, 1, 13), start = LocalTime.of(19, 0), place = "Zoom",
)
val twoClasses = EventForm(
    kind = Kind.CLASS, title = "Kalkulus", start = LocalTime.of(15, 20), end = LocalTime.of(17, 0),
    place = "Ruang 420", isWeekly = true, weekdays = setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY), color = 4,
)
val exam = EventForm(
    kind = Kind.EXAM, course = "Jarkom", title = "Ujian praktikum Jarkom", date = LocalDate.of(2027, 1, 5),
    start = LocalTime.of(8, 0), end = LocalTime.of(10, 0), place = "Lab 3B", bring = "laptop, KTM",
    link = "https://forms.gle/jarkom", note = "Datang 15 menit lebih awal, duduk sesuai nomor absen.",
)
val newClass = FormRequest(
    EventForm(kind = Kind.CLASS, isWeekly = true), R.string.timetable_add, Weekly.ALWAYS, hasMore = true,
)

/** What the form gives back when [form] was filled in. */
fun FormRequest.answer(form: EventForm = this.form, end: FormEnd = FormEnd.SAVE) = FormResult(form, end, this.form)

fun start(request: FormRequest): ActivityController<FormActivity> {
    val intent = FormContract().createIntent(RuntimeEnvironment.getApplication(), request)
    val screen = Robolectric.buildActivity(FormActivity::class.java, intent).setup()
    // The names in the timetable come together with the agenda, and with that everything else.
    waitUntil("the agenda is there") { screen.get().courses().isNotEmpty() }
    return screen
}

/** The system stopped the app while another one was in front, and the user comes back. */
fun restarted(screen: ActivityController<FormActivity>): FormActivity {
    val state = Bundle()
    screen.pause().stop().saveInstanceState(state).destroy()
    return Robolectric.buildActivity(FormActivity::class.java, screen.intent).setup(state).get().also { idle() }
}

fun open(request: FormRequest): FormActivity = start(request).get()

fun FormActivity.courses(): List<String> {
    val adapter = (input(R.id.form_course) as AutoCompleteTextView).adapter ?: return emptyList()
    return (0 until adapter.count).map { adapter.getItem(it).toString() }
}

fun FormActivity.field(id: Int): TextInputLayout = findViewById(id)
fun FormActivity.input(id: Int): EditText = checkNotNull(field(id).editText)
fun FormActivity.typed(id: Int): String = input(id).text.toString()

fun FormActivity.type(id: Int, words: String) {
    input(id).setText(words)
    idle()
}

fun FormActivity.tap(id: Int) {
    assertTrue(findViewById<View>(id).performClick())
    idle()
}

fun FormActivity.tapDay(name: String) {
    val days = ArrayList<View>()
    findViewById<View>(R.id.form_weekdays).findViewsWithText(days, name, View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION)
    days.single().performClick()
    idle()
}

fun idle() = shadowOf(Looper.getMainLooper()).idle()

fun FormActivity.words(id: Int): String = findViewById<TextView>(id).text.toString()
fun FormActivity.isShown(id: Int): Boolean = findViewById<View>(id).isShown

fun FormActivity.result(): FormResult? =
    FormContract().parseResult(shadowOf(this).resultCode, shadowOf(this).resultIntent)

fun FormActivity.pickDay(day: LocalDate) {
    input(R.id.form_date).performClick()
    idle()
    val picker = supportFragmentManager.fragments.last() as MaterialDatePicker<*>
    // The days of the calendar are only drawn for the month in sight, so the choice is made behind it.
    val method = MaterialDatePicker::class.java.getDeclaredMethod("getDateSelector").apply { isAccessible = true }
    @Suppress("UNCHECKED_CAST")
    (method.invoke(picker) as DateSelector<Long>).setSelection(day.toPicker())
    picker.requireDialog().findViewById<View>(com.google.android.material.R.id.confirm_button).performClick()
    idle()
}

fun FormActivity.pickHour(id: Int, hour: Int, minute: Int) {
    input(id).performClick()
    idle()
    val picker = supportFragmentManager.fragments.last() as MaterialTimePicker
    picker.hour = hour
    picker.minute = minute
    picker.requireDialog().findViewById<View>(com.google.android.material.R.id.material_timepicker_ok_button)
        .performClick()
    idle()
}
