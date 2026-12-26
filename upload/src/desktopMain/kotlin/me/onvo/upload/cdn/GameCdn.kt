package me.onvo.upload.cdn

import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Lets one archive onto the CDN. The token is a secret: it stays in memory and goes to the CDN only. */
class CdnPermit(
    val uploadId: String,
    val token: String,
    val url: String,
) {
    override fun toString() = "CdnPermit"
}

class CdnException(
    val reason: Reason,
    cause: Throwable? = null,
) : IOException(reason.name, cause) {
    enum class Reason {
        /** No answer, even after another try. Going on later is safe. */
        Offline,

        /** The CDN has trouble. Going on later is safe. */
        Unavailable,

        /** The token does not count any more. A new permit for the same archive goes on. */
        PermitEnded,

        /** This upload is over or holds something else. Only a new archive helps. */
        Unusable,

        /** Everything arrived, but the check takes longer than usual. */
        Slow,
        Refused,
    }
}

/**
 * Sends one archive to the CDN in pieces. The CDN remembers what arrived, so a transfer that was
 * cut off goes on after the last piece, also after hours and after the end of the app.
 */
class GameCdn(
    private val transport: CdnTransport,
    /** The token goes to exactly this address and nowhere else. */
    private val address: String = ADDRESS,
    private val sleep: suspend (Duration) -> Unit = { delay(it) },
) {
    /** What the CDN knows about an upload. */
    @Serializable
    private data class Job(
        val id: String,
        val status: String,
        val chunkBytes: Long,
        val files: List<Stored>,
    ) {
        val isOver: Boolean get() = status in setOf("failed", "expired", "canceled", "cleaning")
    }

    @Serializable
    private data class Stored(
        val id: String,
        val name: String,
        val size: Long,
        val received: Long,
        /** By the place where they begin. */
        val chunks: Map<String, Chunk>? = null,
    )

    @Serializable
    private data class Chunk(
        val bytes: Long,
        @SerialName("sha256") val digest: String,
    )

    @Serializable
    private data class Answer(
        val upload: Job? = null,
        val received: Long? = null,
    )

    /** The CDN and the phone disagree about what has arrived. Asking again settles it. */
    private class OutOfStep : Exception()

    /**
     * Returns when the CDN has the whole archive and has checked it.
     * @param progress the bytes that are there. It starts with what arrived earlier.
     */
    suspend fun transfer(
        archive: File,
        size: Long,
        permit: CdnPermit,
        progress: (Long) -> Unit,
    ) = withContext(Dispatchers.IO) {
        if (permit.url != address || permit.token.isEmpty() || !isId(permit.uploadId)) throw CdnException(CdnException.Reason.Refused)
        if (archive.length() != size) throw CdnException(CdnException.Reason.Unusable)
        var disagreements = 0
        while (true) {
            var job = open(archive, size, permit)
            try {
                if (job.status == "receiving") {
                    sendRest(archive, size, job, permit, progress)
                    send("/${permit.uploadId}/complete", "POST", permit)
                } else {
                    progress(size)
                }
                var checks = 0
                while (job.status != "ready") {
                    if (checks++ == CHECKS) throw CdnException(CdnException.Reason.Slow)
                    job = state(send("/${permit.uploadId}", "GET", permit), permit)
                    if (job.status != "ready") sleep(500.milliseconds)
                }
                return@withContext
            } catch (_: OutOfStep) {
                if (++disagreements == ATTEMPTS) throw CdnException(CdnException.Reason.Unusable)
            }
        }
    }

    /** Begins the upload, or finds out how far it is. */
    private suspend fun open(
        archive: File,
        size: Long,
        permit: CdnPermit,
    ): Job {
        val job = state(send("", "POST", permit), permit)
        val file = job.files.singleOrNull() ?: throw CdnException(CdnException.Reason.Unusable)
        val isOurs =
            file.name == "game.zip" && file.size == size && file.received in 0..size && job.chunkBytes in 1..LARGEST_CHUNK && isId(file.id)
        if (!isOurs) throw CdnException(CdnException.Reason.Unusable)
        // What is there must be the same archive, or the CDN would check it for nothing.
        for ((place, chunk) in file.chunks.orEmpty()) {
            val start = place.toLongOrNull() ?: -1
            if (start < 0 ||
                chunk.bytes !in 1..LARGEST_CHUNK ||
                start > size - chunk.bytes
            ) {
                throw CdnException(CdnException.Reason.Unusable)
            }
            currentCoroutineContext().ensureActive()
            if (digest(FileSlice(archive, start, chunk.bytes)) != chunk.digest) throw CdnException(CdnException.Reason.Unusable)
        }
        return job
    }

    private fun state(
        answer: Answer,
        permit: CdnPermit,
    ): Job = answer.upload?.takeIf { it.id == permit.uploadId && !it.isOver } ?: throw CdnException(CdnException.Reason.Unusable)

    private suspend fun sendRest(
        archive: File,
        size: Long,
        job: Job,
        permit: CdnPermit,
        progress: (Long) -> Unit,
    ) {
        val file = job.files.single()
        var start = file.received
        progress(start)
        while (start < size) {
            val slice = FileSlice(archive, start, minOf(job.chunkBytes, size - start))
            val answer = send("/${permit.uploadId}/files/${file.id}", "PUT", permit, slice) { progress(slice.start + it) }
            start += slice.size
            if (answer.received != start) throw OutOfStep()
            progress(start)
        }
    }

    /** An answer can get lost, so a request is repeated with the same bytes. */
    private suspend fun send(
        path: String,
        method: String,
        permit: CdnPermit,
        slice: FileSlice? = null,
        progress: (Long) -> Unit = {},
    ): Answer {
        val headers =
            buildMap {
                put("Authorization", "Bearer " + permit.token)
                if (slice != null) {
                    put("Upload-Offset", slice.start.toString())
                    put("Upload-Checksum", digest(slice))
                }
            }
        val request = CdnRequest(address + path, method, headers, slice)
        var failure = CdnException(CdnException.Reason.Offline)
        repeat(ATTEMPTS) { attempt ->
            if (attempt > 0) sleep((350 shl (attempt - 1)).milliseconds)
            currentCoroutineContext().ensureActive()
            val answer =
                try {
                    transport.send(request, progress)
                } catch (error: CancellationException) {
                    throw error
                } catch (error: IOException) {
                    currentCoroutineContext().ensureActive()
                    failure = CdnException(CdnException.Reason.Offline, error)
                    return@repeat
                }
            when (val status = answer.status) {
                in 200..299 -> return runCatching { JSON.decodeFromString<Answer>(answer.body) }
                    .getOrElse { throw CdnException(CdnException.Reason.Refused) }
                408, 429, in 500..599 -> failure = CdnException(CdnException.Reason.Unavailable)
                401, 403 -> throw CdnException(CdnException.Reason.PermitEnded)
                404, 410 -> throw CdnException(CdnException.Reason.Unusable)
                // Only a request that changes the upload can come at the wrong moment.
                409, 412, 416, 422 -> throw if (path.isNotEmpty() &&
                    method != "GET"
                ) {
                    OutOfStep()
                } else {
                    CdnException(CdnException.Reason.Refused)
                }
                else -> throw CdnException(CdnException.Reason.Refused, IOException("Status $status"))
            }
        }
        throw failure
    }

    companion object {
        const val ADDRESS = "https://cdn.oblien.com/api/uploads"
        private const val LARGEST_CHUNK = 32L * 1024 * 1024
        private const val ATTEMPTS = 3

        /** Every half second for three minutes. */
        private const val CHECKS = 360
        private val JSON = Json { ignoreUnknownKeys = true }

        /** It becomes a part of an address. */
        private fun isId(text: String): Boolean =
            text.length in 1..160 && text.all { it in '0'..'9' || it in 'A'..'Z' || it in 'a'..'z' || it == '-' || it == '_' }

        internal fun digest(slice: FileSlice): String {
            val digest = MessageDigest.getInstance("SHA-256")
            slice.read { part, count -> digest.update(part, 0, count) }
            return digest.digest().joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
        }
    }
}
