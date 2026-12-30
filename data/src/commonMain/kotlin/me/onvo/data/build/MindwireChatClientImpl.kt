package me.onvo.data.build

import io.ktor.client.HttpClient
import io.ktor.client.plugins.retry
import io.ktor.client.plugins.timeout
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.appendEncodedPathSegments
import io.ktor.http.content.TextContent
import io.ktor.utils.io.readUTF8Line
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import me.onvo.core.error.AppError
import me.onvo.core.net.WebAddress
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.data.api.ApiJson
import me.onvo.data.api.Auth
import me.onvo.data.api.JsonRow
import me.onvo.data.http.AuthMode
import me.onvo.data.http.toAppError
import me.onvo.data.http.toAppErrorOrNull
import me.onvo.domain.build.BuildAiModel
import me.onvo.domain.build.MindwireAgentInfo
import me.onvo.domain.build.MindwireAttachment
import me.onvo.domain.build.MindwireChatClient
import me.onvo.domain.build.MindwireEvent
import me.onvo.domain.build.MindwireInteractionReply
import me.onvo.domain.build.MindwireMessagePage
import me.onvo.domain.build.MindwireRun
import me.onvo.domain.build.MindwireRunSnapshot
import me.onvo.domain.build.MindwireTurnOptions

/**
 * Native KMP MindWire relay client talking directly to `/v3/build/sessions/{sessionId}/agent/...`.
 * Unlike standard ONVO routes, relay endpoints return raw daemon JSON (no `{ data }` envelope)
 * and `runs/{runId}/stream` streams Server-Sent Events (`text/event-stream`).
 */
class MindwireChatClientImpl(
    private val http: HttpClient,
) : MindwireChatClient {
    override suspend fun agentInfo(sessionId: String): AppResult<MindwireAgentInfo, AppError> =
        callObject(HttpMethod.Get, relayPath(sessionId, "agent")) { it.mindwireAgentInfo() }

    override suspend fun models(sessionId: String): AppResult<List<BuildAiModel>, AppError> =
        callRaw(HttpMethod.Get, relayPath(sessionId, "models")) { raw ->
            val element = ApiJson.parseToJsonElement(raw)
            val arr = (element as? JsonArray) ?: (element as? JsonObject)?.get("models") as? JsonArray
            arr?.mapNotNull { (it as? JsonObject)?.let(::JsonRow)?.buildAiModel() }.orEmpty()
        }

    override suspend fun messages(
        sessionId: String,
        before: String?,
        limit: Int,
        maxBytes: Int,
    ): AppResult<MindwireMessagePage, AppError> {
        val query =
            buildList {
                add("paged" to "true")
                add("limit" to limit.toString())
                add("maxBytes" to maxBytes.toString())
                if (!before.isNullOrBlank()) add("before" to before)
            }
        return callObject(HttpMethod.Get, relayPath(sessionId, "chats/$sessionId/messages"), query = query) {
            it.mindwireMessagePage()
        }
    }

    override suspend fun activeRun(sessionId: String): AppResult<MindwireRun?, AppError> = try {
        val response =
            http.request {
                describeRelay(HttpMethod.Get, relayPath(sessionId, "chats/$sessionId/run"))
            }
        if (response.status.value == 404) {
            AppResult.success(null)
        } else {
            val raw = response.bodyAsText()
            val err = response.toAppErrorOrNull(raw)
            if (err != null) {
                AppResult.failure(err)
            } else {
                val obj = ApiJson.parseToJsonElement(raw) as? JsonObject
                AppResult.success(obj?.let(::JsonRow)?.mindwireRun())
            }
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }

    override suspend fun snapshot(
        sessionId: String,
        runId: String,
    ): AppResult<MindwireRunSnapshot, AppError> =
        callObject(HttpMethod.Get, relayPath(sessionId, "runs/$runId/snapshot")) { it.mindwireRunSnapshot() }

    override suspend fun startTurn(
        sessionId: String,
        message: String,
        requestId: String,
        queueIfRunning: Boolean,
        options: MindwireTurnOptions,
    ): AppResult<MindwireRun, AppError> {
        val body =
            buildJsonObject {
                put("message", message)
                put("requestId", requestId)
                put("queueIfRunning", queueIfRunning)
                val hasSettings = options.model != null || options.reasoningEffort != null || options.fast != null
                if (hasSettings || options.attachments.isNotEmpty()) {
                    put(
                        "options",
                        buildJsonObject {
                            if (hasSettings) {
                                put(
                                    "settings",
                                    buildJsonObject {
                                        options.model?.let { put("model", it) }
                                        options.reasoningEffort?.let { put("reasoningEffort", it) }
                                        options.fast?.let { put("fast", it.toString()) }
                                    },
                                )
                            }
                            if (options.attachments.isNotEmpty()) {
                                put("attachments", options.attachments.toJsonArray())
                            }
                        },
                    )
                }
            }
        return callObject(HttpMethod.Post, relayPath(sessionId, "turns"), body = body) { it.mindwireRun() }
    }

    override suspend fun sendInput(
        sessionId: String,
        runId: String,
        text: String,
        requestId: String,
        attachments: List<MindwireAttachment>,
    ): AppResult<MindwireRun, AppError> {
        val body =
            buildJsonObject {
                put("text", text)
                put("requestId", requestId)
                if (attachments.isNotEmpty()) put("attachments", attachments.toJsonArray())
            }
        return callObject(HttpMethod.Post, relayPath(sessionId, "runs/$runId/input"), body = body) { it.mindwireRun() }
    }

    @OptIn(ExperimentalEncodingApi::class)
    override suspend fun uploadAttachment(
        sessionId: String,
        attachmentIdHex32: String,
        name: String,
        mime: String,
        bytes: ByteArray,
    ): AppResult<MindwireAttachment, AppError> {
        val encoded = Base64.encode(bytes)
        val body =
            buildJsonObject {
                put("name", name)
                put("mime", mime)
                put("data", encoded)
            }
        return callRaw(HttpMethod.Put, relayPath(sessionId, "chats/$sessionId/attachments/$attachmentIdHex32"), body = body) { raw ->
            val obj = runCatching { ApiJson.parseToJsonElement(raw) as? JsonObject }.getOrNull()
            obj?.let(::JsonRow)?.mindwireAttachment()
                ?: MindwireAttachment(
                    artifactId = attachmentIdHex32,
                    name = name,
                    mime = mime,
                    bytes = bytes.size,
                )
        }
    }

    override suspend fun respond(
        sessionId: String,
        runId: String,
        reply: MindwireInteractionReply,
    ): EmptyResult<AppError> {
        val body =
            when (reply) {
                is MindwireInteractionReply.Approve ->
                    buildJsonObject {
                        put("interactionId", reply.interactionId)
                        put("approved", reply.approved)
                        put("decision", if (reply.approved) "approve" else "deny")
                        reply.reason?.takeIf(String::isNotBlank)?.let { put("reason", it) }
                    }
                is MindwireInteractionReply.Answers ->
                    buildJsonObject {
                        put("interactionId", reply.interactionId)
                        put(
                            "answers",
                            buildJsonObject {
                                reply.answers.forEach { (k, values) ->
                                    if (values.size == 1) {
                                        put(k, values.first())
                                    } else {
                                        put(k, buildJsonArray { values.forEach { add(JsonPrimitive(it)) } })
                                    }
                                }
                            },
                        )
                        reply.text?.takeIf(String::isNotBlank)?.let { put("text", it) }
                    }
            }
        return callEmpty(HttpMethod.Post, relayPath(sessionId, "runs/$runId/respond"), body = body)
    }

    override suspend fun cancel(
        sessionId: String,
        runId: String,
    ): EmptyResult<AppError> = callEmpty(HttpMethod.Post, relayPath(sessionId, "runs/$runId/cancel"))

    override suspend fun setModel(
        sessionId: String,
        runId: String,
        model: String,
    ): EmptyResult<AppError> =
        callEmpty(
            HttpMethod.Post,
            relayPath(sessionId, "runs/$runId/set-model"),
            body = buildJsonObject { put("model", model) },
        )

    override fun stream(
        sessionId: String,
        runId: String,
        afterSequence: Long,
    ): Flow<MindwireEvent> = flow {
        val query = if (afterSequence > 0L) listOf("after" to afterSequence.toString()) else emptyList()
        http
            .prepareGet {
                describeRelay(
                    method = HttpMethod.Get,
                    path = relayPath(sessionId, "runs/$runId/stream"),
                    query = query,
                    isStream = true,
                )
                header(HttpHeaders.Accept, ContentType.Text.EventStream.toString())
            }.execute { response ->
                if (response.status.value !in 200..299) {
                    val raw = runCatching { response.bodyAsText() }.getOrDefault("")
                    val msg =
                        runCatching { (ApiJson.parseToJsonElement(raw) as? JsonObject)?.let(::JsonRow)?.text("message") }.getOrNull()
                            ?: "Stream failed (${response.status.value})"
                    emit(MindwireEvent(type = MindwireEvent.Type.Error, error = msg))
                    return@execute
                }
                val channel = response.bodyAsChannel()
                val dataLines = StringBuilder()
                while (!channel.isClosedForRead) {
                    val line = channel.readUTF8Line(limit = MAX_SSE_LINE_CHARS) ?: break
                    when {
                        line.isEmpty() -> {
                            parseSsePayload(dataLines.toString())?.let { emit(it) }
                            dataLines.clear()
                        }
                        line.startsWith(":") -> Unit // SSE keepalive comment
                        line.startsWith("data:") -> {
                            val chunk = line.removePrefix("data:").trimStart()
                            if (dataLines.length + chunk.length + 1 <= MAX_SSE_EVENT_CHARS) {
                                if (dataLines.isNotEmpty()) dataLines.append('\n')
                                dataLines.append(chunk)
                            }
                        }
                    }
                }
                if (dataLines.isNotEmpty()) {
                    parseSsePayload(dataLines.toString())?.let { emit(it) }
                }
            }
    }

    private suspend fun <T : Any> callObject(
        method: HttpMethod,
        path: String,
        query: List<Pair<String, String>> = emptyList(),
        body: JsonElement? = null,
        read: (JsonRow) -> T?,
    ): AppResult<T, AppError> = callRaw(method, path, query, body) { raw ->
        val obj = ApiJson.parseToJsonElement(raw) as? JsonObject
        obj?.let(::JsonRow)?.let(read)
    }

    private suspend fun <T : Any> callRaw(
        method: HttpMethod,
        path: String,
        query: List<Pair<String, String>> = emptyList(),
        body: JsonElement? = null,
        parse: (String) -> T?,
    ): AppResult<T, AppError> = try {
        val response = http.request { describeRelay(method, path, query, body) }
        val raw = response.bodyAsText()
        val err = response.toAppErrorOrNull(raw)
        if (err != null) {
            AppResult.failure(err)
        } else {
            val parsed = parse(raw)
            if (parsed != null) AppResult.success(parsed) else AppResult.failure(AppError.Network.Serialization())
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }

    private suspend fun callEmpty(
        method: HttpMethod,
        path: String,
        body: JsonElement? = null,
    ): EmptyResult<AppError> = try {
        val response = http.request { describeRelay(method, path, body = body) }
        val raw = response.bodyAsText()
        val err = response.toAppErrorOrNull(raw)
        if (err != null) AppResult.failure(err) else AppResult.success(Unit)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (t: Throwable) {
        AppResult.failure(t.toAppError())
    }

    private fun HttpRequestBuilder.describeRelay(
        method: HttpMethod,
        path: String,
        query: List<Pair<String, String>> = emptyList(),
        body: JsonElement? = null,
        isStream: Boolean = false,
    ) {
        this.method = method
        attributes.put(AuthMode, Auth.User)
        val parts = path.removePrefix("/").split('/')
        require(parts.none { it.isEmpty() || it == "." || it == ".." }) { "Not a path: $path" }
        url {
            appendEncodedPathSegments(parts.map(WebAddress::encode))
            query.forEach { (k, v) -> parameters.append(k, v) }
        }
        if (body != null) {
            setBody(TextContent(body.toString(), ContentType.Application.Json))
        }
        timeout {
            requestTimeoutMillis = if (isStream) 900_000 else 180_000
            socketTimeoutMillis = if (isStream) 180_000 else 120_000
            connectTimeoutMillis = 15_000
        }
        retry { noRetry() }
    }

    private fun relayPath(
        sessionId: String,
        operation: String,
    ): String = "build/sessions/$sessionId/agent/$operation"

    companion object {
        private const val MAX_SSE_LINE_CHARS = 512 * 1024
        private const val MAX_SSE_EVENT_CHARS = 1024 * 1024

        internal fun parseSsePayload(payload: String): MindwireEvent? {
            val trimmed = payload.trim()
            if (trimmed.isEmpty() || trimmed == "[DONE]") return null
            val obj = runCatching { ApiJson.parseToJsonElement(trimmed) as? JsonObject }.getOrNull() ?: return null
            return JsonRow(obj).mindwireEvent()
        }
    }
}

private fun List<MindwireAttachment>.toJsonArray(): JsonArray = buildJsonArray {
    for (attachment in this@toJsonArray) {
        add(
            buildJsonObject {
                attachment.artifactId?.let { put("artifactId", it) }
                put("name", attachment.name)
                put("mime", attachment.mime)
                attachment.dataBase64?.let { put("data", it) }
                attachment.bytes?.let { put("bytes", it) }
            },
        )
    }
}
