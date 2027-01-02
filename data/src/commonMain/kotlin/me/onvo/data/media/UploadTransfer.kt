package me.onvo.data.media

import io.ktor.client.HttpClient
import io.ktor.client.plugins.onUpload
import io.ktor.client.plugins.retry
import io.ktor.client.plugins.timeout
import io.ktor.client.request.forms.InputProvider
import io.ktor.client.request.forms.MultiPartFormDataContent
import io.ktor.client.request.forms.formData
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.URLParserException
import io.ktor.http.Url
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.serialization.json.JsonObject
import me.onvo.core.error.AppError
import me.onvo.core.error.isTemporary
import me.onvo.core.result.AppResult
import me.onvo.core.result.getOrElse
import me.onvo.data.api.Api
import me.onvo.data.api.ApiJson
import me.onvo.data.api.JsonRow
import me.onvo.data.api.jsonBody
import me.onvo.data.http.toAppError
import me.onvo.data.http.toAppErrorOrNull
import me.onvo.domain.media.UploadKind
import me.onvo.domain.media.UploadedFile
import me.onvo.domain.media.VideoDirective
import me.onvo.domain.media.VideoFile
import me.onvo.domain.media.VideoPermit

/** Asks for a permit and sends one file with it straight to the CDN. */
internal class UploadTransfer(
    private val api: Api,
    private val http: HttpClient,
    /** A server on this computer stands in for the CDN during development. */
    private val allowsLocal: Boolean,
) {
    private class Permit(
        val url: String,
        /** Opens the CDN for one file. It must go nowhere else. */
        val token: String,
        val uploadId: String?,
    )

    suspend fun send(
        file: PictureFile,
        kind: UploadKind,
        onProgress: (Float) -> Unit,
    ): AppResult<UploadedFile, AppError> {
        val about = jsonBody("name" to file.name, "size" to file.bytes.size, "mime" to file.mime)
        val permit =
            api
                .post("uploads/permit", jsonBody("kind" to kind.wire, "file" to about)) { row ->
                    Permit(
                        url = row.text("upload_url") ?: row.missing("upload_url"),
                        token = row.text("upload_token") ?: row.missing("upload_token"),
                        uploadId = row.id("upload_id"),
                    )
                }.getOrElse { return AppResult.failure(it) }
        if (!isTrusted(permit.url, allowsLocal)) return AppResult.failure(AppError.Network.Serialization())
        val receipt = transfer(file, permit, onProgress).getOrElse { return AppResult.failure(it) }
        return if (receipt == null) finished(permit, file.mime) else AppResult.success(receipt)
    }

    suspend fun permitVideo(
        file: VideoFile,
        kind: UploadKind,
    ): AppResult<VideoPermit, AppError> {
        val about =
            jsonBody(
                "name" to file.name,
                "size" to file.size,
                "mime" to file.mime,
                "duration" to file.duration,
                "width" to file.width,
                "height" to file.height,
            )
        return api.post("uploads/permit", jsonBody("kind" to kind.wire, "file" to about)) { row ->
            VideoPermit(
                url = row.text("upload_url") ?: row.missing("upload_url"),
                token = row.text("upload_token") ?: row.missing("upload_token"),
                uploadId = row.id("upload_id"),
                ttl = row.int("ttl") ?: 300,
                kind = row.text("kind") ?: kind.wire,
                video = row.row("video")?.videoDirective(),
            )
        }
    }

    suspend fun sendFile(
        path: String,
        name: String,
        mime: String,
        permit: VideoPermit,
        tries: Int = 80,
        onProgress: (Float) -> Unit,
    ): AppResult<UploadedFile, AppError> {
        if (!isTrusted(permit.url, allowsLocal)) return AppResult.failure(AppError.Network.Serialization())
        val filePath = Path(path)
        val size = SystemFileSystem.metadataOrNull(filePath)?.size ?: return AppResult.failure(AppError.Unknown(null))
        val internalPermit = Permit(permit.url, permit.token, permit.uploadId)
        val receipt = transferFile(filePath, size, name, mime, internalPermit, onProgress).getOrElse { return AppResult.failure(it) }
        return if (receipt == null) finished(internalPermit, mime, tries) else AppResult.success(receipt)
    }

    private suspend fun transferFile(
        path: Path,
        size: Long,
        name: String,
        mime: String,
        permit: Permit,
        onProgress: (Float) -> Unit,
    ): AppResult<UploadedFile?, AppError> = try {
        val response =
            http.post(permit.url) {
                header(HttpHeaders.Authorization, "Bearer ${permit.token}")
                setBody(
                    MultiPartFormDataContent(
                        formData {
                            append(
                                "file",
                                InputProvider(size) { SystemFileSystem.source(path).buffered() },
                                Headers.build {
                                    append(HttpHeaders.ContentType, mime)
                                    append(HttpHeaders.ContentDisposition, "filename=\"$name\"")
                                },
                            )
                        },
                    ),
                )
                timeout {
                    requestTimeoutMillis = 600_000
                    socketTimeoutMillis = 120_000
                }
                retry { noRetry() }
                onUpload { sent, total -> if (total != null && total > 0) onProgress((sent.toFloat() / total).coerceIn(0f, 1f)) }
            }
        val body = response.bodyAsText()
        val error = response.toAppErrorOrNull(body)
        when {
            error != null -> AppResult.failure(error)
            response.status.value == 202 -> AppResult.success(null)
            else -> receipt(body, mime)
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (problem: Exception) {
        AppResult.failure(problem.toAppError())
    }

    private fun JsonRow.videoDirective(): VideoDirective = VideoDirective(
        compress = flag("compress", or = false),
        maxSeconds = int("max_seconds") ?: 60,
        maxBytes = long("max_bytes") ?: (100L shl 20),
        height = int("height") ?: 1080,
        bitrateKbps = int("bitrate_kbps") ?: 4000,
        fps = int("fps") ?: 30,
    )

    /** Null when the CDN took the file and still works on it. */
    private suspend fun transfer(
        file: PictureFile,
        permit: Permit,
        onProgress: (Float) -> Unit,
    ): AppResult<UploadedFile?, AppError> = try {
        val response =
            http.post(permit.url) {
                header(HttpHeaders.Authorization, "Bearer ${permit.token}")
                setBody(form(file))
                timeout {
                    requestTimeoutMillis = 600_000
                    socketTimeoutMillis = 60_000
                }
                // A permit is good for one file.
                retry { noRetry() }
                onUpload { sent, total -> if (total != null && total > 0) onProgress((sent.toFloat() / total).coerceIn(0f, 1f)) }
            }
        val body = response.bodyAsText()
        val error = response.toAppErrorOrNull(body)
        when {
            error != null -> AppResult.failure(error)
            response.status.value == 202 -> AppResult.success(null)
            else -> receipt(body, file.mime)
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (problem: Exception) {
        AppResult.failure(problem.toAppError())
    }

    private fun form(file: PictureFile) = MultiPartFormDataContent(
        formData {
            append(
                "file",
                file.bytes,
                Headers.build {
                    append(HttpHeaders.ContentType, file.mime)
                    append(HttpHeaders.ContentDisposition, "filename=\"${file.name}\"")
                },
            )
        },
    )

    private fun receipt(
        body: String,
        mime: String,
    ): AppResult<UploadedFile?, AppError> {
        val top =
            try {
                (ApiJson.parseToJsonElement(body) as? JsonObject)?.let(::JsonRow)
            } catch (_: IllegalArgumentException) {
                null
            } ?: return AppResult.failure(AppError.Network.Serialization())
        if (top.flag("success") == false) return AppResult.failure(AppError.Network.Serialization())
        // The CDN puts the receipt at the top or below `data`.
        val row = if (top.text("url") == null) top.row("data") ?: top else top
        return AppResult.success(if (row.flag("ready") == false) null else row.file(mime))
    }

    /** Asks until the CDN has made the crops or transcoded the video. */
    private suspend fun finished(
        permit: Permit,
        mime: String,
        tries: Int = QUESTIONS,
    ): AppResult<UploadedFile, AppError> {
        val id = permit.uploadId ?: return AppResult.failure(AppError.Network.Serialization())
        repeat(tries) {
            delay(PAUSE)
            val answer = api.get("uploads/status/$id") { it }
            when (answer) {
                is AppResult.Success ->
                    if (answer.value.flag("ready") == true) {
                        val file = answer.value.file(mime) ?: return AppResult.failure(AppError.Network.Serialization())
                        return AppResult.success(file)
                    }

                // The file has arrived. One lost question must not cost it.
                is AppResult.Failure -> if (!answer.error.isTemporary) return answer
            }
        }
        return AppResult.failure(AppError.Network.Timeout())
    }

    private fun JsonRow.file(mime: String): UploadedFile? {
        val variants =
            list("variants") { row -> row.text("variant")?.let { name -> row.text("url")?.let { name to it } } }.toMap()
        return UploadedFile(id("file_id") ?: return null, text("url") ?: return null, mime, variants.toImmutableMap())
    }

    companion object {
        private const val QUESTIONS = 20
        private val PAUSE = 1500.milliseconds

        /** The token must reach the CDN and nobody else, also when the address was tampered with. */
        fun isTrusted(
            address: String,
            allowsLocal: Boolean,
        ): Boolean {
            // Readers disagree about these, so an address with one is refused altogether.
            if (address.any { it == '\\' || it == '@' || it.isWhitespace() || it.isISOControl() }) return false
            val url =
                try {
                    Url(address)
                } catch (_: URLParserException) {
                    return false
                }
            val host = url.host.lowercase()
            if (url.user != null || url.password != null) return false
            if (allowsLocal && url.protocol.name == "http" && (host == "127.0.0.1" || host == "localhost")) return true
            return url.protocol.name == "https" && url.port == 443 && (host == "cdn.oblien.com" || host.endsWith(".cdn.oblien.com"))
        }
    }
}
