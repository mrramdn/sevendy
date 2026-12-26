package io.github.mrramdn.sevendy.sheet

import androidx.core.widget.NestedScrollView
import io.github.mrramdn.sevendy.Pictures
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.Sample
import io.github.mrramdn.sevendy.core.Changed
import io.github.mrramdn.sevendy.core.Changes
import io.github.mrramdn.sevendy.core.Event
import io.github.mrramdn.sevendy.core.Kind
import io.github.mrramdn.sevendy.core.Relative
import io.github.mrramdn.sevendy.core.SaidDate
import io.github.mrramdn.sevendy.core.SaidWeekday
import io.github.mrramdn.sevendy.setFull
import io.github.mrramdn.sevendy.waitUntil
import java.time.LocalDate
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Draws the questions of the sheet, and what is only seen now and then. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "in-rID-w390dp-h848dp-xhdpi")
class SheetQuestionPicturesTest {

    private val sheet = SheetOnScreen()

    private fun save(name: String) = Pictures.save(sheet.activity, "sheet-$name")

    private fun whichEntry() {
        sheet.fillTimetable()
        sheet.finds(Messages.cancelled.copy(title = "Kelas", course = "", oldDate = SaidDate()))
        sheet.share("Guys kelas kosong ya")
    }

    @Test
    fun `which entry`() {
        whichEntry()
        save("entry-light")
        sheet.blocks().single().performClick()
        sheet.tapInMenu("Pilih jadwal lain")
        save("entry-list-light")
    }

    @Test
    fun `which entry with large text`() {
        RuntimeEnvironment.setFontScale(2f)
        whichEntry()
        sheet.find<NestedScrollView>(R.id.sheet_scroll).run { scrollTo(0, height / 2) }
        save("entry-large")
        sheet.blocks().single().performClick()
        sheet.tapInMenu("Pilih jadwal lain")
        save("entry-list-large")
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-xhdpi")
    fun `a class that moves with somewhat larger text on a small phone`() {
        RuntimeEnvironment.setFontScale(1.45f)
        sheet.fillTimetable()
        sheet.finds(Messages.moved)
        sheet.share(Messages.MOVES)
        sheet.find<NestedScrollView>(R.id.sheet_scroll).run { scrollTo(0, height / 3) }
        save("moved-small-larger")
    }

    @Test
    @Config(qualifiers = "+night")
    fun `a class that moves in the dark`() {
        sheet.fillTimetable()
        sheet.finds(Messages.moved)
        sheet.share(Messages.MOVES)
        save("moved-dark")
    }

    private fun whichHour() {
        val day = Sample.now.toLocalDate().plusDays(1)
        val meeting = Event(title = "Rapat angkatan", kind = Kind.MEETING, date = day, timeWords = "ba'da Isya")
        Sample.save(sheet.app) { Changes(added = listOf(meeting)) }
        sheet.finds(Messages.later, Messages.seven)
        sheet.share("${Messages.LATER}. ${Messages.SEVEN}")
    }

    @Test
    fun `which hour`() {
        whichHour()
        save("hour-light")
    }

    @Test
    @Config(qualifiers = "+night")
    fun `which hour in the dark`() {
        whichHour()
        save("hour-dark")
    }

    @Test
    fun `nothing found`() {
        sheet.finds()
        sheet.share("Guys, ada yang lihat charger saya di kelas tadi?")
        save("none-light")
    }

    private fun afterMidnight() {
        sheet.app.now = { Sample.now.toLocalDate().atTime(0, 30) }
        sheet.finds(Messages.replacement)
        sheet.share(Messages.TWO)
    }

    @Test
    fun `sent before or after midnight`() {
        afterMidnight()
        save("midnight-light")
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-xhdpi")
    fun `sent before or after midnight with large text on a small phone`() {
        RuntimeEnvironment.setFontScale(2f)
        afterMidnight()
        sheet.find<NestedScrollView>(R.id.sheet_scroll).run { scrollTo(0, height) }
        save("midnight-small-large")
    }

    @Test
    fun `a header from the night`() {
        sheet.finds(Messages.replacement)
        sheet.share("[3/1 01.32] Rina: " + Messages.TWO)
        save("night-light")
    }

    @Test
    fun `a class that is cancelled for good`() {
        sheet.fillTimetable()
        sheet.finds(Messages.cancelledForGood)
        sheet.share(Messages.CANCELLED_FOR_GOOD)
        save("cancelled-for-good-light")
    }

    @Test
    fun `a new class that begins later`() {
        sheet.fillTimetable()
        sheet.finds(Messages.laterClass)
        sheet.share(Messages.LATER_CLASS)
        save("later-class-light")
    }

    private fun openNextTimetable() {
        sheet.fillTimetable()
        sheet.app.now = { LocalDate.of(2027, 2, 15).atTime(10, 0) }
        sheet.finds(*Messages.nextTimetable.toTypedArray(), inPicture = Messages.nextTimetableText)
        sheet.sharePicture(Messages.photo(Messages.nextTimetableText))
    }

    @Test
    fun `which term`() {
        openNextTimetable()
        save("term-light")
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-xhdpi")
    fun `which term with large text on a small phone`() {
        RuntimeEnvironment.setFontScale(2f)
        openNextTimetable()
        save("term-small-large")
    }

    @Test
    @Config(qualifiers = "+night")
    fun `a new term in the dark`() {
        openNextTimetable()
        sheet.model.decide { inNewTerm(LocalDate.of(2027, 2, 22)) }
        sheet.settle()
        save("term-new-dark")
    }

    @Test
    fun `an agenda that changed in the meantime`() {
        sheet.fillTimetable()
        sheet.finds(Messages.moved)
        sheet.share(Messages.MOVES)
        val session = sheet.agenda().events.first { it.title == "Pemweb" }
        Sample.save(sheet.app) { Changes(changed = listOf(Changed(session, session.copy(place = "Ruang 101")))) }
        sheet.tapMain()
        waitUntil("it says so") { (sheet.state as? SheetState.Result)?.isOutdated == true }
        save("outdated-light")
    }

    private fun changesWithClash(more: String = "") {
        sheet.fillTimetable()
        sheet.finds(Messages.withClash)
        sheet.share(Messages.WITH_CLASH + more)
    }

    @Test
    fun `a class that goes for good to the hour of another one`() {
        changesWithClash()
        save("for-good-clash-light")
        sheet.tapMain()
        waitUntil("it is saved") { sheet.title == "Tersimpan" }
        sheet.share(Messages.WITH_CLASH)
        save("already-class-light")
    }

    @Test
    @Config(qualifiers = "+night")
    fun `a class that goes for good to the hour of another one, in the dark`() {
        changesWithClash()
        save("for-good-clash-dark")
    }

    @Test
    fun `a class that goes for good to the hour of another one, with large text`() {
        RuntimeEnvironment.setFontScale(2f)
        changesWithClash()
        sheet.find<NestedScrollView>(R.id.sheet_scroll).run { scrollTo(0, height) }
        save("for-good-clash-large")
    }

    private fun withoutSpace() {
        // Longer than what is still free in the file of the agenda.
        changesWithClash(more = ". Terima kasih".repeat(400))
        sheet.app.store.setFull(true)
        sheet.tapMain()
        waitUntil("it says so") { sheet.model.noSpace.value != null }
    }

    @Test
    fun `no free space`() {
        withoutSpace()
        save("full-light")
    }

    @Test
    @Config(qualifiers = "+night")
    fun `no free space in the dark`() {
        withoutSpace()
        save("full-dark")
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-xhdpi")
    fun `no free space with large text on a small phone`() {
        RuntimeEnvironment.setFontScale(2f)
        withoutSpace()
        save("full-small-large")
    }

    private fun sameTimetableAgain() {
        sheet.finds(*Messages.timetable.toTypedArray())
        sheet.share(Messages.timetableText)
        sheet.tapMain()
        waitUntil("they are saved") { sheet.title == "Tersimpan" }
        sheet.share(Messages.timetableText)
    }

    @Test
    fun `the same timetable again`() {
        sameTimetableAgain()
        save("already-classes-light")
    }

    @Test
    @Config(qualifiers = "+night")
    fun `the same timetable again in the dark`() {
        sameTimetableAgain()
        save("already-classes-dark")
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-xhdpi")
    fun `the same timetable again with large text on a small phone`() {
        RuntimeEnvironment.setFontScale(2f)
        sameTimetableAgain()
        save("already-classes-small-large")
    }

    @Test
    fun `after midnight, but the day makes no difference`() {
        sheet.app.now = { Sample.now.toLocalDate().atTime(0, 30) }
        val thursday = SaidDate(weekday = SaidWeekday.THURSDAY, relative = Relative.THIS)
        val quotes = Messages.replacement.quotes.copy(date = "Kamis ini")
        sheet.finds(Messages.replacement.copy(date = thursday, quotes = quotes))
        sheet.share(Messages.TWO.replace("besok", "Kamis ini"))
        save("midnight-same-light")
    }

    @Test
    fun `the calendar for another day`() {
        sheet.fillTimetable()
        sheet.finds(Messages.exam)
        sheet.share(Messages.WHICH_DAY)
        sheet.tap("Tanggal lain")
        save("calendar-light")
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-xhdpi")
    fun `seven weekly classes with large text on a small phone`() {
        RuntimeEnvironment.setFontScale(2f)
        sheet.finds(*Messages.timetable.toTypedArray(), inPicture = Messages.timetableText)
        sheet.sharePicture(Messages.photo())
        save("classes-small-large")
    }

    @Test
    fun `a class that moves with large text`() {
        RuntimeEnvironment.setFontScale(2f)
        sheet.fillTimetable()
        sheet.finds(Messages.moved)
        sheet.share(Messages.MOVES)
        sheet.find<NestedScrollView>(R.id.sheet_scroll).run { scrollTo(0, height) }
        save("moved-large")
    }
}
