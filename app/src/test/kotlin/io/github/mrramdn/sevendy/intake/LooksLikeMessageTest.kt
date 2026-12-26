package io.github.mrramdn.sevendy.intake

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LooksLikeMessageTest {

    @Test
    fun `an announcement has more than one word`() {
        assertTrue(looksLikeMessage("Kuis besok jam 10"))
        assertTrue(looksLikeMessage("Kuis\nbesok"))
    }

    @Test
    fun `a password or a link does not look like one`() {
        assertFalse(looksLikeMessage("k0pi-Tubruk!"))
        assertFalse(looksLikeMessage("https://s.id/tugas"))
        // Often copied along with the word before it.
        assertFalse(looksLikeMessage(" k0pi-Tubruk!\n"))
    }
}
