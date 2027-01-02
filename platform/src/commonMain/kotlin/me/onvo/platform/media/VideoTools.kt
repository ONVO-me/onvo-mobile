package me.onvo.platform.media

/** Facts read from a local video file. */
data class VideoFacts(
    val durationSec: Double,
    val width: Int,
    val height: Int,
    val bytes: Long,
    val mime: String,
    val fileName: String,
)

/** Transcoding ceiling returned by `/v3/uploads/permit`. */
data class VideoShrinkRules(
    val maxBytes: Long,
    val height: Int,
    val bitrateKbps: Int = 4000,
    val fps: Int = 30,
)

enum class VideoProblem { Unreadable, TooLarge }

class VideoFailure(
    val problem: VideoProblem,
    cause: Throwable? = null,
) : Exception(problem.name, cause)

/** Platform video inspection, frame extraction, lossless trimming and size-capped compression. */
interface VideoTools {
    suspend fun inspect(path: String): VideoFacts?

    suspend fun frame(
        path: String,
        atSeconds: Double = 0.1,
        maxPixels: Int = 1920,
    ): ByteArray?

    suspend fun thumbnails(
        path: String,
        count: Int = 9,
        maxPixels: Int = 160,
    ): List<ByteArray>

    /** Losslessly cuts `[startSec, endSec]` into a fresh temp file (stripping metadata). */
    suspend fun trim(
        path: String,
        startSec: Double,
        endSec: Double,
    ): String

    /** Downscales/transcodes (and optionally cuts) until output fits within [rules.maxBytes]. */
    suspend fun shrink(
        path: String,
        rules: VideoShrinkRules,
        facts: VideoFacts,
        startSec: Double? = null,
        endSec: Double? = null,
        onProgress: (Float) -> Unit = {},
    ): String
}
