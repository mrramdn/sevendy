package io.github.mrramdn.sevendy.data

import android.net.Uri
import io.github.mrramdn.sevendy.core.Backup
import io.github.mrramdn.sevendy.core.Timetable
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [35])
class BackupFileTest {

    private val app = RuntimeEnvironment.getApplication()
    private val resolver = shadowOf(app.contentResolver)
    private val file = Uri.parse("content://files.example/sevendy.json")
    private val backup = Backup(Backup.VERSION, emptyList(), Timetable(), emptyMap())

    private fun write(): Boolean = runBlocking { BackupFile.write(app, file, backup) }
    private fun read(): ReadBackup = runBlocking { BackupFile.read(app, file) }

    @Test
    fun `what was written can be read again`() {
        val written = ByteArrayOutputStream()
        resolver.registerOutputStreamSupplier(file) { written }
        assertTrue(write())

        resolver.registerInputStreamSupplier(file) { ByteArrayInputStream(written.toByteArray()) }
        assertEquals(ReadBackup.Found(backup), read())
    }

    @Test
    fun `any error of the app that owns the file is an answer and no crash`() {
        val errors = listOf(
            IOException(), SecurityException(), IllegalStateException(), IllegalArgumentException(),
            UnsupportedOperationException(),
        )
        for (error in errors) {
            resolver.registerOutputStreamSupplier(file) { throw error }
            resolver.registerInputStreamSupplier(file) { throw error }
            assertFalse(write())
            assertEquals(ReadBackup.Failed.CANNOT_OPEN, read())
        }
    }
}
