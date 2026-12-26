package me.onvo.play.bundles

import java.io.Closeable
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/** A tiny HTTP server on the loopback address, for downloads that go wrong in every way. */
class HTTPFixture : Closeable {
    class Request(
        val target: String,
        /** Lowercase. */
        val headers: String,
    )

    class Client(
        private val socket: Socket,
    ) {
        /** False once the client is gone. */
        fun write(data: ByteArray): Boolean = try {
            socket.getOutputStream().write(data)
            true
        } catch (_: IOException) {
            false
        }

        fun head(
            status: String,
            headers: Map<String, String>,
        ) {
            val lines = headers.map { "${it.key}: ${it.value}\r\n" }.joinToString("")
            write("HTTP/1.1 $status\r\n${lines}Connection: close\r\n\r\n".encodeToByteArray())
        }

        fun ok(body: ByteArray) {
            head("200 OK", mapOf("Content-Length" to body.size.toString()))
            write(body)
        }

        fun fail(status: String) = head(status, mapOf("Content-Length" to "0"))
    }

    private val listener = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
    private val answers = ConcurrentHashMap<String, (Request, Client) -> Unit>()
    private val log = CopyOnWriteArrayList<Request>()

    val url = "http://127.0.0.1:${listener.localPort}"
    val requests: List<Request> get() = log.toList()
    val targets: List<String> get() = requests.map { it.target.substringBefore('?') }

    init {
        thread(isDaemon = true) {
            while (true) {
                val socket =
                    try {
                        listener.accept()
                    } catch (_: IOException) {
                        break
                    }
                thread(isDaemon = true) { socket.use(::serve) }
            }
        }
    }

    /** Answers requests for a path, without its query. Sleeping in here slows down only this answer. */
    fun on(
        path: String,
        answer: (Request, Client) -> Unit,
    ) {
        answers[path] = answer
    }

    private fun serve(socket: Socket) {
        val head = StringBuilder()
        try {
            val input = socket.getInputStream()
            while (!head.endsWith("\r\n\r\n")) head.append(input.read().also { if (it < 0) return }.toChar())
        } catch (_: IOException) {
            return
        }
        val request = Request(head.split(" ")[1], head.toString().lowercase())
        log += request
        val client = Client(socket)
        answers[request.target.substringBefore('?')]?.invoke(request, client) ?: client.fail("404 Not Found")
        // Closing with unread input would reset the connection and lose what was sent.
        runCatching { socket.shutdownOutput() }
    }

    override fun close() = listener.close()
}
