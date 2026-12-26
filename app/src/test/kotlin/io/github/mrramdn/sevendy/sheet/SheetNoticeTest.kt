package io.github.mrramdn.sevendy.sheet

import io.github.mrramdn.sevendy.net.Reason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The words and buttons for when there is nothing to choose or to save. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "in-rID")
class SheetNoticeTest {

    private val resources = RuntimeEnvironment.getApplication().resources

    private fun of(state: SheetState, isPicture: Boolean = false): SheetNotice =
        checkNotNull(noticeOf(state, isPicture, resources))

    private fun failed(reason: Reason, retryAfter: Int? = null) = SheetState.Failed(reason, "P-X 1", retryAfter)

    @Test
    fun `every failure has its own title, two different buttons and the code`() {
        for (isPicture in listOf(false, true)) {
            val notices = Reason.entries.map { of(failed(it), isPicture) }
            assertEquals(notices.size, notices.map { it.title }.distinct().size)
            for (notice in notices) {
                assertNotEquals(notice.main, notice.second)
                assertEquals("P-X 1", notice.code)
                assertTrue(Step.WRITE == notice.main || Step.WRITE == notice.second)
            }
        }
    }

    @Test
    fun `a busy server says when to come back`() {
        assertEquals("Coba lagi dalam 40 detik.", of(failed(Reason.BUSY, retryAfter = 40)).text)
        assertEquals("Coba lagi dalam 2 menit.", of(failed(Reason.BUSY, retryAfter = 120)).text)
        assertEquals("Tunggu sebentar, lalu coba lagi.", of(failed(Reason.BUSY)).text)
    }

    @Test
    fun `only a text can be made shorter`() {
        assertEquals(Step.SHORTEN, of(failed(Reason.TOO_LONG)).main)
        assertEquals(Step.PICK_PHOTO, of(failed(Reason.TOO_LONG), isPicture = true).main)
    }

    @Test
    fun `whatever can pass can be tried again`() {
        for (reason in listOf(Reason.OFFLINE, Reason.BUSY, Reason.SLOW, Reason.BROKEN)) {
            assertEquals("$reason", Step.RETRY, of(failed(reason)).main)
        }
    }

    @Test
    fun `without a message a photo can be picked`() {
        for (why in Missing.entries) {
            val notice = of(SheetState.NothingToRead(why))
            assertEquals(Step.PICK_PHOTO to Step.WRITE, notice.main to notice.second)
        }
    }

    @Test
    fun `states with more to show have no notice`() {
        assertNull(noticeOf(SheetState.AskConsent, isPicture = false, resources))
        assertNull(noticeOf(SheetState.Reading(), isPicture = false, resources))
        assertNotNull(noticeOf(SheetState.NothingFound, isPicture = false, resources))
    }
}
