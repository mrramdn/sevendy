package io.github.mrramdn.sevendy.net

import io.github.mrramdn.sevendy.BuildConfig
import io.github.mrramdn.sevendy.core.ReadReply
import io.github.mrramdn.sevendy.core.sevendyJson
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

private const val CONNECT_TIMEOUT_MS = 10_000

/** A little longer than the 110 seconds the server gives Claude, so the server's own answer arrives first. */
private const val READ_TIMEOUT_MS = 120_000

/** For all of it together. Android puts no limit on sending, so a picture could get stuck halfway without an end. */
private const val TOTAL_TIMEOUT_MS = 180_000L

sealed interface ReadResult {
    data class Found(val reply: ReadReply) : ReadResult

    /**
     * [requestId] is what the server calls this request in its log, empty when no answer came. [retryAfter] is the
     * number of seconds to wait, when the server gives one.
     */
    data class Failed(val reason: Reason, val requestId: String = "", val retryAfter: Int? = null) : ReadResult
}

/** Why there is no answer. The screen has a text for each. */
enum class Reason { OFFLINE, SLOW, QUOTA, BUSY, UNREADABLE, TOO_LONG, BROKEN }

/** Sends an announcement to the server and gives back what Claude found in it. */
class ReadClient(
    private val serverUrl: String,
    private val installId: String,
    private val connectTimeoutMs: Int = CONNECT_TIMEOUT_MS,
    private val totalTimeoutMs: Long = TOTAL_TIMEOUT_MS,
) {

    suspend fun read(request: ReadRequest): ReadResult = withContext(Dispatchers.IO) {
        val body = bodyOf(request, installId).toByteArray()
        withTimeoutOrNull(totalTimeoutMs) { send(body) } ?: ReadResult.Failed(Reason.SLOW)
    }

    private suspend fun send(body: ByteArray): ReadResult {
        val connection = URL("$serverUrl/v1/read").openConnection() as HttpURLConnection
        return suspendCancellableCoroutine { continuation ->
            // Waiting for an answer cannot be interrupted. Closing the connection makes it fail at once.
            continuation.invokeOnCancellation { connection.disconnect() }
            // The user may already have left while the request was being put together.
            if (continuation.isActive) continuation.resume(exchange(connection, body))
        }
    }

    private fun exchange(connection: HttpURLConnection, body: ByteArray): ReadResult = try {
        connection.requestMethod = "POST"
        connection.connectTimeout = connectTimeoutMs
        connection.readTimeout = READ_TIMEOUT_MS
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", "application/json")
        // Android would put the model of the phone here.
        connection.setRequestProperty("User-Agent", "Sevendy/${BuildConfig.VERSION_NAME}")
        connection.setFixedLengthStreamingMode(body.size)
        connect(connection)
        connection.outputStream.use { it.write(body) }

        val status = connection.responseCode
        if (status == HttpURLConnection.HTTP_OK) {
            val answer = textOf(connection.inputStream)
            ReadResult.Found(sevendyJson.decodeFromString(ReadReply.serializer(), answer))
        } else {
            // The body of an error is not in inputStream, and there may be none at all.
            val answer = connection.errorStream?.let { textOf(it) }.orEmpty()
            ReadResult.Failed(
                reasonFor(status, errorCode(answer)),
                requestId = connection.getHeaderField("X-Request-Id").orEmpty(),
                // A proxy may give a date here. That is as good as nothing.
                retryAfter = connection.getHeaderField("Retry-After")?.toIntOrNull()?.takeIf { it > 0 },
            )
        }
    } catch (e: SocketTimeoutException) {
        ReadResult.Failed(Reason.SLOW)
    } catch (e: IOException) {
        ReadResult.Failed(Reason.OFFLINE)
    } catch (e: RuntimeException) {
        // Not the JSON of our server, or headers that Android's own HTTP code trips over.
        ReadResult.Failed(Reason.BROKEN)
    } finally {
        connection.disconnect()
    }

    /** Whoever cannot be reached at all did not take too long to read. A Wi-Fi without a login does that. */
    private fun connect(connection: HttpURLConnection) = try {
        connection.connect()
    } catch (e: SocketTimeoutException) {
        throw IOException("No connection", e)
    }

    private fun textOf(stream: InputStream): String = stream.use { it.readBytes().decodeToString() }
}

/** The code in {"error":{"code":"…"}}, or empty when the answer did not come from our server. */
internal fun errorCode(answer: String): String = try {
    val error = sevendyJson.parseToJsonElement(answer).jsonObject["error"]
    error?.jsonObject?.get("code")?.jsonPrimitive?.content.orEmpty()
} catch (e: IllegalArgumentException) {
    // Not JSON (SerializationException is one of these), or JSON of another shape.
    ""
}

internal fun reasonFor(status: Int, code: String): Reason = when (code) {
    "too_long" -> Reason.TOO_LONG
    "image_invalid", "not_readable" -> Reason.UNREADABLE
    "rate_limited" -> Reason.BUSY
    "quota_used_up" -> Reason.QUOTA
    "reader_unavailable" -> Reason.BUSY
    "timed_out" -> Reason.SLOW
    "bad_request" -> Reason.BROKEN
    // A proxy in front of the server answers without a code when the server is down or the request too big. Those from
    // 520 on are Cloudflare's: 524 when the server took too long, the others when it cannot be reached.
    else -> when (status) {
        413 -> Reason.TOO_LONG
        429, 502, 503, 520, 521, 522, 523 -> Reason.BUSY
        504, 524 -> Reason.SLOW
        else -> Reason.BROKEN
    }
}
