package me.onvo.data.social

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import java.io.IOException
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import me.onvo.core.dispatcher.AppCoroutineScope
import me.onvo.data.api.Api
import me.onvo.data.api.ApiJson
import me.onvo.data.api.ResponseCache

/** A request as the server saw it. */
class Seen(
    val line: String,
    val query: Map<String, String>,
    val body: JsonElement?,
    val raw: HttpRequestData,
)

class Answer(
    val body: String,
    val status: Int = 200,
)

/**
 * Answers requests from a table of "METHOD path". Every line keeps its answers in order, and the
 * last one stays.
 */
class FakeServer(
    private val test: TestScope,
) {
    val seen = mutableListOf<Seen>()
    val lines: List<String> get() = seen.map { it.line }
    private val table = mutableMapOf<String, ArrayDeque<suspend (Seen) -> Answer>>()

    fun on(
        line: String,
        answer: suspend (Seen) -> Answer,
    ) = apply { table.getOrPut(line, ::ArrayDeque).addLast(answer) }

    fun on(
        line: String,
        body: String,
        status: Int = 200,
    ) = on(line) { Answer(body, status) }

    fun fixture(
        line: String,
        name: String,
    ) = on(line, fixture(name))

    fun offline(line: String) = on(line) { throw IOException("offline") }

    fun count(line: String): Int = lines.count { it == line }

    val http =
        HttpClient(MockEngine) {
            engine {
                dispatcher = StandardTestDispatcher(test.testScheduler)
                addHandler { request ->
                    val path = request.url.encodedPath.removePrefix("/v3")
                    val text =
                        (request.body as? TextContent)?.text
                            ?: (request.body as? OutgoingContent.ByteArrayContent)?.bytes()?.decodeToString()
                    val seenNow =
                        Seen(
                            request.method.value + " " + path,
                            request.url.parameters
                                .entries()
                                .associate { it.key to it.value.first() },
                            text?.takeIf { it.startsWith("{") }?.let(ApiJson::parseToJsonElement),
                            request,
                        )
                    seen += seenNow
                    val answers = table[seenNow.line]
                    val answer =
                        when {
                            answers == null -> Answer("""{"error":{"code":"not_found","message":"No answer for ${seenNow.line}"}}""", 404)
                            answers.size > 1 -> answers.removeFirst()(seenNow)
                            else -> answers.first()(seenNow)
                        }
                    respond(answer.body, HttpStatusCode.fromValue(answer.status), headersOf(HttpHeaders.ContentType, "application/json"))
                }
            }
            defaultRequest { url("http://127.0.0.1/v3/") }
        }

    val api = Api(http, ResponseCache(folder = null, io = StandardTestDispatcher(test.testScheduler), account = { "1" }))
    val app = AppCoroutineScope(test.backgroundScope)

    companion object {
        fun fixture(name: String): String =
            checkNotNull(FakeServer::class.java.getResource("/fixtures/$name.json")) { "No fixture $name" }.readText()

        /** What the reference client sent for the same thing. */
        fun recorded(name: String): JsonObject = ApiJson
            .parseToJsonElement(fixture("requests-social"))
            .jsonObject
            .getValue(name)
            .jsonObject

        const val EMPTY = """{"data":{}}"""

        fun error(
            code: String,
            message: String = "",
            details: String = "{}",
        ) = """{"error":{"code":"$code","message":"$message","details":$details}}"""
    }
}

/** The JSON of a post, for lists that are made up. */
fun postJson(
    id: Int,
    post: Int = id,
    liked: Boolean = false,
    root: Boolean = true,
    parent: Int? = null,
    author: Int = 7,
    body: String = "Post $id",
    createdAt: String = "2026-12-24T20:00:00.000Z",
) = """{"id":"$id","post_id":"$post","parent_message_id":${parent?.let { "\"$it\"" }},"body":"$body","is_root":$root,
    "author":{"id":"$author","username":"person$author"},"counts":{"likes":3,"replies":1},
    "viewer":{"liked":$liked},"created_at":"$createdAt"}"""

fun feedJson(
    vararg posts: String,
    next: String? = null,
) = """{"data":{"items":[${posts.joinToString()}],"next_cursor":${next?.let { "\"$it\"" }},"has_more":${next != null}}}"""

fun threadJson(vararg posts: String) = """{"data":[${posts.joinToString()}],"meta":{"has_more":false}}"""
