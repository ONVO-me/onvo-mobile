package me.onvo.data.account

import com.russhwolf.settings.MapSettings
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.HttpClientEngineFactory
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.HttpRequestData
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.contentType
import io.ktor.http.headersOf
import java.io.IOException
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.io.files.Path
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.data.api.Api
import me.onvo.data.api.ApiJson
import me.onvo.data.api.ResponseCache
import me.onvo.data.http.StorageKeys
import me.onvo.data.settings.KvStore
import me.onvo.domain.session.SessionScopedCache
import me.onvo.platform.storage.SecureStorage

/** One request that reached the server, without the version in its route. */
class Call(
    request: HttpRequestData,
) {
    val route = request.method.value + " " + request.url.encodedPath.removePrefix("/v3/")
    val query: Map<String, String> =
        request.url.parameters
            .entries()
            .associate { it.key to it.value.first() }
    val text: String? = (request.body as? TextContent)?.text
    val body: JsonObject get() = ApiJson.parseToJsonElement(checkNotNull(text)).jsonObject
    val authorization: String? = request.headers[HttpHeaders.Authorization]
}

/** @property status 0 loses the answer on the way. */
class Reply(
    val body: String,
    val status: Int = 200,
)

fun data(json: String) = Reply("""{"data":$json}""")

fun refusal(
    status: Int,
    message: String = "",
    details: String = "{}",
    code: String = "refused",
) = Reply("""{"error":{"code":"$code","message":"$message","details":$details}}""", status)

val lost = Reply("", 0)

fun fixture(path: String) = Reply(checkNotNull(Call::class.java.getResource("/fixtures/$path.json")) { path }.readText())

class MemoryStorage : SecureStorage {
    val values = HashMap<String, String>()

    override fun getString(key: String): String? = values[key]

    override fun putString(
        key: String,
        value: String,
    ) {
        values[key] = value
    }

    override fun remove(key: String) {
        values -= key
    }

    override fun clear() = values.clear()

    override fun contains(key: String): Boolean = key in values
}

/** The API in virtual time. A route without an answer accepts everything that is sent. */
@OptIn(ExperimentalCoroutinesApi::class)
class FakeServer(
    private val test: TestScope,
    folder: Path? = null,
) {
    val calls = mutableListOf<Call>()
    var takes = 20L
    var mostAtOnce = 0
        private set
    private var atOnce = 0
    private val routes = HashMap<String, (Call) -> Reply>()

    fun on(
        route: String,
        reply: (Call) -> Reply,
    ) {
        routes[route] = reply
    }

    fun on(
        route: String,
        reply: Reply,
    ) = on(route) { reply }

    fun forget(route: String) {
        routes -= route
    }

    fun sent(route: String): List<Call> = calls.filter { it.route == route }

    fun bodies(route: String): List<String?> = sent(route).map { it.text }

    private val engine =
        object : HttpClientEngineFactory<MockEngineConfig> {
            override fun create(block: MockEngineConfig.() -> Unit): HttpClientEngine = MockEngine.create {
                block()
                dispatcher = StandardTestDispatcher(test.testScheduler)
                addHandler { request ->
                    val call = Call(request)
                    calls += call
                    val reply = routes[call.route]?.invoke(call) ?: data("""{"ok":true}""")
                    atOnce += 1
                    mostAtOnce = maxOf(mostAtOnce, atOnce)
                    try {
                        delay(takes)
                    } finally {
                        atOnce -= 1
                    }
                    if (reply.status == 0) throw IOException("lost")
                    respond(reply.body, HttpStatusCode.fromValue(reply.status), headersOf(HttpHeaders.ContentType, "application/json"))
                }
            }
        }

    val http =
        HttpClient(engine) {
            expectSuccess = false
            defaultRequest {
                url("https://api.test/v3/")
                contentType(ContentType.Application.Json)
            }
        }
    val storage =
        MemoryStorage().apply {
            putString(StorageKeys.ACCESS_TOKEN, "access")
            putString(StorageKeys.REFRESH_TOKEN, "refresh")
        }
    val values = KvStore(MapSettings())
    val answers = ResponseCache(folder, StandardTestDispatcher(test.testScheduler), account = { "7" })
    val api = Api(http, answers)
    val caches = mutableListOf<SessionScopedCache>()
    val tokens = LoginTokens(storage) { caches }
    val now: () -> Instant = { START + test.currentTime.milliseconds }

    companion object {
        val START = Instant.parse("2026-12-25T10:00:00Z")
    }
}

fun <T> AppResult<T, *>.ok(): T = when (this) {
    is AppResult.Success -> value
    is AppResult.Failure -> throw AssertionError("Failed with $error")
}

fun <E : AppError> AppResult<*, E>.failed(): E = when (this) {
    is AppResult.Success -> throw AssertionError("Worked: $value")
    is AppResult.Failure -> error
}
