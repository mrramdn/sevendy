package io.github.mrramdn.sevendy.net

import org.junit.Assert.assertEquals
import org.junit.Test

class ReasonTest {

    @Test
    fun `every error of the server has its reason`() {
        assertEquals(Reason.BROKEN, reasonFor(400, "bad_request"))
        assertEquals(Reason.TOO_LONG, reasonFor(413, "too_long"))
        assertEquals(Reason.UNREADABLE, reasonFor(415, "image_invalid"))
        assertEquals(Reason.UNREADABLE, reasonFor(422, "not_readable"))
        assertEquals(Reason.BUSY, reasonFor(429, "rate_limited"))
        assertEquals(Reason.QUOTA, reasonFor(429, "quota_used_up"))
        assertEquals(Reason.BUSY, reasonFor(503, "reader_unavailable"))
        assertEquals(Reason.SLOW, reasonFor(503, "timed_out"))
    }

    @Test
    fun `without a code the status decides`() {
        assertEquals(Reason.TOO_LONG, reasonFor(413, ""))
        assertEquals(Reason.BUSY, reasonFor(502, ""))
        assertEquals(Reason.SLOW, reasonFor(504, ""))
        assertEquals(Reason.BUSY, reasonFor(522, ""))
        assertEquals(Reason.SLOW, reasonFor(524, ""))
        assertEquals(Reason.BROKEN, reasonFor(404, ""))
        assertEquals(Reason.BROKEN, reasonFor(500, "something_new"))
    }

    @Test
    fun `the code is read from the body`() {
        assertEquals("too_long", errorCode("""{"error":{"code":"too_long","message":"the text is too long"}}"""))
    }

    @Test
    fun `a body of another shape has no code`() {
        assertEquals("", errorCode(""))
        assertEquals("", errorCode("<html><body>502 Bad Gateway</body></html>"))
        assertEquals("", errorCode("[]"))
        assertEquals("", errorCode("""{"error":"no"}"""))
        assertEquals("", errorCode("""{"message":"no"}"""))
    }
}
