package me.onvo.data.repository

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.prepareGet
import io.ktor.client.request.header
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.client.request.forms.MultiPartFormDataContent
import io.ktor.client.request.forms.formData
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.Headers
import io.ktor.http.Url
import io.ktor.http.contentType
import io.ktor.utils.io.readRemaining
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.io.readByteArray
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import me.onvo.core.dispatcher.DefaultDispatcherProvider
import me.onvo.core.dispatcher.DispatcherProvider
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.data.config.BaseUrlProvider
import me.onvo.data.http.Envelope
import me.onvo.data.http.toAppError
import me.onvo.data.http.toAppErrorOrNull
import me.onvo.domain.feature.media.DownloadedMedia
import me.onvo.domain.feature.media.UploadedMedia
import me.onvo.domain.repository.MediaRepository
import me.onvo.domain.session.SessionGeneration
import me.onvo.platform.storage.LocalFileReader
import kotlin.coroutines.cancellation.CancellationException

/** Server-authorized media transport. Account auth is confined to the API by ApiClientFactory. */
class MediaRepositoryImpl(
    private val http: HttpClient,
    @Suppress("unused") private val baseUrlProvider: BaseUrlProvider,
    private val fileReader: LocalFileReader,
    private val dispatchers: DispatcherProvider = DefaultDispatcherProvider(),
) : MediaRepository {
    private data class DownloadKey(val session: Long, val messageId: Long)
    private class DownloadFlight {
        lateinit var task: Deferred<AppResult<DownloadedMedia, AppError>>
        var waiters = 0
    }

    // Only overlapping transfers share bytes. A later viewer/save must authorize again.
    private val downloadLock = Mutex()
    private val downloads = mutableMapOf<DownloadKey, DownloadFlight>()

    override suspend fun uploadImage(localPath: String): AppResult<String, AppError> = when (val result = uploadImageMedia(localPath)) {
        is AppResult.Success -> AppResult.success(result.value.mediaUrl)
        is AppResult.Failure -> result
    }

    override suspend fun uploadImageMedia(localPath: String, forReply: Boolean): AppResult<UploadedMedia, AppError> = try {
        val generation = SessionGeneration.current
        val bytes = fileReader.readBytes(localPath) ?: return AppResult.failure(AppError.Local.NotFound(localPath))
        requireSession(generation)
        uploadPng(bytes, false, forReply)
    } catch (t: Throwable) { AppResult.failure(t.toAppError()) }

    override suspend fun uploadPng(bytes: ByteArray, isDrawing: Boolean, forReply: Boolean): AppResult<UploadedMedia, AppError> = uploadPngMedia(http, bytes, isDrawing, forReply)

    override suspend fun downloadImage(messageId: String): AppResult<DownloadedMedia, AppError> = try {
        val id = messageId.toLongOrNull()?.takeIf { it > 0 }
            ?: return AppResult.failure(AppError.Network.ClientError(422, "Invalid message ID"))
        val key = DownloadKey(SessionGeneration.current, id)
        val flight = downloadLock.withLock {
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
    } catch (t: Throwable) { AppResult.failure(t.toAppError()) }

    private fun newDownload(key: DownloadKey): DownloadFlight {
        val flight = DownloadFlight()
        // A single scrolling row can disappear without cancelling another row's transfer.
        // The last waiter cancels the task; its short-lived owner completes with it.
        val owner = SupervisorJob()
        flight.task = CoroutineScope(owner + dispatchers.io).async(start = CoroutineStart.LAZY) {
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

    private suspend fun downloadAuthorizedImage(key: DownloadKey): AppResult<DownloadedMedia, AppError> = coroutineScope {
        val requestScope = this
        val sessionGuard = launch(start = CoroutineStart.UNDISPATCHED) {
            SessionGeneration.state.first { it != key.session }
            requestScope.cancel("Account changed")
        }
        try {
            requireSession(key.session)
            readImage(key)
        } finally {
            sessionGuard.cancel()
        }
    }

    // The request and bounded stream aggregation both run on the injected IO dispatcher.
    private suspend fun readImage(key: DownloadKey): AppResult<DownloadedMedia, AppError> = try {
        http.prepareGet { url("messages/${key.messageId}/media/download") }.execute { response ->
            if (response.status.value !in 200..299) return@execute AppResult.failure(response.toAppErrorOrNull(response.bodyAsText())!!)
            val type = response.headers[HttpHeaders.ContentType]?.substringBefore(';')?.trim()?.lowercase()
            val ext = imageExtensions[type] ?: return@execute AppResult.failure(AppError.Network.ClientError(415, "Unsupported image"))
            if ((response.headers[HttpHeaders.ContentLength]?.toLongOrNull() ?: 0) > MAX_DOWNLOAD_BYTES) {
                return@execute AppResult.failure(AppError.Network.ClientError(413, "Image exceeds 10 MiB"))
            }
            val bytes = response.bodyAsChannel().readRemaining((MAX_DOWNLOAD_BYTES + 1).toLong()).readByteArray()
            requireSession(key.session)
            if (bytes.isEmpty() || bytes.size > MAX_DOWNLOAD_BYTES) return@execute AppResult.failure(AppError.Network.ClientError(413, "Invalid image size"))
            AppResult.success(DownloadedMedia(bytes, type!!, "onvo-image-${key.messageId}.$ext"))
        }
    } catch (t: Throwable) { AppResult.failure(t.toAppError()) }
}

private const val MAX_PNG_BYTES = 3 * 1024 * 1024
private const val MAX_DOWNLOAD_BYTES = 10 * 1024 * 1024
private val imageExtensions = mapOf("image/png" to "png", "image/jpeg" to "jpg", "image/webp" to "webp", "image/gif" to "gif", "image/avif" to "avif")
private val uploadJson = Json { ignoreUnknownKeys = true }
internal fun requireSession(generation: Long) {
    if (generation != SessionGeneration.current) throw CancellationException("Account changed")
}

internal suspend fun uploadPngMedia(http: HttpClient, bytes: ByteArray, isDrawing: Boolean, forReply: Boolean = false): AppResult<UploadedMedia, AppError> = try {
    val signature = byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10)
    if (bytes.size !in 24..MAX_PNG_BYTES || !bytes.copyOfRange(0, 8).contentEquals(signature)) {
        return AppResult.failure(AppError.Network.ClientError(422, "A PNG image up to 3 MiB is required"))
    }
    val generation = SessionGeneration.current
    val kind = if (forReply) "reply_media" else "message_media"
    val saved = when (val value = uploadPermitMedia(http, bytes, kind, "image/png")) {
        is AppResult.Success -> value.value.copy(mediaType = if (isDrawing) "draw" else "image/png")
        is AppResult.Failure -> return value
    }
    requireSession(generation)
    AppResult.success(saved)
} catch (t: Throwable) { AppResult.failure(t.toAppError()) }

/** The trusted API mints a scoped permit; no access/refresh token is sent to the CDN. */
internal suspend fun uploadPermitMedia(http: HttpClient, bytes: ByteArray, kind: String, mimeType: String): AppResult<UploadedMedia, AppError> = try {
    if (bytes.isEmpty() || bytes.size > MAX_DOWNLOAD_BYTES) return AppResult.failure(AppError.Network.ClientError(413, "Image exceeds upload limit"))
    val generation = SessionGeneration.current
    val filename = if (mimeType == "image/png") "image.png" else "image.jpg"
    val permitResponse = http.post {
        url("uploads/permit")
        setBody(buildJsonObject {
            put("kind", kind)
            put("file", buildJsonObject {
                put("name", filename)
                put("size", bytes.size)
                put("mime", mimeType)
            })
        })
    }
    val raw = permitResponse.bodyAsText()
    permitResponse.toAppErrorOrNull(raw)?.let { return AppResult.failure(it) }
    val permit = uploadJson.decodeFromString<Envelope<UploadPermitDto>>(raw).data
        ?: return AppResult.failure(AppError.Network.Serialization())
    val destination = Url(permit.uploadUrl)
    if (destination.protocol.name != "https" || destination.user != null || destination.password != null || destination.port != 443) {
        return AppResult.failure(AppError.Network.ClientError(422, "Invalid upload destination"))
    }
    requireSession(generation)
    val response = http.post {
        url(permit.uploadUrl)
        header(HttpHeaders.Authorization, "Bearer ${permit.uploadToken}")
        val multipart = MultiPartFormDataContent(formData {
            append("file", bytes, Headers.build {
                append(HttpHeaders.ContentType, mimeType)
                append(HttpHeaders.ContentDisposition, "filename=\"$filename\"")
            })
        })
        contentType(multipart.contentType)
        setBody(multipart)
    }
    val resultRaw = response.bodyAsText()
    response.toAppErrorOrNull(resultRaw)?.let { return AppResult.failure(it) }
    val result = if (response.status.value == 202 && permit.uploadId != null) {
        var ready: CdnUploadDto? = null
        for (attempt in 1..20) {
            kotlinx.coroutines.delay(1500)
            requireSession(generation)
            val status = http.get { url("uploads/status/${permit.uploadId}") }
            val statusRaw = status.bodyAsText()
            status.toAppErrorOrNull(statusRaw)?.let { return AppResult.failure(it) }
            val item = uploadJson.decodeFromString<Envelope<CdnUploadDto>>(statusRaw).data
            if (item?.ready == true) {
                ready = item
                break
            }
        }
        ready ?: return AppResult.failure(AppError.Network.Serialization())
    } else {
        val receipt = uploadJson.decodeFromString<CdnUploadDto>(resultRaw)
        if (receipt.success == false) return AppResult.failure(AppError.Network.Serialization())
        receipt.data ?: receipt
    }
    val fileId = (result.fileId as? JsonPrimitive)?.content
    requireSession(generation)
    if (result.success == false || result.url.isNullOrBlank() || fileId.isNullOrBlank()) return AppResult.failure(AppError.Network.Serialization())
    AppResult.success(UploadedMedia(mimeType, result.url, fileId))
} catch (t: Throwable) { AppResult.failure(t.toAppError()) }

@Serializable private data class UploadPermitDto(@SerialName("upload_url") val uploadUrl: String, @SerialName("upload_token") val uploadToken: String, @SerialName("upload_id") val uploadId: String? = null)
@Serializable private data class CdnUploadDto(val ready: Boolean? = null, val data: CdnUploadDto? = null, val success: Boolean? = null, val url: String? = null, @SerialName("file_id") val fileId: JsonElement? = null)
