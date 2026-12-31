package me.onvo.domain.media

import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.flow.StateFlow
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult

/**
 * What a picture is for. The server decides sizes and crops from it. It stores pictures only: there
 * is no kind for videos or sound.
 *
 * @property maxBytes larger files are refused.
 * @property maxPixels the longest side the largest crop of the server needs.
 */
enum class UploadKind(
    val wire: String,
    val maxBytes: Int,
    val maxPixels: Int,
) {
    Avatar("avatar", 2 shl 20, 1024),
    Header("header", 6 shl 20, 1920),
    Story("story", 6 shl 20, 1920),
    MessageMedia("message_media", 3 shl 20, 1600),
    ReplyMedia("reply_media", 3 shl 20, 1600),
    GameImage("game_image", 6 shl 20, 1920),
    DmImage("dm_image", 6 shl 20, 2048),
}

/** A file the CDN took. */
data class UploadedFile(
    /** Goes into the request that publishes it. The server looks the file up itself. */
    val id: String,
    /** For the preview. */
    val url: String,
    val mime: String,
    /** The crops by name: `profile_large`, `header_compact`, `story_thumb`, `game_card`. */
    val variants: ImmutableMap<String, String> = persistentMapOf(),
)

/** An upload that a screen can show, stop and start again. */
interface Upload {
    val state: StateFlow<UploadState>

    /** Waits for the end. A cancelled upload never ends in [UploadState.Done]. */
    suspend fun await(): AppResult<UploadedFile, AppError>

    /** Only does something after a failure or [cancel]. */
    fun retry()

    fun cancel()
}

sealed interface UploadState {
    /** The picture is made smaller. */
    data object Preparing : UploadState

    /** @property share from 0 to 1. At 1 the CDN makes the crops. */
    data class Sending(
        val share: Float,
    ) : UploadState

    data class Done(
        val file: UploadedFile,
    ) : UploadState

    data class Failed(
        val error: AppError,
    ) : UploadState

    data object Cancelled : UploadState
}

interface UploadsRepository {
    /**
     * Makes the picture small enough and uploads it. Cancelling the caller stops the transfer.
     *
     * @param picture a file as the phone has it: JPEG, PNG, WebP, HEIF or GIF. Place and camera do
     * not leave the phone.
     * @param onProgress from 0 to 1, on any thread.
     */
    suspend fun upload(
        picture: ByteArray,
        kind: UploadKind,
        onProgress: (Float) -> Unit = {},
    ): AppResult<UploadedFile, AppError>

    /** Starts an upload that goes on when the screen is left. */
    fun start(
        picture: ByteArray,
        kind: UploadKind,
    ): Upload
}
