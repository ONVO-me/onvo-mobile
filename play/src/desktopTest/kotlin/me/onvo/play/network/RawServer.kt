package me.onvo.play.network

import java.io.Closeable
import java.io.DataInputStream
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import okio.ByteString.Companion.encodeUtf8

/** A WebSocket server that does exactly what a test says, also what no real server would do. */
class RawServer(
    private val answerUpgrade: (Peer) -> Unit = { it.accept() },
) : Closeable {
    private val server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    private val peers = LinkedBlockingQueue<Peer>()
    private val opened = ArrayList<Socket>()
    val url = "ws://127.0.0.1:${server.localPort}/v3/play/socket"

    init {
        thread(isDaemon = true) {
            try {
                while (true) {
                    val peer = Peer(server.accept())
                    synchronized(opened) { opened += peer.socket }
                    peer.readRequest()
                    answerUpgrade(peer)
                    peers += peer
                }
            } catch (_: IOException) {
                // Closed at the end of the test.
            }
        }
    }

    /** The next connection, once its upgrade was answered. */
    fun peer(): Peer = checkNotNull(peers.poll(5, TimeUnit.SECONDS)) { "Nobody connected" }

    override fun close() {
        server.close()
        synchronized(opened) { opened.forEach { it.close() } }
    }

    class Frame(
        val opcode: Int,
        val payload: ByteArray,
    ) {
        val text get() = payload.decodeToString()
        val closeCode get() = (payload[0].toInt() and 0xFF shl 8) or (payload[1].toInt() and 0xFF)
    }

    class Peer(
        val socket: Socket,
    ) {
        private val input = DataInputStream(socket.getInputStream().buffered())
        private val output = socket.getOutputStream()
        val headers = HashMap<String, String>()

        fun readRequest() {
            input.readLine()
            while (true) {
                val line = input.readLine()
                if (line.isNullOrEmpty()) return
                headers[line.substringBefore(':').lowercase()] = line.substringAfter(':').trim()
            }
        }

        fun accept(
            extra: String = headers["sec-websocket-protocol"]?.let { "Sec-WebSocket-Protocol: $it\r\n" }.orEmpty(),
            key: String = headers["sec-websocket-key"].orEmpty(),
        ) {
            val accept = (key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").encodeUtf8().sha1().base64()
            val upgrade = "HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n"
            write("${upgrade}Sec-WebSocket-Accept: $accept\r\n$extra\r\n")
        }

        fun write(text: String) = write(text.encodeToByteArray())

        fun write(bytes: ByteArray) {
            output.write(bytes)
            output.flush()
        }

        fun send(
            opcode: Int,
            payload: ByteArray,
            isLast: Boolean = true,
        ) {
            val size = payload.size
            val header =
                when {
                    size < 126 -> byteArrayOf(size.toByte())
                    size < 65_536 -> byteArrayOf(126, (size shr 8).toByte(), size.toByte())
                    else ->
                        byteArrayOf(
                            127,
                            0,
                            0,
                            0,
                            0,
                            (size shr 24).toByte(),
                            (size shr 16).toByte(),
                            (size shr 8).toByte(),
                            size.toByte(),
                        )
                }
            write(byteArrayOf(((if (isLast) 0x80 else 0) or opcode).toByte()) + header + payload)
        }

        fun send(text: String) = send(1, text.encodeToByteArray())

        /** The next frame of the client. Null when it ended the connection. */
        fun receive(): Frame? {
            val first = input.read()
            if (first < 0) return null
            check(first and 0x70 == 0)
            val second = input.read()
            check(second and 0x80 != 0) { "A client has to mask its frames" }
            val size =
                when (val short = second and 0x7F) {
                    126 -> input.readUnsignedShort()
                    127 -> input.readLong().toInt()
                    else -> short
                }
            val mask = ByteArray(4).also(input::readFully)
            val payload = ByteArray(size).also(input::readFully)
            for (index in payload.indices) payload[index] = (payload[index].toInt() xor mask[index and 3].toInt()).toByte()
            return Frame(first and 0x0F, payload)
        }

        /** Whether the client has ended the connection. Skips what it sent before. */
        fun sawTheEnd(): Boolean = try {
            socket.soTimeout = 5000
            while (input.read() >= 0) Unit
            true
        } catch (_: java.net.SocketTimeoutException) {
            false
        } catch (_: IOException) {
            true
        }
    }
}
