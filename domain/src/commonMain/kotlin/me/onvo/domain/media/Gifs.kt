package me.onvo.domain.media

import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult

/** A moving picture from the GIF library. */
data class Gif(
    val id: String,
    /** What the picture shows, for people who cannot see it. */
    val title: String,
    /** Small and moving, for the grid. */
    val previewUrl: String,
    /** An animated WebP, the only moving format that uploads accept. */
    val webpUrl: String,
    val width: Int,
    val height: Int,
)

interface GifRepository {
    /** False when this build has no key for the GIF library. The button then stays away. */
    val isAvailable: Boolean

    /** What is popular now when [query] is blank. */
    suspend fun search(
        query: String,
        offset: Int = 0,
    ): AppResult<List<Gif>, AppError>

    /** The animated file of [gif], ready for an upload as `image/webp`. */
    suspend fun download(gif: Gif): AppResult<ByteArray, AppError>
}
