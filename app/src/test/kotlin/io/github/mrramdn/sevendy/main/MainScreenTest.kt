package io.github.mrramdn.sevendy.main

import android.app.NotificationManager
import android.content.Intent
import android.os.Looper
import android.provider.Settings
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.ListView
import android.widget.TextView
import androidx.core.view.children
import androidx.core.view.descendants
import androidx.core.view.isVisible
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.RecyclerView
import io.github.mrramdn.sevendy.NO_APP
import io.github.mrramdn.sevendy.Pictures
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.Sample
import io.github.mrramdn.sevendy.SevendyApp
import io.github.mrramdn.sevendy.core.Changed
import io.github.mrramdn.sevendy.core.Changes
import io.github.mrramdn.sevendy.core.Event
import io.github.mrramdn.sevendy.core.EventForm
import io.github.mrramdn.sevendy.core.Kind
import io.github.mrramdn.sevendy.core.State
import io.github.mrramdn.sevendy.details.DetailsSheet
import io.github.mrramdn.sevendy.ui.DayAdapter
import io.github.mrramdn.sevendy.ui.DayRow
import io.github.mrramdn.sevendy.waitForLine
import io.github.mrramdn.sevendy.waitUntil
import io.github.mrramdn.sevendy.widget.WidgetActivity
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalTime
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "in-rID-w390dp-h848dp-xhdpi")
class MainScreenTest {

    private val app = RuntimeEnvironment.getApplication() as SevendyApp

    private fun open(place: Place = Place.AGENDA): MainActivity = openAt(place).apply { list() }

    @Test
    fun `the days`() {
        Sample.fill(app)
        Pictures.save(open(), "days-light")
    }

    @Test
    @Config(qualifiers = "+night")
    fun `the days in the dark`() {
        Sample.fill(app)
        Pictures.save(open(), "days-dark")
    }

    @Test
    fun `the days with large text`() {
        RuntimeEnvironment.setFontScale(2f)
        Sample.fill(app)
        Pictures.save(open(), "days-large")
    }

    @Test
    @Config(qualifiers = "in-rID-w848dp-h390dp-land-xhdpi")
    fun `the days on a phone on its side`() {
        Sample.fill(app)
        Pictures.save(open(), "days-land")
    }

    @Test
    fun `a class with another hour or room says what it was`() {
        Sample.fill(app)
        for ((course, change) in mapOf<String, Event.() -> Event>(
            "Basis Data" to { copy(place = "Ruang 512") },
            "Jaringan Komputer" to { copy(start = LocalTime.of(9, 0), end = LocalTime.of(10, 40), place = "Lab 3B") },
        )) {
            Sample.save(app) {
                val session = app.store.agenda().events.first { it.title == course }
                Changes(changed = listOf(Changed(session, session.change())))
            }
        }
        val activity = open()
        Pictures.save(activity, "days-changed-light")
        val days = activity.supportFragmentManager.findFragmentById(R.id.content)?.view as RecyclerView
        val said = days.children.mapNotNull { it.findViewById<TextView>(R.id.block_extra) }.filter { it.isVisible }
        val expected = listOf(
            "Selesai 28 menit lagi", "Mulai 2 jam 48 menit lagi\nTadinya Ruang 401", "Tadinya 07.20, Ruang 512",
        )
        assertEquals(expected, said.map { it.text.toString() }.take(expected.size).toList())
    }

    @Test
    fun `a class with only another end, or with its first room, says so too`() {
        Sample.fill(app)
        val ethics = EventForm(
            kind = Kind.CLASS, title = "Etika", start = LocalTime.of(15, 20), end = LocalTime.of(17, 0),
            isWeekly = true, weekdays = setOf(DayOfWeek.MONDAY),
        )
        Sample.save(app) { app.store.agenda().adding(ethics, Sample.now.toLocalDate()) }
        for ((course, change) in mapOf<String, Event.() -> Event>(
            "Basis Data" to { copy(end = LocalTime.of(15, 10)) },
            "Etika" to { copy(place = "Ruang 101") },
        )) {
            Sample.save(app) {
                val session = app.store.agenda().events.first { it.title == course }
                Changes(changed = listOf(Changed(session, session.change())))
            }
        }
        val activity = open()
        Pictures.save(activity, "days-changed-end-light")
        val days = activity.supportFragmentManager.findFragmentById(R.id.content)?.view as RecyclerView
        val spoken = days.children.mapNotNull { it.findViewById<View>(R.id.row_block)?.contentDescription?.toString() }
        val expected = listOf(
            "Basis Data, 13.20 sampai 15.10, Ruang 401, Mulai 2 jam 48 menit lagi, Tadinya sampai 15.00",
            "Etika, 15.20 sampai 17.00, Ruang 101, Tadinya tanpa ruang",
        )
        assertEquals(expected, spoken.drop(1).take(expected.size).toList())
    }

    @Test
    @Config(qualifiers = "w320dp-h568dp-xhdpi")
    fun `what is left out under Selanjutnya can be read on the smallest phone with large text`() {
        RuntimeEnvironment.setFontScale(2f)
        Sample.fill(app)
        val activity = open()
        // Before scrolling, because only the picture brings the bars of the phone, and they take room.
        Pictures.save(activity, "days-later-smallest-large")
        val days = activity.supportFragmentManager.findFragmentById(R.id.content)?.view as RecyclerView
        val rows = (days.adapter as DayAdapter).currentList
        days.scrollToPosition(rows.indexOfFirst { it is DayRow.Later })
        waitUntil("the note is there") { activity.findViewById<View>(R.id.later_note)?.isShown == true }
        val note = activity.findViewById<TextView>(R.id.later_note)
        assertEquals("Kelas dan acara mingguan tidak ditulis lagi di sini.", note.text.toString())
        Pictures.save(activity, "days-later-smallest-large")
    }

    @Test
    fun `two quick taps open one screen`() {
        Sample.fill(app)
        val activity = open()
        val write = activity.findViewById<View>(R.id.write)
        write.performClick()
        write.performClick()
        activity.findViewById<View>(R.id.paste).performClick()
        assertNotNull(shadowOf(activity).nextStartedActivity)
        assertNull(shadowOf(activity).nextStartedActivity)
    }

    @Test
    fun `the widgets are in the menu between the timetable and the settings`() {
        Sample.fillMidterm(app)
        val screen = open(Place.HOME)
        screen.findViewById<View>(R.id.more).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        val menu = shadowOf(app).latestPopupWindow.contentView.let { it as ViewGroup }.descendants
            .plus(shadowOf(app).latestPopupWindow.contentView).filterIsInstance<ListView>().first()
        val items = (0 until menu.count).map { (menu.getItemAtPosition(it) as MenuItem).title.toString() }
        assertEquals(listOf("Atur jadwal kuliah", "Widget", "Pengaturan"), items)
        menu.performItemClick(menu.getChildAt(1), 1, menu.getItemIdAtPosition(1))
        assertEquals(WidgetActivity::class.java.name, shadowOf(app).nextStartedActivity.component?.className)
    }

    @Test
    fun `it says that there are no reminders until the user does not want them`() {
        shadowOf(app.getSystemService(NotificationManager::class.java)).setNotificationsEnabled(false)
        Sample.fill(app)
        val activity = open(Place.HOME)
        waitUntil("the note is there") { activity.findViewById<View>(R.id.reminders_leave_off) != null }
        Pictures.save(activity, "home-no-reminders-light")
        activity.findViewById<View>(R.id.reminders_leave_off).performClick()
        waitUntil("the note is gone") { activity.findViewById<View>(R.id.reminders_leave_off) == null }
        assertTrue(app.choices.wantsNoReminders)
    }

    @Test
    fun `it does not ask for reminders when the user switched off only one kind`() {
        val notifications = app.getSystemService(NotificationManager::class.java)
        val evening = notifications.getNotificationChannel("evening")
        evening.importance = NotificationManager.IMPORTANCE_NONE
        notifications.createNotificationChannel(evening)
        Sample.fill(app)
        val model = ViewModelProvider(open(Place.HOME))[MainViewModel::class.java]
        assertFalse(model.homeState.value.areRemindersOff)
    }

    private fun openWithBothKindsOff(): MainActivity {
        val notifications = app.getSystemService(NotificationManager::class.java)
        for (channel in notifications.notificationChannels) {
            channel.importance = NotificationManager.IMPORTANCE_NONE
            notifications.createNotificationChannel(channel)
        }
        Sample.fill(app)
        val activity = open(Place.HOME)
        waitUntil("the note is there") { activity.findViewById<View>(R.id.reminders_turn_on) != null }
        return activity
    }

    @Test
    fun `it asks for reminders when the user switched off both kinds, and opens the page for that`() {
        val activity = openWithBothKindsOff()
        // Twice, because a finger can tap twice before the other screen is in sight. Also next to it.
        repeat(2) { activity.findViewById<View>(R.id.reminders_turn_on).performClick() }
        activity.findViewById<View>(R.id.paste).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, shadowOf(activity).nextStartedActivity?.action)
        assertNull(shadowOf(activity).nextStartedActivity)
    }

    @Test
    fun `on a phone without the page for reminders it says so, and the button still works`() {
        val activity = openWithBothKindsOff()
        shadowOf(app).checkActivities(true)
        activity.findViewById<View>(R.id.reminders_turn_on).performClick()
        waitForLine(activity.window.decorView, NO_APP)
        Pictures.save(activity, "home-no-page-light")
        assertFalse(activity.isFinishing)

        shadowOf(app).checkActivities(false)
        activity.findViewById<View>(R.id.reminders_turn_on).performClick()
        assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, shadowOf(activity).nextStartedActivity?.action)
    }

    /** The title of [range] on the day after, in an app that was only out of sight. */
    private fun titleAfter(days: Long, range: Int): String {
        Sample.fill(app)
        val screen = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = screen.get()
        activity.tap(Place.AGENDA)
        activity.findViewById<View>(range).performClick()
        waitUntil("the arrows are there") { activity.findViewById<View>(R.id.next).isVisible }
        screen.pause().stop()
        app.now = { Sample.now.plusDays(days) }
        screen.restart().start().resume()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(1))
        val title = activity.findViewById<TextView>(R.id.title).text.toString()
        assertFalse(activity.findViewById<View>(R.id.back_to_now).isVisible)
        return title
    }

    @Test
    fun `an app that stayed open goes along to the next week and month`() {
        assertEquals("11–16 Jan", titleAfter(days = 7, R.id.range_week))
        assertEquals("Februari", titleAfter(days = 28, R.id.range_month))
    }

    private fun begin(intent: Intent) = Robolectric.buildActivity(MainActivity::class.java, intent)

    @Test
    fun `an entry is opened by a reminder, but not once more from the recent apps`() {
        Sample.fill(app)
        val reminder = MainActivity.intent(app, eventId = 1)
        val opened = begin(reminder).setup().get()
        waitUntil("the entry is open") { opened.supportFragmentManager.findFragmentByTag(DetailsSheet.TAG) != null }

        val later = begin(Intent(reminder).addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)).setup().get()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        assertNull(later.supportFragmentManager.findFragmentByTag(DetailsSheet.TAG))
    }

    @Test
    fun `the icon never puts a second agenda above what is open, and a reminder does`() {
        for ((intent, isLeft) in listOf(MainActivity.intent(app) to true, MainActivity.intent(app, 1) to false)) {
            val agenda = begin(intent)
            shadowOf(agenda.get()).setIsTaskRoot(false)
            agenda.create()
            assertEquals(isLeft, agenda.get().isFinishing)
        }
        // For Android they are only two different things when more than the number in it differs.
        assertFalse(MainActivity.intent(app).filterEquals(MainActivity.intent(app, 1)))
        assertFalse(MainActivity.intent(app, 2).filterEquals(MainActivity.intent(app, 1)))
    }

    @Test
    fun `an entry that was saved while the agenda was out of sight can be opened`() {
        val model = MainViewModel(app, SavedStateHandle())
        val screen = MainScope()
        screen.launch { model.agenda.collect {} }
        waitUntil("the agenda is read") { model.agenda.value != null }
        screen.cancel()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(1))

        val exam = Event(title = "UTS PBO", date = Sample.now.toLocalDate().plusDays(1))
        val id = Sample.save(app) { Changes(added = listOf(exam)) }.events.single().id
        val answers = mutableListOf<Any>()
        val again = MainScope()
        again.launch { model.toOpen.collect { answers.add(it) } }
        again.launch { model.said.collect { answers.add(it) } }
        model.open(id)
        waitUntil("there is an answer") { answers.isNotEmpty() }
        again.cancel()
        assertEquals(listOf<Any>(id), answers)
    }

    /** What the model says while [act] runs. */
    private fun saidBy(model: MainViewModel, act: () -> Unit): List<Int> {
        val said = mutableListOf<Int>()
        val screen = MainScope()
        screen.launch { model.said.collect { said += it.text } }
        act()
        waitUntil("there is an answer") { said.isNotEmpty() }
        repeat(20) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5) }
        screen.cancel()
        return said
    }

    @Test
    fun `two quick taps on the round check do it once`() {
        Sample.fill(app)
        val model = MainViewModel(app, SavedStateHandle())
        fun report() = runBlocking { app.store.agenda() }.events.single { it.title == "Laporan praktikum" }
        val open = report()
        assertEquals(listOf(R.string.finished), saidBy(model) { repeat(2) { model.finish(open) } })
        val done = report()
        assertEquals(State.DONE, done.state)
        assertEquals(listOf(R.string.reopened), saidBy(model) { repeat(2) { model.reopen(done) } })
        assertEquals(State.ACTIVE, report().state)
    }

    @Test
    fun `there is time to read and reach Urungkan`() {
        Sample.fill(app)
        val activity = open()
        val report = runBlocking { app.store.agenda() }.events.single { it.title == "Laporan praktikum" }
        ViewModelProvider(activity)[MainViewModel::class.java].finish(report)
        waitForLine(activity.window.decorView, "Ditandai selesai")
        fun undo() = activity.findViewById<View>(com.google.android.material.R.id.snackbar_action)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(7))
        assertTrue(undo()?.isShown == true)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(3))
        assertFalse(undo()?.isShown == true)
    }
}
