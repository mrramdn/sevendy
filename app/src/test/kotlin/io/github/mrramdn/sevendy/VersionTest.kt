package io.github.mrramdn.sevendy

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VersionTest {
    private val entries = Regex("(?m)^## (\\S+) \\(").findAll(File("../CHANGELOG.md").readText())
        .map { it.groupValues[1] }.toList()

    /** Whoever raises the version has to say what is different, and the other way round. */
    @Test
    fun `the newest entry in the changelog is about this version`() {
        assertEquals(BuildConfig.VERSION_NAME, entries.first())
    }

    /** A phone refuses an update with a lower number. */
    @Test
    fun `the number inside the APK follows from the version`() {
        val (big, small, fix) = BuildConfig.VERSION_NAME.split(".").map(String::toInt)
        assertEquals(big * 10_000 + small * 100 + fix, BuildConfig.VERSION_CODE)
        assertTrue("no number may be over 99", small < 100 && fix < 100)
    }
}
