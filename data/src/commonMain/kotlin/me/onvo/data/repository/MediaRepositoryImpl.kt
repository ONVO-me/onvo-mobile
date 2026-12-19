package me.onvo.data.repository

import io.ktor.client.HttpClient
import io.ktor.client.request.prepareGet
import io.ktor.client.request.url
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.utils.io.readRemaining
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.io.readByteArray
import me.onvo.core.dispatcher.DefaultDispatcherProvider
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.data.config.BaseUrlProvider
import me.onvo.data.http.toAppError
import me.onvo.data.http.toAppErrorOrNull
import me.onvo.data.media.MediaUploader
import me.onvo.domain.feature.media.DownloadedMedia
import me.onvo.domain.feature.media.ImageDownscaler
import me.onvo.domain.feature.media.UploadPurpose
import me.onvo.domain.feature.media.UploadedMedia
import me.onvo.domain.repository.MediaRepository
import me.onvo.domain.session.SessionGeneration
import me.onvo.platform.storage.LocalFileReader

/** Server-authorized media transport. Account auth is confined to the API by ApiClientFactory. */
class MediaRepositoryImpl(
    private val http: HttpClient,
    @Suppress("unused") private val baseUrlProvider: BaseUrlProvider,
    private val fileReader: LocalFileReader,
    private val dispatchers: DispatcherProvider = DefaultDispatcherProvider(),
    private val downscaler: ImageDownscaler = ImageDownscaler.PassThrough,
    private val delayFn: suspend (Long) -> Unit = { millis -> delay(millis) },
) : MediaRepository {
    private val uploader =
        MediaUploader(
            http = http,
            downscaler = downscaler,
            delayFn = delayFn,
        )

    private data class DownloadKey(
        val session: Long,
        val messageId: Long,
    )

    private class DownloadFlight {
        lateinit var task: Deferred<AppResult<DownloadedMedia, AppError>>
        var waiters = 0
    }

    // Only overlapping transfers share bytes. A later viewer/save must authorize again.
    private val downloadLock = Mutex()
    private val downloads = mutableMapOf<DownloadKey, DownloadFlight>()

    override suspend fun uploadImage(localPath: String): AppResult<String, AppError> =
        when (val result = uploadImageMedia(localPath)) {
            is AppResult.Success -> AppResult.success(result.value.mediaUrl)
            is AppResult.Failure -> result
        }

    override suspend fun uploadImage(
        bytes: ByteArray,
        purpose: UploadPurpose,
        forReply: Boolean,
    ): AppResult<UploadedMedia, AppError> =
        uploader.uploadImage(bytes, purpose, forReply)

    override suspend fun uploadImageMedia(
        localPath: String,
        forReply: Boolean,
    ): AppResult<UploadedMedia, AppError> =
        uploadImageMedia(localPath, UploadPurpose.Message, forReply)

    override suspend fun uploadImageMedia(
        localPath: String,
        purpose: UploadPurpose,
        forReply: Boolean,
    ): AppResult<UploadedMedia, AppError> {
        return try {
            val generation = SessionGeneration.current
            val bytes = fileReader.readBytes(localPath) ?: return AppResult.failure(AppError.Local.NotFound(localPath))
            requireSession(generation)
            uploader.uploadImage(bytes, purpose, forReply)
        } catch (t: Throwable) {
            AppResult.failure(t.toAppError())
        }
    }

    override suspend fun uploadPng(
        bytes: ByteArray,
        isDrawing: Boolean,
        forReply: Boolean,
    ): AppResult<UploadedMedia, AppError> =
        uploader.uploadPng(bytes, isDrawing, forReply)

    override suspend fun downloadImage(messageId: String): AppResult<DownloadedMedia, AppError> {
        return try {
            val id =
                messageId.toLongOrNull()?.takeIf { it > 0 }
                    ?: return AppResult.failure(AppError.Network.ClientError(422, "Invalid message ID"))
            val key = DownloadKey(SessionGeneration.current, id)
            val flight =
                downloadLock.withLock {
                    requireSession(key.session)
                    (downloads[key] ?: newDownload(key).also { downloads[key] = it }).also {
                        it.waiters++
                    }
                }
            try {
                flight.task.start()
                flight.task.await().also { requireSession(key.session) }
            } finally {
                withContext(NonCancellable) {
                    downloadLock.withLock {
                        flight.waiters--
                        if (flight.waiters == 0) {
                            if (downloads[key] === flight) downloads.remove(key)
                            flight.task.cancel()
                        }
                    }
                }
            }
        } catch (t: Throwable) {
            AppResult.failure(t.toAppError())
        }
    }

    private fun newDownload(key: DownloadKey): DownloadFlight {
        val flight = DownloadFlight()
        // A single scrolling row can disappear without cancelling another row's transfer.
        // The last waiter cancels the task; its short-lived owner completes with it.
        val owner = SupervisorJob()
        flight.task =
            CoroutineScope(owner + dispatchers.io).async(start = CoroutineStart.LAZY) {
                try {
                    downloadAuthorizedImage(key)
                } finally {
                    withContext(NonCancellable) {
                        downloadLock.withLock {
                            if (downloads[key] === flight) downloads.remove(key)
                        }
                    }
                }
            }
        flight.task.invokeOnCompletion { owner.complete() }
        return flight
    }

    private suspend fun downloadAuthorizedImage(key: DownloadKey): AppResult<DownloadedMedia, AppError> {
        return coroutineScope {
            val requestScope = this
            val sessionGuard =
                launch(start = CoroutineStart.UNDISPATCHED) {
                    SessionGeneration.state.first { it != key.session }
                    requestScope.cancel(CancellationException("Account changed"))
                }
            try {
                requireSession(key.session)
                readImage(key)
            } finally {
                sessionGuard.cancel()
            }
        }
    }

    // The request and bounded stream aggregation both run on the injected IO dispatcher.
    private suspend fun readImage(key: DownloadKey): AppResult<DownloadedMedia, AppError> {
        return try {
            http.prepareGet { url("messages/${key.messageId}/media/download") }.execute { response ->
                if (response.status.value !in 200..299) {
                    return@execute AppResult.failure(response.toAppErrorOrNull(response.bodyAsText())!!)
                }
                val type = response.headers[HttpHeaders.ContentType]?.substringBefore(';')?.trim()?.lowercase()
                val ext =
                    imageExtensions[type]
                        ?: return@execute AppResult.failure(AppError.Network.ClientError(415, "Unsupported image"))
                if ((response.headers[HttpHeaders.ContentLength]?.toLongOrNull() ?: 0) > MAX_DOWNLOAD_BYTES) {
                    return@execute AppResult.failure(AppError.Network.ClientError(413, "Image exceeds 10 MiB"))
                }
                val bytes = response.bodyAsChannel().readRemaining((MAX_DOWNLOAD_BYTES + 1).toLong()).readByteArray()
                requireSession(key.session)
                if (bytes.isEmpty() || bytes.size > MAX_DOWNLOAD_BYTES) {
                    return@execute AppResult.failure(AppError.Network.ClientError(413, "Invalid image size"))
                }
                AppResult.success(DownloadedMedia(bytes, type!!, "onvo-image-${key.messageId}.$ext"))
            }
        } catch (t: Throwable) {
            AppResult.failure(t.toAppError())
        }
    }
}

private const val MAX_DOWNLOAD_BYTES = 10 * 1024 * 1024
private val imageExtensions =
    mapOf(
        "image/png" to "png",
        "image/jpeg" to "jpg",
        "image/webp" to "webp",
        "image/gif" to "gif",
        "image/avif" to "avif",
    )

internal fun requireSession(generation: Long) {
    if (generation != SessionGeneration.current) throw CancellationException("Account changed")
}

internal suspend fun uploadPngMedia(
    http: HttpClient,
    bytes: ByteArray,
    isDrawing: Boolean,
    forReply: Boolean = false,
): AppResult<UploadedMedia, AppError> =
    MediaUploader(http).uploadPng(bytes, isDrawing, forReply)

/** The trusted API mints a scoped permit; no access/refresh token is sent to the CDN. */
internal suspend fun uploadPermitMedia(
    http: HttpClient,
    bytes: ByteArray,
    kind: String,
    mimeType: String,
): AppResult<UploadedMedia, AppError> =
    MediaUploader(http).uploadPermit(bytes, kind, mimeType)
