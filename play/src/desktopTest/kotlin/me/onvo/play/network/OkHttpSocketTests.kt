package me.onvo.play.network

import java.io.IOException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.channels.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString

class OkHttpSocketTests {
    private val client = OkHttpClient()
    private val cleanup = ArrayList<() -> Unit>()

    @AfterTest
    fun cleanUp() = cleanup.asReversed().forEach { it() }

    private fun server(answerUpgrade: (RawServer.Peer) -> Unit = { it.accept() }) = RawServer(answerUpgrade).also { cleanup += it::close }

    private fun dial(
        url: String,
        dialer: OkHttpDialer = OkHttpDialer(client),
        subprotocol: String? = "onvo.v1.0001",
    ): PlaySocket = dialer.dial(url, subprotocol).also { cleanup += { it.close() } }

    private suspend fun PlaySocket.next(): SocketEvent? = withTimeout(5000) { events.receiveCatching().getOrNull() }

    private suspend fun PlaySocket.opened() = apply { assertEquals(SocketEvent.Opened, next()) }

    private fun <T> CompletableFuture<T>.value(): T = get(5, TimeUnit.SECONDS)

    private fun eventually(condition: () -> Boolean) {
        val end = System.nanoTime() + 5_000_000_000
        while (!condition()) {
            check(System.nanoTime() < end) { "Timed out" }
            Thread.sleep(2)
        }
    }

    // Talking

    @Test
    fun talksToARealServer() = runBlocking {
        val server = MockWebServer()
        cleanup += server::close
        val closed = CompletableFuture<Pair<Int, String>>()
        val echo =
            object : WebSocketListener() {
                override fun onMessage(
                    webSocket: WebSocket,
                    text: String,
                ) {
                    webSocket.send(text)
                }

                override fun onMessage(
                    webSocket: WebSocket,
                    bytes: ByteString,
                ) {
                    webSocket.send(bytes)
                }

                override fun onClosing(
                    webSocket: WebSocket,
                    code: Int,
                    reason: String,
                ) {
                    webSocket.close(code, null)
                    closed.complete(code to reason)
                }
            }
        server.enqueue(MockResponse.Builder().webSocketUpgrade(echo).build())
        server.start()
        val socket = dial("ws://127.0.0.1:${server.port}/v3/play/socket").opened()
        for (size in listOf(0, 1, 125, 126, 65_535, 65_536, 1_000_000)) {
            val text = "é".repeat(size / 2)
            socket.send(text)
            assertEquals(SocketEvent.Text(text), socket.next())
            val bytes = ByteArray(size) { it.toByte() }
            socket.send(bytes)
            assertContentEquals(bytes, assertIs<SocketEvent.Binary>(socket.next()).bytes)
        }
        eventually { socket.bufferedBytes == 0 }
        socket.close(4000, "bad_frame")
        assertEquals(4000 to "bad_frame", closed.value())
        val request = server.takeRequest()
        assertEquals("onvo.v1.0001", request.headers["Sec-WebSocket-Protocol"])
        assertEquals("/v3/play/socket", request.url.encodedPath)
        assertNull(request.headers["Origin"])
        assertNull(request.headers["Sec-WebSocket-Extensions"])
    }

    @Test
    fun putsMessagesTogether() = runBlocking {
        val server = server()
        val socket = dial(server.url).opened()
        val peer = server.peer()
        val text = "a😀b".encodeToByteArray()
        // The cut goes through the middle of a character, and a ping comes in between.
        peer.send(1, text.copyOfRange(0, 3), isLast = false)
        peer.send(9, "x".encodeToByteArray())
        peer.send(0, ByteArray(0), isLast = false)
        peer.send(0, text.copyOfRange(3, text.size))
        assertEquals(SocketEvent.Text("a😀b"), socket.next())
        assertEquals("x", peer.receive()?.takeIf { it.opcode == 10 }?.text)
    }

    // The upgrade

    @Test
    fun aRefusedUpgradeIsALossThatNeverOpened() = runBlocking {
        val refusals =
            listOf<(RawServer.Peer) -> Unit>(
                { it.write("HTTP/1.1 503 Service Unavailable\r\nContent-Length: 0\r\n\r\n") },
                { it.write("HTTP/1.1 200 OK\r\nContent-Length: 2\r\n\r\nhi") },
                { it.write("HTTP/1.1 302 Found\r\nLocation: http://127.0.0.1:1/\r\nContent-Length: 0\r\n\r\n") },
                { it.accept(key = "another") },
                { it.accept(extra = "Sec-WebSocket-Protocol: other\r\n") },
                { it.accept(extra = "Sec-WebSocket-Extensions: permessage-deflate\r\n") },
                { it.socket.close() },
            )
        for (refusal in refusals) {
            val socket = dial(server(refusal).url)
            assertEquals(SocketEvent.Closed(1006, ""), socket.next())
            assertNull(socket.next())
        }
        for (url in listOf("ws://127.0.0.1:1/", "nonsense")) {
            assertEquals(listOf<SocketEvent>(SocketEvent.Closed(1006, "")), withTimeout(5000) { dial(url).events.toList() })
        }
    }

    @Test
    fun aServerThatNeverAnswersCanBeLeft() = runBlocking {
        val server = server { }
        val socket = dial(server.url)
        val peer = server.peer()
        socket.close()
        assertNull(socket.next())
        assertTrue(peer.sawTheEnd())
    }

    @Test
    fun onlyTheUpgradeHasADeadline() = runBlocking {
        val dialer = OkHttpDialer(client, openLimit = 300.milliseconds)
        assertEquals(SocketEvent.Closed(1006, ""), dial(server { }.url, dialer).next())

        val server = server()
        val socket = dial(server.url, dialer).opened()
        assertNull(withTimeoutOrNull(1000) { socket.events.receive() })
        server.peer().send("still here")
        assertEquals(SocketEvent.Text("still here"), socket.next())
    }

    // The end

    @Test
    fun reportsTheCodeAfterTheLastMessage() = runBlocking {
        val server = server()
        val socket = dial(server.url).opened()
        val peer = server.peer()
        peer.send("last")
        peer.send(8, byteArrayOf(0x0F, 0xA1.toByte()) + "kicked".encodeToByteArray())
        assertEquals(SocketEvent.Text("last"), socket.next())
        assertEquals(SocketEvent.Closed(4001, "kicked"), socket.next())
        assertNull(socket.next())
        assertEquals(4001, peer.receive()?.closeCode)
        assertTrue(peer.sawTheEnd())
    }

    @Test
    fun aBrokenConnectionIsALoss() = runBlocking {
        val server = server()
        val socket = dial(server.url).opened()
        server.peer().socket.close()
        assertEquals(SocketEvent.Closed(1006, ""), socket.next())
        assertNull(socket.next())
        var isAlive: Boolean? = null
        socket.ping { isAlive = it }
        assertEquals(false, isAlive)
        socket.send("nobody hears this")
    }

    @Test
    fun aLocalCloseIsQuietAndSendsWhatWasWaiting() = runBlocking {
        val server = server()
        val socket = dial(server.url).opened()
        val peer = server.peer()
        socket.send("leave")
        socket.close(1000, "")
        socket.close(4000, "too late")
        socket.send("too late")
        assertNull(socket.next())
        assertEquals("leave", peer.receive()?.text)
        assertEquals(1000, peer.receive()?.closeCode)
        peer.send(8, byteArrayOf(0x03, 0xE8.toByte()))
        assertTrue(peer.sawTheEnd())
    }

    @Test
    fun refusesWhatBreaksTheProtocol() = runBlocking {
        val violations =
            listOf<Pair<Int, (RawServer.Peer) -> Unit>>(
                1002 to { it.write(byteArrayOf(0xC1.toByte(), 0)) },
                1002 to { it.write(byteArrayOf(0x81.toByte(), 0x81.toByte(), 0, 0, 0, 0, 0)) },
                1002 to { it.send(0, ByteArray(1)) },
                1002 to { it.send(3, ByteArray(1)) },
                1002 to { it.send(9, ByteArray(1), isLast = false) },
                1002 to {
                    it.send(1, ByteArray(1), isLast = false)
                    it.send(1, ByteArray(1))
                },
                1007 to { it.send(1, byteArrayOf(0xFF.toByte())) },
            )
        for ((code, violate) in violations) {
            val server = server()
            val socket = dial(server.url).opened()
            val peer = server.peer()
            violate(peer)
            assertEquals(code, assertIs<SocketEvent.Closed>(socket.next()).code)
            assertEquals(code, peer.receive()?.closeCode)
        }
    }

    @Test
    fun aHugeMessageIsRefusedByItsHeader() = runBlocking {
        val server = server()
        val socket = dial(server.url).opened()
        val peer = server.peer()
        // Two gigabytes are announced and none of them sent.
        peer.write(byteArrayOf(0x82.toByte(), 127, 0, 0, 0, 0, 0x7F, 0, 0, 0))
        assertEquals(SocketEvent.Closed(1009, "too_large"), socket.next())

        val pieces = dial(server.url).opened()
        val other = server.peer()
        other.send(2, ByteArray(700_000), isLast = false)
        try {
            other.send(0, ByteArray(700_000))
        } catch (_: IOException) {
            // The client may hang up as soon as it has read the header.
        }
        assertEquals(SocketEvent.Closed(1009, "too_large"), pieces.next())
    }

    // Dead paths

    @Test
    fun aPingIsAnsweredOrNot() = runBlocking {
        val server = server()
        val socket = dial(server.url).opened()
        val peer = server.peer()
        val first = CompletableFuture<Boolean>()
        socket.ping(first::complete)
        val ping = checkNotNull(peer.receive())
        assertEquals(9, ping.opcode)
        assertFalse(first.isDone)
        peer.send(10, ping.payload)
        assertTrue(first.value())

        val second = CompletableFuture<Boolean>()
        socket.ping(second::complete)
        socket.close()
        assertFalse(second.value())
    }

    @Test
    fun aHalfOpenConnectionIsNoticed() = runBlocking {
        val server = server()
        val dialer = OkHttpDialer(client, quietLimit = 200.milliseconds, answerLimit = 200.milliseconds)
        val socket = dial(server.url, dialer).opened()
        val peer = server.peer()
        // The other side is there, but nothing comes back from it any more.
        assertEquals(SocketEvent.Closed(1006, ""), socket.next())
        assertEquals(9, peer.receive()?.opcode)
        assertTrue(peer.sawTheEnd())
    }

    @Test
    fun aQuietRoomStaysOpen() = runBlocking {
        val server = server()
        val dialer = OkHttpDialer(client, quietLimit = 100.milliseconds, answerLimit = 300.milliseconds)
        val socket = dial(server.url, dialer).opened()
        val peer = server.peer()
        repeat(4) { peer.send(10, checkNotNull(peer.receive()).also { assertEquals(9, it.opcode) }.payload) }
        peer.send("still here")
        assertEquals(SocketEvent.Text("still here"), socket.next())
    }

    // A full path

    @Test
    fun aSlowReaderSlowsTheServerDownAndLosesNothing() = runBlocking {
        val server = server()
        val dialer = OkHttpDialer(client, quietLimit = 200.milliseconds, answerLimit = 200.milliseconds)
        val socket = dial(server.url, dialer).opened()
        val peer = server.peer()
        val written = AtomicInteger()
        val total = 400
        val filler = "x".repeat(100_000)
        val sending =
            CompletableFuture.runAsync {
                repeat(total) {
                    peer.send("$it $filler")
                    written.incrementAndGet()
                }
            }
        // Longer than a silent connection may last. This one is not silent, only behind.
        Thread.sleep(1000)
        assertTrue(written.get() < total, "All ${written.get()} messages were taken into memory")
        repeat(total) { assertTrue(assertIs<SocketEvent.Text>(socket.next()).text.startsWith("$it ")) }
        sending.value()
        assertNull(withTimeoutOrNull(50) { socket.next() })
    }

    @Test
    fun countsWhatTheServerDoesNotTake() = runBlocking {
        val server = server()
        val socket = dial(server.url).opened()
        val peer = server.peer()
        val started = System.nanoTime()
        repeat(200) { socket.send(ByteArray(100_000)) }
        assertTrue(System.nanoTime() - started < 2_000_000_000, "Sending never waits")
        assertTrue(socket.bufferedBytes > 1_000_000)
        repeat(200) { assertEquals(100_000, peer.receive()?.payload?.size) }
        eventually { socket.bufferedBytes == 0 }
    }

    @Test
    fun leavesNoThreadBehind() = runBlocking {
        val server = server()
        val sockets = List(5) { dial(server.url).opened() }
        // Nobody answers these close frames, as on a dead path.
        sockets.forEach { it.close() }
        val end = System.nanoTime() + 8.seconds.inWholeNanoseconds

        fun left() = Thread.getAllStackTraces().keys.count { it.name.startsWith("onvo-room") && it.isAlive }
        while (left() > 0 && System.nanoTime() < end) Thread.sleep(50)
        assertEquals(0, left())
    }
}
