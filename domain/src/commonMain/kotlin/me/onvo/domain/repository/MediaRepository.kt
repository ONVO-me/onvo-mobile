package me.onvo.domain.repository

import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.domain.feature.media.DownloadedMedia
import me.onvo.domain.feature.media.UploadPurpose
import me.onvo.domain.feature.media.UploadedMedia

/**
 * Uploads picked media (e.g. avatar, story, or message attachment) through server-minted CDN
 * permits and downloads authorized message media.
 *
 * Default bodies throw [UnsupportedOperationException] rather than returning a fake 501 network
 * error so partial test fakes in `:presentation` continue to compile while production bindings
 * implement every operation.
 */
interface MediaRepository {
    /** Uploads the image at [localPath] as message media and returns its served URL. */
    suspend fun uploadImage(localPath: String): AppResult<String, AppError>

    /** Downscales and uploads [bytes] for [purpose] (with [forReply] selecting `reply_media`). */
    suspend fun uploadImage(
        bytes: ByteArray,
        purpose: UploadPurpose,
        forReply: Boolean = false,
    ): AppResult<UploadedMedia, AppError> =
        throw UnsupportedOperationException("uploadImage(bytes, purpose) is not implemented")

    /** Uploads raw PNG [bytes] (such as a lossless drawing) without JPEG re-encoding. */
    suspend fun uploadPng(
        bytes: ByteArray,
        isDrawing: Boolean,
        forReply: Boolean = false,
    ): AppResult<UploadedMedia, AppError> =
        throw UnsupportedOperationException("uploadPng is not implemented")

    /** Reads, downscales, and uploads the image at [localPath] as message or reply media. */
    suspend fun uploadImageMedia(
        localPath: String,
        forReply: Boolean = false,
    ): AppResult<UploadedMedia, AppError> =
        throw UnsupportedOperationException("uploadImageMedia is not implemented")

    /** Reads, downscales, and uploads the image at [localPath] for the given [purpose]. */
    suspend fun uploadImageMedia(
        localPath: String,
        purpose: UploadPurpose,
        forReply: Boolean = false,
    ): AppResult<UploadedMedia, AppError> =
        throw UnsupportedOperationException("uploadImageMedia(localPath, purpose) is not implemented")

    /** Downloads authorized image bytes for [messageId]. */
    suspend fun downloadImage(messageId: String): AppResult<DownloadedMedia, AppError> =
        throw UnsupportedOperationException("downloadImage is not implemented")
}
