package io.github.mrramdn.sevendy.data

import android.content.Context
import android.net.Uri
import io.github.mrramdn.sevendy.core.Backup
import io.github.mrramdn.sevendy.core.sevendyJson
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Far more than years of entries. Something bigger is not a file of this app. */
private const val MAX_BYTES = 10_000_000

/** What came out of a file that the user picked. */
sealed interface ReadBackup {
    data class Found(val backup: Backup) : ReadBackup

    enum class Failed : ReadBackup { CANNOT_OPEN, NO_BACKUP, FROM_NEWER_APP }
}

/**
 * A copy of everything in a file that the user keeps, for a new phone. It is made and read through the file picker of
 * Android, so the app needs no permission for it.
 */
object BackupFile {

    const val TYPE = "application/json"

    fun name(today: LocalDate): String = "sevendy-$today.json"

    /** False when the file could not be written. */
    suspend fun write(context: Context, file: Uri, backup: Backup): Boolean = withContext(Dispatchers.IO) {
        try {
            // "wt" also cuts off what is left of a longer file with this name.
            context.contentResolver.openOutputStream(file, "wt")
                ?.use { it.write(backup.toJson().toByteArray()) } != null
        } catch (e: IOException) {
            false
        } catch (e: RuntimeException) {
            // The app that owns the file answers here, and its own errors arrive as exceptions of any kind.
            false
        }
    }

    suspend fun read(context: Context, file: Uri): ReadBackup = withContext(Dispatchers.IO) {
        try {
            val input = context.contentResolver.openInputStream(file) ?: throw IOException("no file")
            val bytes = input.use { it.readUpTo(MAX_BYTES) }
            if (bytes == null) ReadBackup.Failed.NO_BACKUP else backupIn(bytes.decodeToString())
        } catch (e: IOException) {
            ReadBackup.Failed.CANNOT_OPEN
        } catch (e: RuntimeException) {
            // As in [write].
            ReadBackup.Failed.CANNOT_OPEN
        }
    }
}

internal fun backupIn(json: String): ReadBackup {
    val backup = Backup.parse(json)
    return when {
        backup != null -> ReadBackup.Found(backup)
        isFromNewerApp(json) -> ReadBackup.Failed.FROM_NEWER_APP
        else -> ReadBackup.Failed.NO_BACKUP
    }
}

/** Only looks at what a later version will still have, because the rest of such a file can be different. */
private fun isFromNewerApp(json: String): Boolean = try {
    val file = sevendyJson.parseToJsonElement(json).jsonObject
    val version = file["version"]?.jsonPrimitive?.content?.toIntOrNull()
    "events" in file && version != null && version > Backup.VERSION
} catch (e: IllegalArgumentException) {
    // Not JSON (SerializationException is one of these), or JSON of another shape.
    false
}

/** Null when there is more than [limit]. */
private fun InputStream.readUpTo(limit: Int): ByteArray? {
    val bytes = ByteArrayOutputStream()
    val buffer = ByteArray(64 * 1024)
    while (true) {
        val count = read(buffer)
        if (count < 0) return bytes.toByteArray()
        bytes.write(buffer, 0, count)
        if (bytes.size() > limit) return null
    }
}
