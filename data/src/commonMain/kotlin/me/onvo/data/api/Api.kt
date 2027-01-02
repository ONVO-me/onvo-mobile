package me.onvo.data.api

import io.ktor.client.HttpClient
import io.ktor.client.plugins.retry
import io.ktor.client.plugins.timeout
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.appendEncodedPathSegments
import io.ktor.http.content.TextContent
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import me.onvo.core.error.AppError
import me.onvo.core.error.isOffline
import me.onvo.core.error.status
import me.onvo.core.net.WebAddress
import me.onvo.core.paging.Offsets
import me.onvo.core.paging.Page
import me.onvo.core.paging.PageSource
import me.onvo.core.result.AppResult
import me.onvo.core.result.EmptyResult
import me.onvo.core.result.flatMap
import me.onvo.core.result.map
import me.onvo.data.http.AuthMode
import me.onvo.data.http.isDroppedConnection
import me.onvo.data.http.toAppError
import me.onvo.data.http.toAppErrorOrNull

/** What the server answered, before anybody reads it. */
class ApiAnswer(
    val data: JsonElement,
    /** Where the next page starts, when the list stands bare in `data`. */
    val cursor: String? = null,
    val hasMore: Boolean? = null,
    val total: Long? = null,
    /** Why this is the answer of last time. Null when the server sent it now. */
    val savedBecause: AppError? = null,
)

/**
 * Every call to the ONVO API.
 *
 *     api.get("users/$id") { it.author() }
 *     api.put("games/$id/library", jsonBody("saved" to true))
 *     api.page({ cursor -> ApiRequest.get("feed/home", "cursor" to cursor, cached = true) }) { it.message() }
 *
 * Nothing here throws, except when the caller was cancelled or the account changed meanwhile.
 */
class Api(
    private val http: HttpClient,
    private val saved: ResponseCache,
    /** Where answers are read. The app takes it off the main thread. */
    @PublishedApi internal val work: CoroutineContext = EmptyCoroutineContext,
) {
    // One value

    suspend fun <T : Any> get(
        path: String,
        vararg query: Pair<String, Any?>,
        auth: Auth = Auth.User,
        cached: Boolean = false,
        slow: Boolean = false,
        read: (JsonRow) -> T?,
    ): AppResult<T, AppError> = load(ApiRequest.get(path, *query, auth = auth, cached = cached, slow = slow), read)

    suspend fun <T : Any> post(
        path: String,
        body: JsonElement? = null,
        auth: Auth = Auth.User,
        slow: Boolean = false,
        read: (JsonRow) -> T?,
    ): AppResult<T, AppError> = load(ApiRequest(HttpMethod.Post, path, body = body, auth = auth, isSlow = slow), read)

    suspend fun <T : Any> put(
        path: String,
        body: JsonElement? = null,
        auth: Auth = Auth.User,
        slow: Boolean = false,
        read: (JsonRow) -> T?,
    ): AppResult<T, AppError> = load(ApiRequest(HttpMethod.Put, path, body = body, auth = auth, isSlow = slow), read)

    suspend fun <T : Any> patch(
        path: String,
        body: JsonElement? = null,
        auth: Auth = Auth.User,
        slow: Boolean = false,
        read: (JsonRow) -> T?,
    ): AppResult<T, AppError> = load(ApiRequest(HttpMethod.Patch, path, body = body, auth = auth, isSlow = slow), read)

    suspend fun <T : Any> delete(
        path: String,
        body: JsonElement? = null,
        vararg query: Pair<String, Any?>,
        auth: Auth = Auth.User,
        read: (JsonRow) -> T?,
    ): AppResult<T, AppError> = load(ApiRequest(HttpMethod.Delete, path, query.asList(), body, auth = auth), read)

    // Calls whose answer nobody reads

    suspend fun post(
        path: String,
        body: JsonElement? = null,
        auth: Auth = Auth.User,
        slow: Boolean = false,
    ): EmptyResult<AppError> = send(ApiRequest(HttpMethod.Post, path, body = body, auth = auth, isSlow = slow))

    suspend fun put(
        path: String,
        body: JsonElement? = null,
        auth: Auth = Auth.User,
        slow: Boolean = false,
    ): EmptyResult<AppError> = send(ApiRequest(HttpMethod.Put, path, body = body, auth = auth, isSlow = slow))

    suspend fun patch(
        path: String,
        body: JsonElement? = null,
        auth: Auth = Auth.User,
        slow: Boolean = false,
    ): EmptyResult<AppError> = send(ApiRequest(HttpMethod.Patch, path, body = body, auth = auth, isSlow = slow))

    suspend fun delete(
        path: String,
        body: JsonElement? = null,
        vararg query: Pair<String, Any?>,
        auth: Auth = Auth.User,
    ): EmptyResult<AppError> = send(ApiRequest(HttpMethod.Delete, path, query.asList(), body, auth = auth))

    suspend fun send(request: ApiRequest): EmptyResult<AppError> = answer(request).map { }

    /** The object in `data`. */
    suspend fun <T : Any> load(
        request: ApiRequest,
        read: (JsonRow) -> T?,
    ): AppResult<T, AppError> = withContext(work) { ask(request).flatMap { it.value(read) } }

    /** Reads `data` with a `@Serializable` type of any shape. */
    suspend inline fun <reified T : Any> decode(request: ApiRequest): AppResult<T, AppError> = withContext(work) {
        answer(request).flatMap { answer ->
            try {
                AppResult.success(ApiJson.decodeFromJsonElement<T>(answer.data))
            } catch (problem: IllegalArgumentException) {
                AppResult.failure(AppError.Network.Serialization(problem))
            }
        }
    }

    // Lists

    /** A list that comes at once, bare or below `items`. Rows that can not be read are left out. */
    suspend fun <T : Any> list(
        path: String,
        vararg query: Pair<String, Any?>,
        auth: Auth = Auth.User,
        cached: Boolean = false,
        read: (JsonRow) -> T?,
    ): AppResult<List<T>, AppError> = withContext(
        work,
    ) { ask(ApiRequest.get(path, *query, auth = auth, cached = cached)).flatMap { it.page(null, read) } }.map { it.items }

    /**
     * A route that takes a cursor. Both forms of the API work: `{items, next_cursor, has_more}`, and
     * a bare list with the cursor in `meta`. Shows the saved first page when the request allows it.
     */
    fun <T : Any> page(
        request: (cursor: String?) -> ApiRequest,
        read: (JsonRow) -> T?,
    ): PageSource<T> = PageSource.of(
        cached = { withContext(work) { peek(request(null))?.page(null, read)?.pageOrNull() } },
        load = { cursor -> withContext(work) { ask(request(cursor)).flatMap { it.page(null, read) } } },
    )

    /** The same for a route that takes an `offset`. */
    fun <T : Any> offsetPage(
        request: (offset: Int) -> ApiRequest,
        read: (JsonRow) -> T?,
    ): PageSource<T> = PageSource.of(
        cached = { withContext(work) { peek(request(0))?.page(0, read)?.pageOrNull() } },
        load = { cursor ->
            val offset = Offsets.read(cursor)
            withContext(work) { ask(request(offset)).flatMap { it.page(offset, read) } }
        },
    )

    /** The value of last time, to paint before the server answers. */
    suspend fun <T : Any> cached(
        request: ApiRequest,
        read: (JsonRow) -> T?,
    ): T? = withContext(work) { (peek(request)?.value(read) as? AppResult.Success)?.value }

    /** For answers that must be true now. Without a connection it fails instead of using the saved one. */
    suspend fun <T : Any> fresh(
        request: ApiRequest,
        read: (JsonRow) -> T?,
    ): AppResult<T, AppError> = withContext(work) {
        val answer = ask(request)
        val saved = (answer as? AppResult.Success)?.value?.savedBecause
        if (saved != null) AppResult.failure(saved) else answer.flatMap { it.value(read) }
    }

    // The core

    /** The saved answer of this account. */
    suspend fun peek(request: ApiRequest): ApiAnswer? {
        if (!request.isCached || request.auth == Auth.None) return null
        val text = saved.read(request.cacheKey) ?: return null
        return (parse(text) as? AppResult.Success)?.value
    }

    suspend fun answer(request: ApiRequest): AppResult<ApiAnswer, AppError> = withContext(work) { ask(request) }

    /** Raw HTTP response body with envelope untouched, for game code that preserves exact JSON formatting. */
    suspend fun raw(request: ApiRequest): AppResult<String, AppError> = withContext(work) { exchange(request) }

    /** Deletes every saved answer, for the end of a login. */
    suspend fun forgetSaved() = saved.clear()

    private suspend fun ask(request: ApiRequest): AppResult<ApiAnswer, AppError> {
        val mayBeSaved = request.isCached && request.method == HttpMethod.Get && request.auth != Auth.None
        val ticket = if (mayBeSaved) saved.begin(request.cacheKey) else null
        val (text, error) =
            when (val result = exchange(request)) {
                is AppResult.Success -> result.value to null
                is AppResult.Failure -> null to result.error
            }
        if (text != null) {
            val answer = parse(text)
            if (ticket != null && answer is AppResult.Success) saved.finish(ticket, text)
            return answer
        }
        val problem = error ?: AppError.Network.Unknown()
        if (ticket == null) return AppResult.failure(problem)
        if (problem.status in endsAccess) saved.forget(ticket)
        if (!problem.isOffline) return AppResult.failure(problem)
        val old =
            saved.read(request.cacheKey)?.let { (parse(it) as? AppResult.Success)?.value }
                ?: return AppResult.failure(problem)
        return AppResult.success(ApiAnswer(old.data, old.cursor, old.hasMore, old.total, savedBecause = problem))
    }

    private suspend fun exchange(request: ApiRequest): AppResult<String, AppError> {
        var mayRepeat = request.isRepeatable
        while (true) {
            try {
                val response = http.request { describe(request) }
                val body = response.bodyAsText()
                val error = response.toAppErrorOrNull(body)
                return if (error == null) AppResult.success(body) else AppResult.failure(error)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (problem: Exception) {
                if (!mayRepeat || !problem.isDroppedConnection()) return AppResult.failure(problem.toAppError())
                mayRepeat = false
                delay(REPEAT_AFTER_MS)
            }
        }
    }

    private fun parse(text: String): AppResult<ApiAnswer, AppError> {
        // An empty answer is a good one for calls whose answer nobody reads.
        if (text.isBlank()) return AppResult.success(ApiAnswer(JsonNull))
        return try {
            val envelope = ApiJson.parseToJsonElement(text) as? JsonObject ?: throw UnreadableRow("No envelope")
            val meta = (envelope["meta"] as? JsonObject)?.let(::JsonRow)
            val answer = ApiAnswer(envelope["data"] ?: JsonNull, meta?.text("cursor"), meta?.flag("has_more"), meta?.long("total"))
            AppResult.success(answer)
        } catch (problem: IllegalArgumentException) {
            AppResult.failure(AppError.Network.Serialization(problem))
        }
    }

    private fun <T : Any> ApiAnswer.value(read: (JsonRow) -> T?): AppResult<T, AppError> {
        val value = (data as? JsonObject)?.let { readOrNull(it, read) }
        return if (value == null) AppResult.failure(AppError.Network.Serialization()) else AppResult.success(value)
    }

    private fun <T : Any> ApiAnswer.page(
        offset: Int?,
        read: (JsonRow) -> T?,
    ): AppResult<Page<T>, AppError> {
        val list = data as? JsonObject
        val items = data as? JsonArray ?: list?.get("items") as? JsonArray
        if (items == null) return AppResult.failure(AppError.Network.Serialization())
        val row = list?.let(::JsonRow)
        val cursor = row?.text("next_cursor") ?: cursor
        val hasMore = row?.flag("has_more") ?: hasMore ?: (offset == null && cursor != null)
        val next =
            when {
                !hasMore -> null
                // Rows that could not be read count too: the server counts them.
                offset != null -> Offsets.cursor(offset + items.size)
                else -> cursor
            }
        return AppResult.success(Page(items.rows(read), next, savedBecause))
    }

    private fun <T> AppResult<Page<T>, AppError>.pageOrNull(): Page<T>? = (this as? AppResult.Success)?.value

    companion object {
        private const val REPEAT_AFTER_MS = 400L

        /** After these answers the saved copy is not for this person any more. */
        private val endsAccess = setOf(401, 403, 404, 410, 451)
    }
}

/** What every call of the API has in common, also the one that keeps sending. */
internal fun HttpRequestBuilder.describe(request: ApiRequest) {
    method = request.method
    attributes.put(AuthMode, request.auth)
    val parts = request.path.removePrefix("/").split('/')
    // An ID from a link must not lead to another route, and an empty one not to the list above it.
    require(parts.none { it.isEmpty() || it == "." || it == ".." }) { "Not a path: ${request.path}" }
    url {
        appendEncodedPathSegments(parts.map(WebAddress::encode))
        request.query.forEach { (key, value) -> parameters.append(key, value) }
    }
    val body = request.rawBody ?: request.body?.toString()
    if (body != null) setBody(TextContent(body, ContentType.Application.Json))
    val isPatient = request.isSlow || (body?.length ?: 0) > LARGE_BODY
    timeout {
        requestTimeoutMillis = if (isPatient) 600_000 else 30_000
        socketTimeoutMillis = if (isPatient) 120_000 else 20_000
        connectTimeoutMillis = 10_000
    }
    // Repeating is decided per call, see `isRepeatable`.
    retry { noRetry() }
}

private const val LARGE_BODY = 256 * 1024
