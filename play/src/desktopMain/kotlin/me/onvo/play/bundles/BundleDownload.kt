package me.onvo.play.bundles

import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import me.onvo.play.contract.PlayError
import me.onvo.play.crypto.SHA256Hasher
import me.onvo.play.network.PlayHTTP
import me.onvo.play.network.address
import me.onvo.play.network.perform
import me.onvo.play.storage.WritableFile
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okio.Buffer
import okio.ForwardingSource
import okio.GzipSource
import okio.buffer

/**
 * Plain GETs for public files: no cookies, credentials or cache, no redirects, and a limit on the
 * decoded bytes that holds while they arrive.
 */
internal class BundleDownload(
    private val rules: Rules,
    client: OkHttpClient = PlayHTTP.client,
) {
    /** How a download may use the network. */
    class Rules(
        /** Time without a new byte before a connection counts as failed. */
        val patience: Duration = 15.seconds,
        /** How long to wait before each new connection when one brought nothing at all. */
        val pauses: List<Duration> = listOf(500.milliseconds, 1.seconds, 2.seconds, 4.seconds),
        /** Asked before every piece. It may wait, or throw to end the download. */
        val beforePiece: () -> Unit = {},
    )

    private val client =
        client
            .newBuilder()
            .connectTimeout(rules.patience.inWholeMilliseconds, TimeUnit.MILLISECONDS)
            .readTimeout(rules.patience.inWholeMilliseconds, TimeUnit.MILLISECONDS)
            .build()

    /** A small file, in memory. */
    suspend fun fetch(
        url: String,
        limit: Long,
        progress: (Double) -> Unit = {},
    ): ByteArray {
        val data = ByteArrayOutputStream()
        run(url, limit, start = 0, isCompressible = true, progress) { bytes, count -> data.write(bytes, 0, count) }
        return data.toByteArray()
    }

    /**
     * A large file, straight to the disk. Connections end when the person changes to another
     * network or the system stops the app for a while, so what has arrived is kept and only the
     * rest is asked for again.
     * @param size of the whole file.
     * @param digest of what `file` holds already. It takes in the rest.
     */
    suspend fun fetch(
        url: String,
        file: WritableFile,
        size: Long,
        digest: SHA256Hasher,
        progress: (Double) -> Unit,
    ) {
        val first = file.count
        val pauses = rules.pauses.toMutableList()
        while (file.count < size) {
            val start = file.count
            try {
                run(url, size, start, isCompressible = false, progress) { bytes, count ->
                    file.write(bytes, 0, count)
                    digest.update(bytes, 0, count)
                }
                return
            } catch (error: PlayError) {
                // Without a status it was the connection, not the server.
                if (error.code !in cuts) throw error
                if (file.count - start >= LEAST_GAIN) {
                    pauses.clear()
                    pauses += rules.pauses
                } else {
                    // Silence takes long to notice, so it uses up the patience sooner.
                    if (error == PlayError.timeout) pauses.removeFirstOrNull()
                    val pause = pauses.removeFirstOrNull()
                    // When not even the first connection worked, nothing says that another one would.
                    if (start == first || pause == null) throw error
                    delay(pause)
                }
            }
        }
    }

    private suspend fun run(
        url: String,
        limit: Long,
        start: Long,
        isCompressible: Boolean,
        progress: (Double) -> Unit,
        take: (ByteArray, Int) -> Unit,
    ) {
        val request =
            Request
                .Builder()
                .url(
                    address(url) ?: throw PlayError("missing"),
                ).header("Accept-Encoding", if (isCompressible) "gzip" else "identity")
        if (start > 0) request.header("Range", "bytes=$start-")
        val context = currentCoroutineContext()
        client.newCall(request.build()).performDownload { response ->
            check(response, limit, start)
            // The length is that of the bytes on the wire, which a compressed answer has fewer of.
            val expected = response.body.contentLength()
            var arrived = 0L
            val wire =
                object : ForwardingSource(response.body.source()) {
                    override fun read(
                        sink: Buffer,
                        byteCount: Long,
                    ) = super.read(sink, byteCount).also { if (it > 0) arrived += it }
                }
            val isGzip = response.header("Content-Encoding").equals("gzip", ignoreCase = true)
            val source = (if (isGzip) GzipSource(wire) else wire).buffer()
            val piece = ByteArray(PIECE)
            var received = start
            while (true) {
                context.ensureActive()
                rules.beforePiece()
                val count = source.read(piece)
                if (count < 0) break
                received += count
                if (received > limit) throw PlayError("too_large")
                take(piece, count)
                if (expected > 0) progress(((start + arrived).toDouble() / (start + expected)).coerceAtMost(1.0))
            }
        }
    }

    private suspend fun Call.performDownload(read: (Response) -> Unit) = try {
        perform(read)
    } catch (error: PlayError) {
        throw if (error == PlayError.serviceUnavailable) PlayError("unavailable") else error
    }

    private fun check(
        response: Response,
        limit: Long,
        start: Long,
    ) {
        val status = response.code
        if (status !in 200..299) throw PlayError(if (status >= 500 || status == 429) "unavailable" else "missing", status = status)
        // The whole file again does not belong behind what is there.
        val isRest = response.header("Content-Range")?.startsWith("bytes $start-") == true
        if (start > 0 && !isRest) throw PlayError("unavailable")
        if (response.body.contentLength() > limit - start) throw PlayError("too_large")
    }

    private companion object {
        const val PIECE = 1 shl 16

        /** Bytes a connection has to bring to count as one that works. */
        const val LEAST_GAIN = 256L shl 10
        val cuts = setOf("offline", "timeout")
    }
}
