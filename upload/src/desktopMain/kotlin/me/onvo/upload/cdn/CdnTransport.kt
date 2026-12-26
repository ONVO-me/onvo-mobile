package me.onvo.upload.cdn

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.CookieJar
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.BufferedSink

/** A part of a file. A piece can have 32 MiB, so it is never in memory as a whole. */
class FileSlice(
    val file: File,
    val start: Long,
    val size: Long,
) {
    /** Hands out the bytes in small parts. The array is used again for the next one. */
    inline fun read(take: (ByteArray, Int) -> Unit) {
        RandomAccessFile(file, "r").use { input ->
            input.seek(start)
            val part = ByteArray(PART)
            var rest = size
            while (rest > 0) {
                val count = input.read(part, 0, minOf(rest, PART.toLong()).toInt())
                if (count < 0) throw IOException("The archive is shorter than expected")
                rest -= count
                take(part, count)
            }
        }
    }

    companion object {
        const val PART = 64 * 1024
    }
}

class CdnRequest(
    val url: String,
    val method: String,
    val headers: Map<String, String>,
    /** Without one a POST sends an empty JSON object. */
    val slice: FileSlice? = null,
) {
    /** The headers hold a token. */
    override fun toString() = "$method request to the CDN"
}

class CdnAnswer(
    val status: Int,
    val body: String,
)

fun interface CdnTransport {
    /**
     * Sends one request without following redirects, which would carry the token to another host.
     * @param progress counts the bytes of the body that left the phone. Runs on any thread.
     * @throws IOException when there is no answer.
     */
    suspend fun send(
        request: CdnRequest,
        progress: (Long) -> Unit,
    ): CdnAnswer
}

/** Apart from everything else the app loads: no cookies, no cache, none of the app's headers. */
class OkHttpCdnTransport : CdnTransport {
    private val client by lazy {
        OkHttpClient
            .Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .cookieJar(CookieJar.NO_COOKIES)
            .cache(null)
            .retryOnConnectionFailure(true)
            // Silence between two packets, and one piece of up to 32 MiB on a slow connection.
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(120, TimeUnit.SECONDS)
            .callTimeout(15, TimeUnit.MINUTES)
            .build()
    }

    override suspend fun send(
        request: CdnRequest,
        progress: (Long) -> Unit,
    ): CdnAnswer {
        val body = request.slice?.let { SliceBody(it, progress) } ?: "{}".toRequestBody(JSON).takeIf { request.method == "POST" }
        val call =
            client.newCall(
                Request
                    .Builder()
                    .url(request.url)
                    .method(request.method, body)
                    .apply {
                        request.headers.forEach { (name, value) -> header(name, value) }
                    }.build(),
            )
        return suspendCancellableCoroutine { waiting ->
            waiting.invokeOnCancellation { call.cancel() }
            call.enqueue(
                object : Callback {
                    override fun onFailure(
                        call: Call,
                        e: IOException,
                    ) = waiting.resumeWithException(e)

                    override fun onResponse(
                        call: Call,
                        response: Response,
                    ) {
                        val answer =
                            runCatching {
                                response.use {
                                    CdnAnswer(
                                        it.code,
                                        it.body.source().let { source ->
                                            source.request(LARGEST_ANSWER)
                                            source.buffer.readUtf8()
                                        },
                                    )
                                }
                            }
                        answer.fold(waiting::resume) { waiting.resumeWithException(it as? IOException ?: IOException(it)) }
                    }
                },
            )
        }
    }

    private class SliceBody(
        private val slice: FileSlice,
        private val progress: (Long) -> Unit,
    ) : RequestBody() {
        override fun contentType() = BYTES

        override fun contentLength() = slice.size

        override fun writeTo(sink: BufferedSink) {
            var sent = 0L
            slice.read { part, count ->
                sink.write(part, 0, count)
                // Without this the count would run ahead of what really left.
                sink.flush()
                sent += count
                progress(sent)
            }
        }
    }

    private companion object {
        val JSON = "application/json".toMediaType()
        val BYTES = "application/octet-stream".toMediaType()
        const val LARGEST_ANSWER = 1L shl 20
    }
}
