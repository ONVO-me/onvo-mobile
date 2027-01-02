package me.onvo.platform.media

internal actual fun createVideoTools(): VideoTools = DesktopVideoTools()

private class DesktopVideoTools : VideoTools {
    override suspend fun inspect(path: String): VideoFacts? = null

    override suspend fun frame(
        path: String,
        atSeconds: Double,
        maxPixels: Int,
    ): ByteArray? = null

    override suspend fun thumbnails(
        path: String,
        count: Int,
        maxPixels: Int,
    ): List<ByteArray> = emptyList()

    override suspend fun trim(
        path: String,
        startSec: Double,
        endSec: Double,
    ): String = throw VideoFailure(VideoProblem.Unreadable)

    override suspend fun shrink(
        path: String,
        rules: VideoShrinkRules,
        facts: VideoFacts,
        startSec: Double?,
        endSec: Double?,
        onProgress: (Float) -> Unit,
    ): String = throw VideoFailure(VideoProblem.Unreadable)
}
