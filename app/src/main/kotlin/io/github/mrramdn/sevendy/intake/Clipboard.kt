package io.github.mrramdn.sevendy.intake

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context

/** ClipDescription has a name for this since Android 13, but password managers may set it on older ones too. */
private const val IS_SENSITIVE = "android.content.extra.IS_SENSITIVE"

/** What was copied. */
sealed interface Copied {
    /** [isSensitive]: the app it was copied from says that it is a password or something like it. */
    data class Text(val text: String, val isSensitive: Boolean) : Copied
    data object Picture : Copied
    data object Nothing : Copied
}

object Clipboard {

    /**
     * Call it only after a tap: Android tells the user that the app looked, and gives nothing to an app that is not in
     * front.
     */
    fun read(context: Context): Copied {
        val clip = context.getSystemService(ClipboardManager::class.java).primaryClip ?: return Copied.Nothing
        // Not coerceToText: that would turn a copied picture into its address.
        val text = clip.getItemAt(0).text?.toString()
        return when {
            !text.isNullOrBlank() -> Copied.Text(text, isSensitive(clip))
            clip.description.hasMimeType("image/*") -> Copied.Picture
            else -> Copied.Nothing
        }
    }

    private fun isSensitive(clip: ClipData): Boolean = clip.description.extras?.getBoolean(IS_SENSITIVE) ?: false
}

/** False for a single word, such as a password or a link. An announcement is never that short. */
fun looksLikeMessage(text: String): Boolean = text.trim().any { it.isWhitespace() }
