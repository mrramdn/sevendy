package io.github.mrramdn.sevendy.note

import android.graphics.Color
import android.graphics.Typeface
import android.os.SystemClock
import android.text.SpannableString
import android.text.Spanned
import android.text.style.AbsoluteSizeSpan
import android.text.style.CharacterStyle
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import android.view.MotionEvent
import android.view.View
import android.widget.EditText
import androidx.core.text.getSpans
import io.github.mrramdn.sevendy.Pictures
import io.github.mrramdn.sevendy.R
import io.github.mrramdn.sevendy.Sample
import io.github.mrramdn.sevendy.core.Note
import io.github.mrramdn.sevendy.waitForLine
import java.time.LocalDate
import kotlin.system.measureTimeMillis
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The first line is large whatever happens to the text, and nothing else is. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "in-rID-w390dp-h848dp-xhdpi")
class NoteFieldTest {

    private val page = NoteOnScreen()
    private val field get() = page.field
    private val text get() = checkNotNull(field.text)

    /** What has the letters of a title. */
    private val title: String
        get() {
            val span = text.getSpans<FontSpan>().singleOrNull() ?: return ""
            return text.substring(text.getSpanStart(span), text.getSpanEnd(span))
        }

    @Before
    fun open() {
        page.app.now = { Sample.now }
        page.open(NoteRequest(date = LocalDate.of(2027, 1, 4)))
    }

    @Test
    fun `the first line stays the title while lines are added and joined`() {
        page.type("ERD")
        assertEquals("ERD", title)
        page.type("\nentitas\natribut")
        assertEquals("ERD", title)
        field.setSelection(0)
        page.type("Bab 2 ")
        assertEquals("Bab 2 ERD", title)
        page.type("\n")
        assertEquals("Bab 2 ", title.replace("\n", ""))
        text.delete(6, 7)
        assertEquals("Bab 2 ERD", title)
        text.delete(9, 10)
        assertEquals("Bab 2 ERDentitas", title)
        text.insert(0, "\n\n")
        assertEquals("\n\nBab 2 ERDentitas", title)
        text.clear()
        assertEquals("", title)
    }

    @Test
    fun `an empty note has a cursor as large as the title, and the rest is smaller`() {
        val large = 24 * page.activity.resources.displayMetrics.density
        assertEquals(large, field.textSize, 0.5f)
        page.type("ERD\nentitas")
        assertEquals(large * 17 / 24, field.textSize, 0.5f)
        page.settle()
        val first = field.layout.run { getLineBottom(0) - getLineTop(0) }
        val second = field.layout.run { getLineBottom(1) - getLineTop(1) }
        assertTrue("$first is higher than $second", first > second)
        val third = field.apply { append("\natribut") }.also { page.settle() }.layout
        assertEquals("only the title has more room below it", second, third.run { getLineBottom(2) - getLineTop(2) })
        text.clear()
        assertEquals(large, field.textSize, 0.5f)
    }

    @Test
    fun `pasted words lose their looks, and those of the keyboard stay`() {
        page.type("ERD\n")
        val pasted = SpannableString("merah besar tebal")
        for (span in listOf(ForegroundColorSpan(Color.RED), AbsoluteSizeSpan(90), StyleSpan(Typeface.BOLD))) {
            pasted.setSpan(span, 0, pasted.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        text.append(pasted)
        assertEquals(emptyList<Any>(), text.getSpans<CharacterStyle>().filter { it !is FontSpan })

        val word = SpannableString("entit")
        word.setSpan(UnderlineSpan(), 0, 5, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE or Spanned.SPAN_COMPOSING)
        text.append(word)
        assertEquals(1, text.getSpans<UnderlineSpan>().size)
        assertEquals("ERD\nmerah besar tebalentit", text.toString())
    }

    @Test
    fun `undo of the keyboard leaves the title right, and does not empty a note that was opened`() {
        field.show("ERD\nentitas")
        field.setSelection(field.length())
        field.onTextContextMenuItem(android.R.id.undo)
        assertEquals("ERD\nentitas", text.toString())
        text.insert(3, "\n")
        text.insert(0, "Bab 2\n")
        assertEquals("Bab 2", title)
        repeat(3) { field.onTextContextMenuItem(android.R.id.undo) }
        assertEquals("ERD\nentitas" to "ERD", text.toString() to title)
    }

    @Test
    fun `a full note says so and keeps what it has`() {
        field.show("a".repeat(Note.MOST_LETTERS - 2))
        field.append("bcd")
        assertEquals(Note.MOST_LETTERS, field.length())
        waitForLine(field, "Catatan ini sudah penuh. Lanjutkan di catatan baru.")
    }

    @Test
    fun `a tap below the text goes to its end`() {
        page.type("ERD\nentitas")
        field.setSelection(0)
        tap(x = 100f, y = field.height - 40f)
        assertEquals(field.length(), field.selectionStart)
        assertTrue(field.height > page.find<View>(R.id.note_scroll).height / 2)
    }

    @Test
    fun `the line that is written stands above the button, and does not fade away there`() {
        field.show("Bab 4\n" + "Kuis minggu depan.\n".repeat(60))
        Pictures.openKeyboard(page.activity, 300)
        field.requestFocus()
        field.setSelection(field.length() / 2)
        page.settle()
        page.type("a")
        page.settle()
        val line = field.layout.getLineBottom(field.layout.getLineForOffset(field.selectionEnd)) + field.totalPaddingTop
        val scroll = page.find<View>(R.id.note_scroll)
        val room = scroll.scrollY + scroll.height - line
        val fade = 20 * page.activity.resources.displayMetrics.density
        assertTrue("$room px below it", scroll.scrollY > 0 && room >= fade)
    }

    private fun tap(x: Float, y: Float) {
        val now = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(now, now, action, x, y, 0)
            field.onTouchEvent(event)
            event.recycle()
        }
    }

    /** So that nobody makes it measure all of the text for each letter. */
    @Test
    fun `typing in a very long note is about as fast as in any other field`() {
        val long = "Bab 4\n" + "Kuis minggu depan, bab 3 dan 4.\n".repeat(1_500)
        field.show(long)
        page.settle()
        field.setSelection(long.length / 2)
        page.type("warm up ")
        val own = measureTimeMillis { page.type("a".repeat(100)) }
        assertEquals(long.length + 108, field.length())

        val other = EditText(page.activity).apply { setText(long) }
        page.activity.setContentView(other)
        page.settle()
        val any = measureTimeMillis { repeat(100) { other.text.insert(long.length / 2, "a") } }
        assertTrue("$own ms, and $any ms in another field", own < 4 * any)
    }
}
