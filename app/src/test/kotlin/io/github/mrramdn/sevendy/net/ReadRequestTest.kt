package io.github.mrramdn.sevendy.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ReadRequestTest {

    @Test
    fun `text goes out with the install id and nothing else`() {
        val body = bodyOf(ReadRequest.Text("Guys, \"kuis\" besok\njam 10"), "2f1c-0000")

        assertEquals("""{"install_id":"2f1c-0000","text":"Guys, \"kuis\" besok\njam 10"}""", body)
    }

    @Test
    fun `a picture goes out as a base64 jpeg`() {
        val body = bodyOf(ReadRequest.Image(byteArrayOf(1, 2, 3)), "2f1c-0000")

        assertEquals("""{"install_id":"2f1c-0000","image":{"media_type":"image/jpeg","data":"AQID"}}""", body)
    }

    @Test
    fun `the same picture shared again is the same request`() {
        assertEquals(ReadRequest.Image(byteArrayOf(1, 2, 3)), ReadRequest.Image(byteArrayOf(1, 2, 3)))
        assertNotEquals(ReadRequest.Image(byteArrayOf(1, 2, 3)), ReadRequest.Image(byteArrayOf(1, 2, 4)))
    }
}
