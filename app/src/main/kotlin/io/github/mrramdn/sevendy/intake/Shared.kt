package io.github.mrramdn.sevendy.intake

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.os.Parcelable

/** What another app handed over through the share menu. */
sealed interface Shared {
    data class Text(val text: String) : Shared

    /**
     * [uri] is only readable while the activity that received it lives, so give it to [Picture.load] at once. [caption]
     * is the text that came along with the picture, or empty.
     */
    data class Image(val uri: Uri, val caption: String) : Shared

    companion object {

        /** Null when the intent carries nothing this app can read. */
        fun from(intent: Intent): Shared? {
            val type = intent.type
            return try {
                when {
                    intent.action != Intent.ACTION_SEND || type == null -> null
                    type == "text/plain" -> textIn(intent)
                    type.startsWith("image/") -> imageIn(intent)
                    else -> null
                }
            } catch (e: RuntimeException) {
                // The first look at an extra unpacks them all. That fails with a BadParcelableException, or another
                // one, when the app that sent the intent put a class of its own in it.
                null
            }
        }

        private fun textIn(intent: Intent): Shared? {
            val text = extraText(intent)
            return if (text.isBlank()) null else Text(text)
        }

        private fun extraText(intent: Intent): String =
            intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString().orEmpty()

        // The newer getParcelableExtra does not exist before Android 13.
        @Suppress("DEPRECATION")
        private fun imageIn(intent: Intent): Shared? {
            val uri = intent.getParcelableExtra<Parcelable>(Intent.EXTRA_STREAM) as? Uri
            // A file:// address could point at this app's own files, which another app must not make it send.
            if (uri == null || uri.scheme != ContentResolver.SCHEME_CONTENT) return null
            return Image(uri, caption = extraText(intent).trim())
        }
    }
}
