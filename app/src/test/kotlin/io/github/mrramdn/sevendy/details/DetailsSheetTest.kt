package io.github.mrramdn.sevendy.details

import android.app.Activity
import android.app.NotificationManager
import android.content.Intent
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.view.children
import androidx.core.view.descendants
import androidx.lifecycle.ViewModelProvider
import io.github.mrramdn.sevendy.NO_APP
import io.github.mrramdn.sevendy.Pictures
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.Sample
import io.github.mrramdn.sevendy.SevendyApp
import io.github.mrramdn.sevendy.core.Agenda
import io.github.mrramdn.sevendy.core.Changed
import io.github.mrramdn.sevendy.core.Changes
import io.github.mrramdn.sevendy.core.Event
import io.github.mrramdn.sevendy.core.Quotes
import io.github.mrramdn.sevendy.core.State
import io.github.mrramdn.sevendy.data.Campus
import io.github.mrramdn.sevendy.form.FormContract
import io.github.mrramdn.sevendy.form.FormEnd
import io.github.mrramdn.sevendy.form.FormResult
import io.github.mrramdn.sevendy.form.Weekly
import io.github.mrramdn.sevendy.form.answer
import io.github.mrramdn.sevendy.main.MainActivity
import io.github.mrramdn.sevendy.main.MainViewModel
import io.github.mrramdn.sevendy.ui.whileSeen
import io.github.mrramdn.sevendy.waitForLine
import io.github.mrramdn.sevendy.waitUntil
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "in-rID-w390dp-h848dp-xhdpi")
class DetailsSheetTest {

    private val app = RuntimeEnvironment.getApplication() as SevendyApp

    @Before
    fun fill() = Sample.fill(app)

    private fun agenda(): Agenda = runBlocking { app.store.agenda() }

    private fun find(title: String, day: Int? = null): Event =
        agenda().events.first { it.title == title && (day == null || it.date.dayOfMonth == day) }

    private fun change(event: Event, new: Event) =
        Sample.save(app) { Changes(changed = listOf(Changed(event, new))) }

    private fun open(event: Event): MainActivity = start(event).get()

    private fun start(event: Event): ActivityController<MainActivity> {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        ViewModelProvider(controller.get())[MainViewModel::class.java].open(event.id)
        controller.get().waitUntilFilled()
        return controller
    }

    private fun MainActivity.waitUntilFilled() = waitUntil("the details are filled") {
        sheet()?.view?.findViewById<TextView>(R.id.details_title)?.text?.isNotEmpty() == true
    }

    private fun MainActivity.sheet(): DetailsSheet? =
        supportFragmentManager.findFragmentByTag(DetailsSheet.TAG) as? DetailsSheet

    private fun MainActivity.view(id: Int): View = checkNotNull(sheet()?.view?.findViewById(id))
    private fun MainActivity.text(id: Int): String = (view(id) as TextView).text.toString()
    private fun MainActivity.rows(): List<String> = (view(R.id.details_rows) as ViewGroup).descendants
        .filterIsInstance<TextView>().map { it.text.toString() }.toList()

    private fun MainActivity.waitUntilClosed() = waitUntil("the sheet is closed") { sheet() == null }

    /** Moved from Monday to Friday by a message, as in the drawing. */
    private fun moveClass(): Event {
        val session = find("Basis Data", 11)
        change(
            session,
            session.copy(
                date = LocalDate.of(2027, 1, 15), start = LocalTime.of(13, 0), end = LocalTime.of(14, 40),
                message = "info: kelas Basis Data hari Senin ini pindah ke Jumat jam 13.00, ruangan tetap",
                quotes = Quotes(title = "Basis Data", date = "Jumat", time = "jam 13.00", old = "hari Senin ini"),
            ),
        )
        return find("Basis Data", 15)
    }

    @Test
    fun `a class as every week`() {
        val activity = open(find("Basis Data", 11))
        Pictures.save(activity, "details-class-light")

        assertEquals("Senin 11 Januari", activity.text(R.id.details_date))
        assertEquals("13.20 sampai 15.00", activity.text(R.id.details_hours))
        assertTrue(activity.rows().toString(), activity.rows().contains("Setiap Senin"))
        assertEquals("Tandai batal", activity.text(R.id.details_action))
    }

    @Test
    fun `an exam from a message`() {
        app.choices.campus = Campus("Kampus Viktor", -6.3461, 106.6917)
        Pictures.save(open(find("Ujian praktikum Jarkom")), "details-exam-light")
    }

    @Test
    @Config(qualifiers = "+night")
    fun `an exam in the dark`() = Pictures.save(open(find("Ujian praktikum Jarkom")), "details-exam-dark")

    @Test
    fun `an exam with large text`() {
        RuntimeEnvironment.setFontScale(2f)
        Pictures.save(open(find("Ujian praktikum Jarkom")), "details-exam-large")
    }

    @Test
    fun `a moved class goes back to its ordinary day`() {
        val activity = open(moveClass())
        Pictures.save(activity, "details-moved-light")
        assertTrue(activity.rows().contains("Senin 11 Januari, 13.20"))
        assertEquals("Kembalikan ke jadwal biasa", activity.text(R.id.details_action))

        activity.view(R.id.details_action).performClick()
        activity.waitUntilClosed()
        waitUntil("the class is back") { find("Basis Data", 11).date == LocalDate.of(2027, 1, 11) }
        waitUntil("it can be taken back") {
            activity.window.decorView.findViewById<View>(com.google.android.material.R.id.snackbar_action) != null
        }
        Pictures.save(activity, "details-said-light")
        assertEquals("Sudah kembali ke jadwal biasa", activity.said())
    }

    @Test
    @Config(qualifiers = "in-rID-w915dp-h412dp-land-xhdpi")
    fun `a moved class on a phone that lies on its side`() = Pictures.save(open(moveClass()), "details-moved-side")

    @Test
    fun `a moved class with large text`() {
        RuntimeEnvironment.setFontScale(2f)
        Pictures.save(open(moveClass()), "details-moved-large")
    }

    @Test
    @Config(qualifiers = "in-rID-w360dp-h640dp-xhdpi")
    fun `everything at once on a small phone`() {
        val moved = moveClass()
        change(
            moved,
            moved.copy(
                bring = listOf("laptop", "KTM", "kalkulator"),
                note = "Kelompok 3 presentasi lebih dulu, siapkan salindia.",
                message = "Kelas basdat jumat jadi jam 13.00 ya, bawa laptop, KTM, sama kalkulator",
                quotes = Quotes(title = "Kelas basdat", bring = "bawa laptop, KTM, sama kalkulator"),
            ),
        )
        val activity = open(find("Basis Data", 15))
        Pictures.save(activity, "details-long-small")
        val scroll = activity.view(R.id.details_rows).parent.parent as View
        scroll.scrollBy(0, 10_000)
        Pictures.save(activity, "details-long-small-end")
    }

    @Test
    fun `a cancelled entry says so in words`() {
        val exam = find("Ujian praktikum Jarkom")
        Sample.save(app) { app.store.agenda().cancelling(exam) }
        val activity = open(find("Ujian praktikum Jarkom"))
        Pictures.save(activity, "details-cancelled-light")
        assertEquals("Batal", activity.text(R.id.details_state))
        assertEquals("Tidak jadi batal", activity.text(R.id.details_action))

        activity.view(R.id.details_action).performClick()
        activity.waitUntilClosed()
        waitUntil("it is held again") { find("Ujian praktikum Jarkom").state == State.ACTIVE }
    }

    @Test
    fun `an entry that is over says so in words`() {
        val exam = find("Ujian praktikum Jarkom")
        val over = exam.copy(date = Sample.now.toLocalDate(), start = LocalTime.of(8, 0), end = LocalTime.of(9, 0))
        change(exam, over)
        assertEquals("Sudah lewat", open(over).text(R.id.details_state))
        assertEquals("", open(find("Rapat himpunan")).text(R.id.details_state))
    }

    @Test
    fun `a deadline is ticked off`() {
        val activity = open(find("Laporan praktikum"))
        Pictures.save(activity, "details-deadline-light")
        assertEquals("Paling telat 23.59", activity.text(R.id.details_hours))
        assertTrue(activity.rows().contains("Jaringan Komputer"))

        activity.view(R.id.details_action).performClick()
        activity.waitUntilClosed()
        waitUntil("it is done") { find("Laporan praktikum").state == State.DONE }
    }

    @Test
    fun `a link opens in another app`() {
        val meeting = find("Rapat himpunan")
        change(meeting, meeting.copy(place = "", link = "https://zoom.us/j/9812345", note = "Kamera menyala."))
        val activity = open(find("Rapat himpunan"))
        Pictures.save(activity, "details-link-light")
        assertEquals("Online", activity.text(R.id.details_place))
        val link = (activity.view(R.id.details_rows) as ViewGroup).descendants.first { it.hasOnClickListeners() }
        link.performClick()

        assertEquals("https://zoom.us/j/9812345", shadowOf(activity).nextStartedActivity.dataString)
    }

    @Test
    fun `without an app for a map it says so, and the row still works`() {
        shadowOf(app).checkActivities(true)
        val activity = open(find("Kerja kelompok IMK"))
        Pictures.save(activity, "details-route-light")
        val rows = activity.view(R.id.details_rows)
        val route = (rows as ViewGroup).children
            .single { it.findViewById<TextView>(R.id.details_row_value).text == "Buka rute" }
        route.performClick()
        waitForLine(rows, NO_APP)
        Pictures.save(activity, "details-no-map-light")

        shadowOf(app).checkActivities(false)
        repeat(2) { route.performClick() }
        assertEquals("geo:0,0?q=Perpustakaan", shadowOf(activity).nextStartedActivity.dataString)
        assertNull(shadowOf(activity).nextStartedActivity)
    }

    @Test
    fun `the form gets the entry, and what comes back is saved`() {
        val activity = open(find("Rapat himpunan"))
        activity.view(R.id.details_change).performClick()
        val intent = shadowOf(activity).nextStartedActivityForResult.intent
        val request = FormContract.requestOf(intent)
        assertEquals("Rapat himpunan", request.form.title)
        assertEquals(Weekly.NEVER, request.weekly)
        assertFalse(request.isNew)
        assertNotNull(request.delete)

        activity.answer(intent, request.answer(request.form.copy(title = "Rapat besar")))
        activity.waitUntilClosed()
        waitUntil("it is saved") { agenda().events.any { it.title == "Rapat besar" } }
    }

    @Test
    fun `what a message changes while the form is open stays`() {
        val meeting = find("Rapat himpunan")
        val activity = open(meeting)
        activity.view(R.id.details_change).performClick()
        val intent = shadowOf(activity).nextStartedActivityForResult.intent
        change(meeting, meeting.copy(date = LocalDate.of(2027, 1, 14), message = "rapat himpunan jadi Kamis"))

        val request = FormContract.requestOf(intent)
        activity.answer(intent, request.answer(request.form.copy(place = "Aula")))
        waitUntil("both are saved") {
            find("Rapat himpunan").let { it.place == "Aula" && it.date == LocalDate.of(2027, 1, 14) }
        }
    }

    @Test
    fun `what was typed for an entry that is gone by now is not dropped without a word`() {
        val meeting = find("Rapat himpunan")
        val activity = open(meeting)
        activity.view(R.id.details_change).performClick()
        val intent = shadowOf(activity).nextStartedActivityForResult.intent
        Sample.save(app) { Changes(removed = listOf(meeting)) }

        val request = FormContract.requestOf(intent)
        activity.answer(intent, request.answer(request.form.copy(place = "Aula")))
        waitUntil("it says that the entry is gone") { activity.said() == "Jadwal itu sudah dihapus." }
    }

    private fun Activity.said(): String? =
        window.decorView.findViewById<TextView>(com.google.android.material.R.id.snackbar_text)?.text?.toString()

    @Test
    fun `an edit by hand does not give the message another day`() {
        val exam = find("Ujian praktikum Jarkom")
        app.now = { Sample.now.plusDays(2) }
        change(exam, exam.copy(place = "Lab 2"))
        val activity = open(find("Ujian praktikum Jarkom"))
        assertEquals("Dari pesan", activity.text(R.id.details_message_name))
    }

    @Test
    fun `it promises no hours when one kind of reminder is off`() {
        val notifications = app.getSystemService(NotificationManager::class.java)
        val evening = notifications.getNotificationChannel("evening")
        evening.importance = NotificationManager.IMPORTANCE_NONE
        notifications.createNotificationChannel(evening)
        val activity = open(find("Ujian praktikum Jarkom"))
        Pictures.save(activity, "details-channel-off-light")
        assertTrue(app.getString(R.string.one_kind_off) in activity.rows())
        assertFalse("Kamis 19.00 dan Jumat 09.00" in activity.rows())
    }

    @Test
    fun `it says so when no reminder can come`() {
        shadowOf(app.getSystemService(NotificationManager::class.java)).setNotificationsEnabled(false)
        val activity = open(find("Rapat himpunan"))
        assertTrue("Belum menyala, notifikasi Sevendy masih mati" in activity.rows())
    }

    @Test
    fun `the form can delete an entry, but not one session of a class`() {
        val activity = open(find("Rapat himpunan"))
        activity.view(R.id.details_change).performClick()
        val intent = shadowOf(activity).nextStartedActivityForResult.intent
        activity.answer(intent, FormContract.requestOf(intent).answer(end = FormEnd.DELETE))
        activity.waitUntilClosed()
        waitUntil("it is gone") { agenda().events.none { it.title == "Rapat himpunan" } }

        val other = open(find("Basis Data", 11))
        other.view(R.id.details_change).performClick()
        val request = FormContract.requestOf(shadowOf(other).nextStartedActivityForResult.intent)
        assertEquals(Weekly.SESSION, request.weekly)
        assertNull(request.delete)
    }

    private fun Activity.answer(request: Intent, result: FormResult) =
        shadowOf(this).receiveResult(request, Activity.RESULT_OK, FormContract.resultOf(result))

    @Test
    fun `the phone is turned while the form is open`() {
        val controller = start(find("Rapat himpunan"))
        controller.get().view(R.id.details_change).performClick()
        val started = shadowOf(controller.get()).nextStartedActivityForResult

        val turned = controller.recreate().get()
        turned.waitUntilFilled()
        val request = FormContract.requestOf(started.intent)
        val answer = request.answer(request.form.copy(title = "Rapat besar"))
        turned.activityResultRegistry
            .dispatchResult(started.requestCode, Activity.RESULT_OK, FormContract.resultOf(answer))

        turned.waitUntilClosed()
        waitUntil("it is saved") { agenda().events.any { it.title == "Rapat besar" } }
    }

    @Test
    fun `a double tap does it once`() {
        val controller = start(find("Laporan praktikum"))
        val activity = controller.get()
        val said = mutableListOf<Int>()
        activity.whileSeen(ViewModelProvider(activity)[MainViewModel::class.java].said) { said += it.text }
        val button = activity.view(R.id.details_action)
        button.performClick()
        button.performClick()

        activity.waitUntilClosed()
        waitUntil("it is done") { find("Laporan praktikum").state == State.DONE }
        repeat(20) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5) }
        assertFalse(said.toString(), R.string.changed_elsewhere in said)
    }

    @Test
    fun `the form opens once`() {
        val controller = start(find("Rapat himpunan"))
        val change = controller.get().view(R.id.details_change)
        change.performClick()
        change.performClick()

        val shadow = shadowOf(controller.get())
        assertNotNull(shadow.nextStartedActivityForResult)
        assertNull(shadow.nextStartedActivityForResult)
    }

    @Test
    fun `the sheet closes when its entry disappears`() {
        val event = find("Rapat himpunan")
        val activity = open(event)
        Sample.save(app) { Changes(removed = listOf(event)) }

        activity.waitUntilClosed()
    }
}
