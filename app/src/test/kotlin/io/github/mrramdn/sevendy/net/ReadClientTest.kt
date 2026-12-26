package io.github.mrramdn.sevendy.net

import io.github.mrramdn.sevendy.BuildConfig
import io.github.mrramdn.sevendy.core.FoundItem
import io.github.mrramdn.sevendy.core.ReadReply
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadClientTest {

    private val request = ReadRequest.Text("Guys, kuis PBO besok jam 10")

    /** The headers of the last request that [withServer] got. */
    @Volatile private var sentHeaders = ""

    /** A server for one request. It reads that request to its end and then does what [answer] says. */
    private fun <T> withServer(answer: (Socket) -> Unit, use: (String) -> T): T =
        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { server ->
            thread(isDaemon = true) {
                server.accept().use { socket ->
                    val head = StringBuilder()
                    while (!head.endsWith("\r\n\r\n")) head.append(socket.getInputStream().read().toChar())
                    sentHeaders = head.toString()
                    val length = Regex("Content-Length: (\\d+)").find(head)!!.groupValues[1].toInt()
                    repeat(length) { socket.getInputStream().read() }
                    answer(socket)
                }
            }
            use("http://127.0.0.1:${server.localPort}")
        }

    /** [headers] are whole lines, each with its end. */
    private fun resultOf(status: Int, body: String, headers: String = ""): ReadResult = withServer({ socket ->
        val head = "HTTP/1.1 $status X\r\n${headers}Content-Length: ${body.toByteArray().size}\r\n\r\n"
        socket.getOutputStream().write((head + body).toByteArray())
    }) { url -> runBlocking { ReadClient(url, "2f1c-0000").read(request) } }

    @Test
    fun `an answer of the server is found`() {
        val answer = """{"items":[{"title":"Kuis PBO"}],"source_text":""}"""
        assertEquals(ReadResult.Found(ReadReply(listOf(FoundItem(title = "Kuis PBO")))), resultOf(200, answer))
    }

    @Test
    fun `the request does not say which phone it is from`() {
        resultOf(200, """{"items":[],"source_text":""}""")
        assertTrue(sentHeaders, "User-Agent: Sevendy/${BuildConfig.VERSION_NAME}\r\n" in sentHeaders)
    }

    @Test
    fun `the code in the body of an error gives the reason`() {
        // Without its body a 429 would be BUSY and a 422 BROKEN.
        assertEquals(ReadResult.Failed(Reason.QUOTA), resultOf(429, """{"error":{"code":"quota_used_up"}}"""))
        assertEquals(ReadResult.Failed(Reason.UNREADABLE), resultOf(422, """{"error":{"code":"not_readable"}}"""))
        assertEquals(ReadResult.Failed(Reason.BUSY), resultOf(502, ""))
    }

    @Test
    fun `an error brings its request id and how long to wait`() {
        val headers = "X-Request-Id: 3F9A2C\r\nRetry-After: 40\r\n"
        val body = """{"error":{"code":"rate_limited"}}"""
        assertEquals(ReadResult.Failed(Reason.BUSY, "3F9A2C", retryAfter = 40), resultOf(429, body, headers))
        // Also without a body, and the wait only when there is one.
        val onlyId = "X-Request-Id: 00B1D7\r\n"
        assertEquals(ReadResult.Failed(Reason.SLOW, "00B1D7"), resultOf(504, "", onlyId))
    }

    @Test
    fun `a wait that is not a number of seconds does not count`() {
        val date = "Retry-After: Mon, 04 Jan 2027 10:32:00 GMT\r\n"
        assertEquals(ReadResult.Failed(Reason.BUSY), resultOf(503, "", date))
        assertEquals(ReadResult.Failed(Reason.BUSY), resultOf(503, "", "Retry-After: 0\r\n"))
    }

    @Test
    fun `an answer that is not ours is broken`() {
        assertEquals(ReadResult.Failed(Reason.BROKEN), resultOf(200, "<html><body>Login Wi-Fi</body></html>"))
        assertEquals(ReadResult.Failed(Reason.BROKEN), resultOf(200, ""))
    }

    @Test
    fun `nobody there is offline`() = runBlocking {
        val closedPort = ServerSocket(0).use { it.localPort }
        val result = ReadClient("http://127.0.0.1:$closedPort", "2f1c-0000").read(request)
        assertEquals(ReadResult.Failed(Reason.OFFLINE), result)
    }

    @Test
    fun `a network that swallows everything is offline, not slow`() {
        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { server ->
            // Nobody accepts these. Once its queue is full, the next one gets no answer at all.
            val queue = List(3) { Socket().apply { runCatching { connect(server.localSocketAddress, 100) } } }
            val client = ReadClient("http://127.0.0.1:${server.localPort}", "2f1c-0000", connectTimeoutMs = 200)
            assertEquals(ReadResult.Failed(Reason.OFFLINE), runBlocking { client.read(request) })
            queue.forEach { it.close() }
        }
    }

    @Test
    fun `an exchange without an end is slow`() {
        val done = CountDownLatch(1)
        val result = withServer({ done.await(5, TimeUnit.SECONDS) }) { url ->
            runBlocking { ReadClient(url, "2f1c-0000", totalTimeoutMs = 200).read(request) }
                .also { done.countDown() }
        }
        assertEquals(ReadResult.Failed(Reason.SLOW), result)
    }

    @Test
    fun `leaving ends the wait at once and hangs up`() {
        val arrived = CountDownLatch(1)
        val hungUp = CountDownLatch(1)
        withServer({ socket ->
            arrived.countDown()
            // Gives -1 or fails as soon as the phone closes the connection.
            runCatching { socket.getInputStream().read() }
            hungUp.countDown()
        }) { url ->
            runBlocking {
                val reading = launch(Dispatchers.Default) { ReadClient(url, "2f1c-0000").read(request) }
                assertTrue(arrived.await(5, TimeUnit.SECONDS))
                withTimeout(5_000) { reading.cancelAndJoin() }
            }
            assertTrue(hungUp.await(5, TimeUnit.SECONDS))
        }
    }
}
