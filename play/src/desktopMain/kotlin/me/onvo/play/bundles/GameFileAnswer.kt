package me.onvo.play.bundles

import java.io.IOException
import java.io.InputStream
import me.onvo.play.contract.PlayError
import me.onvo.play.storage.ReadableFile

/** What a page gets for a file: a status, headers, and a piece of the file. */
class GameFileAnswer internal constructor(
    /** The whole `Content-Type`. */
    val type: String,
    private val place: GameFiles.Place,
    range: ByteRange,
    private val content: ReadableFile,
) {
    val status: Int
    val reason: String
    val headers: Map<String, String>

    /** `type` without its parameters, as a `WebResourceResponse` wants it. */
    val mimeType: String = type.substringBefore(';')

    val encoding: String? = type.substringAfter("charset=", "").ifEmpty { null }

    /** [headers] without those that a `WebResourceResponse` writes by itself. */
    val webViewHeaders: Map<String, String>

    /** Bytes that follow the headers. */
    val count: Long

    /** Where they begin in the file of the game. */
    private val offset: Long

    init {
        val headers = LinkedHashMap(sharedHeaders)
        headers["Content-Type"] = type
        val contentRange: String?
        when (range) {
            is ByteRange.Whole -> {
                status = 200
                reason = "OK"
                offset = 0
                count = place.count
                contentRange = null
            }
            is ByteRange.Part -> {
                status = 206
                reason = "Partial Content"
                offset = range.first
                count = range.last - range.first + 1
                contentRange = "bytes ${range.first}-${range.last}/${place.count}"
                headers["Content-Range"] = contentRange
            }
            is ByteRange.Outside -> {
                status = 416
                reason = "Range Not Satisfiable"
                offset = 0
                count = 0
                contentRange = "bytes */${place.count}"
                headers["Content-Range"] = contentRange
            }
        }
        headers["Content-Length"] = count.toString()
        this.headers = headers
        // Avoid allocating a fresh Map + Set per WebView request on the 99% whole-file path.
        this.webViewHeaders =
            if (contentRange == null) {
                sharedHeaders
            } else {
                LinkedHashMap<String, String>(sharedHeaders.size + 1).apply {
                    putAll(sharedHeaders)
                    put("Content-Range", contentRange)
                }
            }
    }

    /** The body: exactly [count] bytes. It reads from the disk piece by piece. */
    fun open(): InputStream = FileStream(start = offset, available = count)

    /**
     * The body for a `WebResourceResponse`.
     *
     * A web view that asked for a range treats every stream as the whole file: it takes
     * `available()` for the size of the file and skips to the range by itself. So this stream
     * starts at the beginning of the file and ends where the range ends.
     */
    fun openForWebView(): InputStream = FileStream(start = 0, available = if (status == 416) 0 else place.count)

    /** The bytes of one file from `start` to the end of the answer. Has one reader at a time. */
    private inner class FileStream(
        start: Long,
        /** What the reader is told while nothing was read yet. */
        private val available: Long,
    ) : InputStream() {
        private val end = offset + count
        private var position = start
        private var hasStarted = false
        private var isClosed = false

        // Web views ask for small pieces, and every one of them would be a visit to the disk.
        private var buffer = ByteArray(0)
        private var bufferStart = 0L
        private var bufferCount = 0

        override fun available(): Int = (if (hasStarted) end - position else available).coerceIn(0, Int.MAX_VALUE.toLong()).toInt()

        override fun skip(n: Long): Long {
            val skipped = n.coerceIn(0, maxOf(0, end - position))
            position += skipped
            return skipped
        }

        override fun read(): Int {
            val byte = ByteArray(1)
            return if (read(byte, 0, 1) < 0) -1 else byte[0].toInt() and 0xFF
        }

        override fun read(
            b: ByteArray,
            off: Int,
            len: Int,
        ): Int {
            if (off < 0 || len < 0 || len > b.size - off) throw IndexOutOfBoundsException()
            if (isClosed) throw IOException("The stream is closed")
            if (len == 0) return 0
            hasStarted = true
            val left = end - position
            if (left <= 0) return -1
            val wanted = minOf(len.toLong(), left).toInt()
            if (wanted >= BUFFER) {
                load(b, off, wanted)
                position += wanted
                return wanted
            }
            var inside = position - bufferStart
            if (inside < 0 || inside >= bufferCount) {
                fill(minOf(BUFFER.toLong(), left).toInt())
                inside = 0
            }
            val part = minOf(wanted, bufferCount - inside.toInt())
            buffer.copyInto(b, off, inside.toInt(), inside.toInt() + part)
            position += part
            return part
        }

        private fun fill(count: Int) {
            if (buffer.size < count) buffer = ByteArray(count)
            bufferCount = 0
            load(buffer, 0, count)
            bufferStart = position
            bufferCount = count
        }

        private fun load(
            target: ByteArray,
            offset: Int,
            count: Int,
        ) {
            try {
                content.read(place.start + position, target, offset, count)
            } catch (error: PlayError) {
                // The only kind of exception that readers of streams expect.
                throw IOException("The game is closed or its files can not be read", error)
            }
        }

        override fun close() {
            isClosed = true
            buffer = ByteArray(0)
        }
    }

    private companion object {
        const val BUFFER = 1 shl 16

        val sharedHeaders =
            mapOf(
                "Accept-Ranges" to "bytes",
                // The sandbox gives the page the origin "null". With these it may use its own files
                // everywhere: as modules, as fonts, and for pictures it draws from.
                "Access-Control-Allow-Origin" to "null",
                "Access-Control-Allow-Credentials" to "true",
                "Access-Control-Expose-Headers" to "Content-Length, Content-Range, Accept-Ranges",
                // Asked for before some ranges, such as the last bytes of a file.
                "Access-Control-Allow-Headers" to "*, Range",
                "Access-Control-Max-Age" to "86400",
                // A file that is ever opened as a page of its own is as locked up as the game.
                "Content-Security-Policy" to "sandbox",
                "Cache-Control" to "max-age=86400",
            )
    }
}
