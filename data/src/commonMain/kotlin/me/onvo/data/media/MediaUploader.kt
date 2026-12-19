package me.onvo.data.media

import io.ktor.client.HttpClient
import io.ktor.client.request.forms.MultiPartFormDataContent
import io.ktor.client.request.forms.formData
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.Url
import io.ktor.http.content.TextContent
import io.ktor.http.contentType
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.delay
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.data.http.Envelope
import me.onvo.data.http.toAppError
import me.onvo.data.http.toAppErrorOrNull
import me.onvo.domain.feature.media.ImageDownscaler
import me.onvo.domain.feature.media.UploadPurpose
import me.onvo.domain.feature.media.UploadedMedia
import me.onvo.domain.session.SessionGeneration

/**
 * Presigned-upload transport for images:
 * 1. Downscales to physical-pixel budgets via [downscaler] (except lossless PNG drawings).
 * 2. Mints a scoped CDN permit via `POST uploads/permit` (authenticated with the user JWT).
 * 3. Uploads multipart form data to `permit.upload_url` using `Authorization: Bearer <upload_token>`
 *    (never forwarding the user JWT).
 * 4. If the CDN responds with HTTP 202, polls `GET uploads/status/{upload_id}` every
 *    [POLL_INTERVAL_MS] ms up to [MAX_POLL_ATTEMPTS] times using [delayFn] until ready.
 */
class MediaUploader(
    private val http: HttpClient,
    private val downscaler: ImageDownscaler = ImageDownscaler.PassThrough,
    private val delayFn: suspend (Long) -> Unit = { millis -> delay(millis) },
) {
    suspend fun uploadImage(
        bytes: ByteArray,
        purpose: UploadPurpose,
        forReply: Boolean = false,
    ): AppResult<UploadedMedia, AppError> {
        return try {
            if (bytes.isEmpty()) {
                return AppResult.failure(AppError.Network.ClientError(422, "Image is empty"))
            }
            val generation = SessionGeneration.current
            val encoded = downscaler.downscaleToJpeg(bytes, purpose.maxPixels, purpose.jpegQuality)
            requireActiveSession(generation)
            val mimeType = detectImageMimeType(encoded)
            uploadPermit(
                bytes = encoded,
                kind = purpose.apiKind(forReply),
                mimeType = mimeType,
                generation = generation,
            )
        } catch (t: Throwable) {
            AppResult.failure(t.toAppError())
        }
    }

    suspend fun uploadPng(
        bytes: ByteArray,
        isDrawing: Boolean,
        forReply: Boolean = false,
    ): AppResult<UploadedMedia, AppError> {
        return try {
            if (bytes.size !in MIN_PNG_BYTES..MAX_PNG_BYTES || !hasPngSignature(bytes)) {
                return AppResult.failure(AppError.Network.ClientError(422, "A PNG image up to 3 MiB is required"))
            }
            val generation = SessionGeneration.current
            val kind = UploadPurpose.Message.apiKind(forReply)
            val saved =
                when (val result = uploadPermit(bytes, kind, "image/png", generation)) {
                    is AppResult.Success -> result.value.copy(mediaType = if (isDrawing) "draw" else "image/png")
                    is AppResult.Failure -> return result
                }
            requireActiveSession(generation)
            AppResult.success(saved)
        } catch (t: Throwable) {
            AppResult.failure(t.toAppError())
        }
    }

    /** The trusted API mints a scoped permit; no access/refresh token is sent to the CDN. */
    suspend fun uploadPermit(
        bytes: ByteArray,
        kind: String,
        mimeType: String,
        generation: Long = SessionGeneration.current,
    ): AppResult<UploadedMedia, AppError> {
        return try {
            if (bytes.isEmpty() || bytes.size > MAX_UPLOAD_BYTES) {
                return AppResult.failure(AppError.Network.ClientError(413, "Image exceeds upload limit"))
            }
            val filename = filenameForMime(mimeType)
            val permitBody =
                buildJsonObject {
                    put("kind", kind)
                    put(
                        "file",
                        buildJsonObject {
                            put("name", filename)
                            put("size", bytes.size)
                            put("mime", mimeType)
                        },
                    )
                }
            val permitResponse =
                http.post {
                    url("uploads/permit")
                    setBody(TextContent(permitBody.toString(), ContentType.Application.Json))
                }
            val raw = permitResponse.bodyAsText()
            permitResponse.toAppErrorOrNull(raw)?.let { return AppResult.failure(it) }
            val permit =
                uploadJson.decodeFromString<Envelope<UploadPermitDto>>(raw).data
                    ?: return AppResult.failure(AppError.Network.Serialization())
            if (permit.uploadToken.isBlank()) {
                return AppResult.failure(AppError.Network.Serialization())
            }
            val destination = runCatching { Url(permit.uploadUrl) }.getOrNull()
            if (
                destination == null ||
                destination.protocol.name != "https" ||
                destination.host.isBlank() ||
                destination.user != null ||
                destination.password != null ||
                destination.port != 443
            ) {
                return AppResult.failure(AppError.Network.ClientError(422, "Invalid upload destination"))
            }
            requireActiveSession(generation)
            val response =
                http.post {
                    url(permit.uploadUrl)
                    headers.remove(HttpHeaders.Authorization)
                    header(HttpHeaders.Authorization, "Bearer ${permit.uploadToken}")
                    val multipart =
                        MultiPartFormDataContent(
                            formData {
                                append(
                                    "file",
                                    bytes,
                                    Headers.build {
                                        append(HttpHeaders.ContentType, mimeType)
                                        append(HttpHeaders.ContentDisposition, "filename=\"$filename\"")
                                    },
                                )
                            },
                        )
                    contentType(multipart.contentType)
                    setBody(multipart)
                }
            val resultRaw = response.bodyAsText()
            response.toAppErrorOrNull(resultRaw)?.let { return AppResult.failure(it) }
            val result =
                if (response.status.value == 202) {
                    val uploadId =
                        permit.uploadId?.takeIf { it.isNotBlank() }
                            ?: return AppResult.failure(AppError.Network.Serialization())
                    when (val polled = pollUploadStatus(uploadId, generation)) {
                        is AppResult.Success -> polled.value
                        is AppResult.Failure -> return polled
                    }
                } else {
                    val receipt = uploadJson.decodeFromString<CdnUploadDto>(resultRaw)
                    if (receipt.success == false) return AppResult.failure(AppError.Network.Serialization())
                    receipt.data ?: receipt
                }
            val fileId = (result.fileId as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
            requireActiveSession(generation)
            if (result.success == false || result.url.isNullOrBlank() || fileId.isNullOrBlank()) {
                return AppResult.failure(AppError.Network.Serialization())
            }
            AppResult.success(UploadedMedia(mimeType, result.url, fileId))
        } catch (e: SerializationException) {
            AppResult.failure(AppError.Network.Serialization(e))
        } catch (t: Throwable) {
            AppResult.failure(t.toAppError())
        }
    }

    private suspend fun pollUploadStatus(
        uploadId: String,
        generation: Long,
    ): AppResult<CdnUploadDto, AppError> {
        for (attempt in 1..MAX_POLL_ATTEMPTS) {
            delayFn(POLL_INTERVAL_MS)
            requireActiveSession(generation)
            val status = http.get { url("uploads/status/$uploadId") }
            val statusRaw = status.bodyAsText()
            status.toAppErrorOrNull(statusRaw)?.let { return AppResult.failure(it) }
            val item = uploadJson.decodeFromString<Envelope<CdnUploadDto>>(statusRaw).data
            if (item?.ready == true) {
                return AppResult.success(item)
            }
        }
        return AppResult.failure(AppError.Network.Timeout())
    }

    companion object {
        const val POLL_INTERVAL_MS: Long = 1_500L
        const val MAX_POLL_ATTEMPTS: Int = 20
        const val MAX_UPLOAD_BYTES: Int = 6 * 1024 * 1024
        const val MAX_PNG_BYTES: Int = 3 * 1024 * 1024
        private const val MIN_PNG_BYTES: Int = 24
    }
}

internal fun UploadPurpose.apiKind(forReply: Boolean = false): String =
    when (this) {
        UploadPurpose.Avatar -> "avatar"
        UploadPurpose.Story -> "story"
        UploadPurpose.Message -> if (forReply) "reply_media" else "message_media"
    }

internal fun detectImageMimeType(bytes: ByteArray): String =
    when {
        hasPngSignature(bytes) -> "image/png"
        hasWebpSignature(bytes) -> "image/webp"
        hasGifSignature(bytes) -> "image/gif"
        else -> "image/jpeg"
    }

private fun filenameForMime(mimeType: String): String =
    when (mimeType) {
        "image/png" -> "image.png"
        "image/webp" -> "image.webp"
        "image/gif" -> "image.gif"
        else -> "image.jpg"
    }

private val pngSignature = byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10)

private fun hasPngSignature(bytes: ByteArray): Boolean =
    bytes.size >= pngSignature.size && bytes.copyOfRange(0, pngSignature.size).contentEquals(pngSignature)

private fun hasWebpSignature(bytes: ByteArray): Boolean =
    bytes.size >= 12 &&
        bytes[0] == 'R'.code.toByte() &&
        bytes[1] == 'I'.code.toByte() &&
        bytes[2] == 'F'.code.toByte() &&
        bytes[3] == 'F'.code.toByte() &&
        bytes[8] == 'W'.code.toByte() &&
        bytes[9] == 'E'.code.toByte() &&
        bytes[10] == 'B'.code.toByte() &&
        bytes[11] == 'P'.code.toByte()

private fun hasGifSignature(bytes: ByteArray): Boolean =
    bytes.size >= 6 &&
        bytes[0] == 'G'.code.toByte() &&
        bytes[1] == 'I'.code.toByte() &&
        bytes[2] == 'F'.code.toByte() &&
        bytes[3] == '8'.code.toByte() &&
        (bytes[4] == '7'.code.toByte() || bytes[4] == '9'.code.toByte()) &&
        bytes[5] == 'a'.code.toByte()

private fun requireActiveSession(generation: Long) {
    if (generation != SessionGeneration.current) throw CancellationException("Account changed")
}

private val uploadJson = Json { ignoreUnknownKeys = true }

@Serializable
private data class UploadPermitDto(
    @SerialName("upload_url") val uploadUrl: String,
    @SerialName("upload_token") val uploadToken: String,
    @SerialName("upload_id") val uploadId: String? = null,
)

@Serializable
private data class CdnUploadDto(
    val ready: Boolean? = null,
    val data: CdnUploadDto? = null,
    val success: Boolean? = null,
    val url: String? = null,
    @SerialName("file_id") val fileId: JsonElement? = null,
)
