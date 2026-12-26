package io.github.mrramdn.sevendy.data

import io.github.mrramdn.sevendy.core.Backup
import io.github.mrramdn.sevendy.core.Event
import io.github.mrramdn.sevendy.core.Timetable
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class BackupInTest {

    private val backup =
        Backup(Backup.VERSION, listOf(Event(1, "Kuis", date = LocalDate.of(2027, 1, 5))), Timetable(), emptyMap())

    @Test
    fun `a backup is found`() = assertEquals(ReadBackup.Found(backup), backupIn(backup.toJson()))

    @Test
    fun `one of a newer app is not called broken`() {
        val newer = """{"version": 2, "events": {"another": "shape"}}"""
        assertEquals(ReadBackup.Failed.FROM_NEWER_APP, backupIn(newer))
    }

    @Test
    fun `another file is no backup`() {
        val others = listOf("", "Halo", "[1, 2]", """{"version": 2}""", """{"version": {"a": 1}, "events": []}""")
        for (other in others) {
            assertEquals(other, ReadBackup.Failed.NO_BACKUP, backupIn(other))
        }
    }
}
