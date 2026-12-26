package io.github.mrramdn.sevendy.net

import java.util.Base64
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** One announcement to read. */
sealed interface ReadRequest {
    data class Text(val text: String) : ReadRequest

    /** A JPEG as Picture.load makes it. */
    class Image(val jpeg: ByteArray) : ReadRequest {

        // Arrays are only equal to themselves, and the same picture shared again arrives in another one.
        override fun equals(other: Any?): Boolean = other is Image && jpeg.contentEquals(other.jpeg)

        override fun hashCode(): Int = jpeg.contentHashCode()
    }
}

/** The JSON for POST /v1/read. */
internal fun bodyOf(request: ReadRequest, installId: String): String {
    val body = buildJsonObject {
        put("install_id", installId)
        when (request) {
            is ReadRequest.Text -> put("text", request.text)
            is ReadRequest.Image -> putJsonObject("image") {
                put("media_type", "image/jpeg")
                put("data", Base64.getEncoder().encodeToString(request.jpeg))
            }
        }
    }
    return body.toString()
}
