package io.github.mrramdn.sevendy.sheet

import android.app.NotificationManager
import android.os.Looper
import io.github.mrramdn.sevendy.Pictures
import io.github.mrramdn.sevendy.Sample
import io.github.mrramdn.sevendy.core.Kind
import io.github.mrramdn.sevendy.core.SaidDate
import io.github.mrramdn.sevendy.net.Reason
import io.github.mrramdn.sevendy.waitUntil
import java.time.Duration
import kotlinx.coroutines.awaitCancellation
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val CAPTION = "Jangan lupa, KTM wajib dibawa"

/** Draws every state of the sheet, to look at them after a change. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "in-rID-w390dp-h848dp-xhdpi")
class SheetPicturesTest {

    private val sheet = SheetOnScreen()

    private fun save(name: String) = Pictures.save(sheet.activity, "sheet-$name")

    private fun twoEntries() {
        sheet.fillTimetable()
        sheet.finds(Messages.replacement, Messages.report)
        sheet.share(Messages.TWO)
    }

    @Test
    fun consent() {
        sheet.share(Messages.TWO)
        save("consent-light")
    }

    @Test
    @Config(qualifiers = "+night")
    fun `consent in the dark`() {
        sheet.share(Messages.TWO)
        save("consent-dark")
    }

    @Test
    @Config(qualifiers = "in-rID-w848dp-h390dp-land-xhdpi")
    fun `two entries on a phone on its side`() {
        twoEntries()
        save("two-land")
    }

    @Test
    fun `consent with large text`() {
        RuntimeEnvironment.setFontScale(2f)
        sheet.share(Messages.TWO)
        save("consent-large")
    }

    @Test
    fun `consent for a picture`() {
        sheet.sharePicture(Messages.photo())
        save("consent-picture-light")
    }

    @Test
    fun reading() {
        sheet.agree()
        sheet.app.send = { awaitCancellation() }
        sheet.share(Messages.TWO)
        // The moving part of the line is not in the picture: Robolectric runs an endless animation once, to its end.
        save("reading-light")
    }

    @Test
    fun `reading when the phone asks for less movement`() {
        sheet.askForLessMovement()
        sheet.agree()
        sheet.app.send = { awaitCancellation() }
        sheet.share(Messages.TWO)
        save("reading-still-light")
    }

    @Test
    fun `two new entries`() {
        twoEntries()
        save("two-light")
    }

    @Test
    @Config(qualifiers = "+night")
    fun `two new entries in the dark`() {
        twoEntries()
        save("two-dark")
    }

    @Test
    fun `two new entries with large text`() {
        RuntimeEnvironment.setFontScale(2f)
        twoEntries()
        save("two-large")
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-xhdpi")
    fun `two new entries on a small phone`() {
        twoEntries()
        save("two-small")
    }

    private fun dayToChoose() {
        sheet.fillTimetable()
        sheet.finds(Messages.exam)
        sheet.share(Messages.WHICH_DAY)
    }

    @Test
    fun `a day to choose`() {
        dayToChoose()
        save("day-light")
    }

    @Test
    @Config(qualifiers = "+night")
    fun `a day to choose in the dark`() {
        dayToChoose()
        save("day-dark")
    }

    @Test
    fun `a day to choose with large text`() {
        RuntimeEnvironment.setFontScale(2f)
        dayToChoose()
        save("day-large")
    }

    @Test
    fun `a class that moves`() {
        sheet.fillTimetable()
        sheet.finds(Messages.moved)
        sheet.share(Messages.MOVES)
        save("moved-light")
    }

    @Test
    fun `a class that moves for good`() {
        sheet.fillTimetable()
        sheet.finds(Messages.moved)
        sheet.share(Messages.MOVES)
        sheet.tap("Seterusnya")
        waitUntil("it is for good") { sheet.title.contains("mingguan") }
        save("moved-for-good-light")
    }

    @Test
    fun `a class that changes for good, but not next week`() {
        sheet.fillTimetable()
        sheet.finds(Messages.fromNowOn, Messages.stillNextWeek)
        sheet.share(Messages.EXCEPT_NEXT_WEEK)
        save("for-good-except-light")
        sheet.tapMain()
        waitUntil("it is saved") { sheet.title == "Tersimpan" }
        save("for-good-except-saved-light")
    }

    @Test
    fun `a message with everything in it`() {
        Sample.fill(sheet.app)
        sheet.finds(Messages.cancelled, Messages.moved, Messages.exam, Messages.report, Messages.replacement)
        sheet.share("${Messages.CANCELLED}. ${Messages.MOVES}. ${Messages.WHICH_DAY}. ${Messages.TWO}")
        save("all-light")
    }

    @Test
    fun `seven weekly classes`() {
        sheet.finds(*Messages.timetable.toTypedArray(), inPicture = Messages.timetableText)
        sheet.sharePicture(Messages.photo())
        save("classes-light")
        sheet.tap("Simpan 7 kelas")
        waitUntil("they are saved") { sheet.state is SheetState.Saved && sheet.title == "Tersimpan" }
        save("classes-saved-light")
    }

    @Test
    fun `seven weekly classes with large text`() {
        RuntimeEnvironment.setFontScale(2f)
        sheet.finds(*Messages.timetable.toTypedArray(), inPicture = Messages.timetableText)
        sheet.sharePicture(Messages.photo())
        save("classes-large")
    }

    @Test
    fun saved() {
        twoEntries()
        sheet.tap("Simpan 2 jadwal")
        waitUntil("it is saved") { sheet.title == "Tersimpan" }
        save("saved-light")
    }

    @Test
    fun offline() {
        sheet.fails(Reason.OFFLINE)
        sheet.share(Messages.TWO)
        save("offline-light")
    }

    @Test
    @Config(qualifiers = "+night")
    fun `offline in the dark`() {
        sheet.fails(Reason.OFFLINE)
        sheet.share(Messages.TWO)
        save("offline-dark")
    }

    @Test
    fun `offline with large text`() {
        RuntimeEnvironment.setFontScale(2f)
        sheet.fails(Reason.OFFLINE)
        sheet.share(Messages.TWO)
        save("offline-large")
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-xhdpi")
    fun `offline with somewhat larger text on a small phone`() {
        RuntimeEnvironment.setFontScale(1.45f)
        sheet.fails(Reason.OFFLINE)
        sheet.share(Messages.TWO)
        save("offline-small-larger")
    }

    @Test
    fun `too long`() {
        sheet.agree()
        sheet.share(List(60) { Messages.TWO }.joinToString("\n"))
        save("long-light")
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-xhdpi")
    fun `too long with large text on a small phone`() {
        RuntimeEnvironment.setFontScale(2f)
        sheet.agree()
        sheet.share(List(60) { Messages.TWO }.joinToString("\n"))
        save("long-small-large")
    }

    @Test
    fun `nothing copied`() {
        sheet.paste(null)
        save("nothing-light")
    }

    @Test
    fun `the example`() {
        sheet.open(SheetActivity.example(sheet.app))
        save("example-light")
    }

    @Test
    fun `a picture`() {
        sheet.fillTimetable()
        sheet.finds(Messages.exam, inPicture = Messages.WHICH_DAY)
        sheet.sharePicture(Messages.photo(), caption = CAPTION)
        save("picture-light")
        sheet.tap("Perbesar gambar")
        save("picture-large-light")
    }

    private fun savedPicture() {
        sheet.finds(Messages.report, inPicture = "Laporan praktikum Jarkom, Rabu 23.59")
        sheet.sharePicture(Messages.photo(), caption = CAPTION)
        sheet.tapMain()
        waitUntil("it is saved") { sheet.title == "Tersimpan" }
    }

    @Test
    fun `a saved picture with a caption`() {
        savedPicture()
        save("caption-saved-light")
    }

    @Test
    @Config(qualifiers = "+night")
    fun `a saved picture with a caption in the dark`() {
        savedPicture()
        save("caption-saved-dark")
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-xhdpi")
    fun `a saved picture with a caption and large text on a small phone`() {
        RuntimeEnvironment.setFontScale(2f)
        savedPicture()
        save("caption-saved-small-large")
    }

    @Test
    fun `nothing in a picture with a caption`() {
        sheet.finds()
        sheet.sharePicture(Messages.photo(), caption = CAPTION)
        save("caption-none-light")
    }

    @Test
    fun `a picture that is too long, with a caption`() {
        sheet.agree()
        sheet.sharePicture(Messages.longPicture(), caption = CAPTION)
        save("caption-long-light")
    }

    @Test
    fun `a message that takes long`() {
        sheet.agree()
        sheet.app.send = { awaitCancellation() }
        sheet.share(Messages.TWO)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(11))
        save("reading-long-light")
    }

    @Test
    fun `one entry left out`() {
        twoEntries()
        sheet.model.decide { include(1, false) }
        sheet.settle()
        save("left-out-light")
    }

    @Test
    fun `saved without notifications`() {
        shadowOf(sheet.app.getSystemService(NotificationManager::class.java)).setNotificationsEnabled(false)
        twoEntries()
        sheet.tap("Simpan 2 jadwal")
        waitUntil("it is saved") { sheet.title == "Tersimpan" }
        save("saved-off-light")
    }

    @Test
    fun `the same message again`() {
        twoEntries()
        sheet.tap("Simpan 2 jadwal")
        waitUntil("it is saved") { sheet.title == "Tersimpan" }
        sheet.share(Messages.TWO)
        save("already-light")
    }

    @Test
    fun `something that is no message`() {
        sheet.agree()
        sheet.paste("hunter2")
        save("look-light")
    }

    @Test
    fun `an error to report`() {
        sheet.fails(Reason.BROKEN, requestId = "3F9A2C")
        sheet.share(Messages.TWO)
        save("broken-light")
    }

    @Test
    fun `a clash and an entry that is not known`() {
        Sample.fill(sheet.app)
        val quiz = Messages.report.copy(
            kind = Kind.EXAM, title = "Kuis PBO", course = "PBO", startTime = "09:00", endTime = "10:00",
        )
        val move = Messages.moved.copy(title = "Kelas Statistika", course = "", oldDate = SaidDate(), startTime = "")
        sheet.finds(quiz, move)
        sheet.share("Kuis PBO Rabu jam 9. Kelas Statistika pindah ke Kamis")
        save("clash-light")
    }
}
