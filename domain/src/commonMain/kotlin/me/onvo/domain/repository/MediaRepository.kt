package me.onvo.domain.repository

import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.domain.feature.media.UploadedMedia
import me.onvo.domain.feature.media.DownloadedMedia

/**
 * Uploads picked media (e.g. a SendBox image attachment) to the backend and returns a
 * remote URL the caller can reference when creating a post/message. The upload permit must match
 * the kind of message being published.
 */
interface MediaRepository {
    /** Uploads the image at [localPath] and returns its served URL. */
    suspend fun uploadImage(localPath: String): AppResult<String, AppError>

    suspend fun uploadPng(bytes: ByteArray, isDrawing: Boolean, forReply: Boolean = false): AppResult<UploadedMedia, AppError> =
        AppResult.failure(AppError.Network.ClientError(501, "PNG upload unavailable"))

    suspend fun uploadImageMedia(localPath: String, forReply: Boolean = false): AppResult<UploadedMedia, AppError> =
        AppResult.failure(AppError.Network.ClientError(501, "Image upload unavailable"))

    suspend fun downloadImage(messageId: String): AppResult<DownloadedMedia, AppError> =
        AppResult.failure(AppError.Network.ClientError(501, "Image download unavailable"))
}
