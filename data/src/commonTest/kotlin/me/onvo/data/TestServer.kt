package me.onvo.data

import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.HttpClientEngineFactory
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlin.io.encoding.Base64
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.io.files.Path
import kotlinx.io.files.SystemTemporaryDirectory
import me.onvo.core.log.AppLogger
import me.onvo.data.api.Api
import me.onvo.data.api.ResponseCache
import me.onvo.data.config.LocalBackend
import me.onvo.data.config.StaticBaseUrlProvider
import me.onvo.data.http.ApiClientFactory
import me.onvo.data.http.ClientIdentity
import me.onvo.data.http.StorageKeys
import me.onvo.data.session.SessionSignals
import me.onvo.data.session.accountOf
import me.onvo.platform.fingerprint.DeviceFingerprintGenerator
import me.onvo.platform.storage.SecureStorage

/** The real client against a server that a test writes down. */
internal class TestServer(
    dispatcher: CoroutineDispatcher,
    private val answer: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData,
) {
    val requests = mutableListOf<HttpRequestData>()
    val storage = MapStorage()
    val signals = SessionSignals()
    val logs = mutableListOf<String>()

    private val engine =
        object : HttpClientEngineFactory<MockEngineConfig> {
            override fun create(block: MockEngineConfig.() -> Unit): HttpClientEngine = MockEngine(
                MockEngineConfig().apply {
                    this.dispatcher = dispatcher
                    reuseHandlers = true
                    addHandler { request ->
                        requests += request
                        answer(request)
                    }
                },
            )
        }

    val http: HttpClient =
        ApiClientFactory(
            engineFactory = engine,
            baseUrlProvider = StaticBaseUrlProvider(LocalBackend.forHost("api.test")),
            secureStorage = storage,
            fingerprintGenerator =
                object : DeviceFingerprintGenerator {
                    override suspend fun getOrCreate() = "unused"
                },
            logger = ListLogger(logs),
            signals = signals,
            identity = ClientIdentity("1.2.3", "16", "Mäker (X);1") { "ar" },
        ).create()

    val cache =
        ResponseCache(
            folder = Path(SystemTemporaryDirectory, "onvo-test-${kotlin.random.Random.nextLong()}"),
            io = dispatcher,
            account = accountOf(storage),
        )
    val api = Api(http, cache)

    fun signIn(
        account: String = "7",
        expiresAt: Long = FAR,
        mark: String = "a",
    ) {
        storage.putString(StorageKeys.ACCESS_TOKEN, token(account, expiresAt, mark))
        storage.putString(StorageKeys.REFRESH_TOKEN, "refresh-$mark")
    }

    val paths: List<String> get() = requests.map { it.url.encodedPath }

    companion object {
        const val FAR = 99_999_999_999L

        fun token(
            account: String,
            expiresAt: Long = FAR,
            mark: String = "",
        ): String {
            val claims = """{"sub":"$account","exp":$expiresAt,"mark":"$mark"}"""
            return "h." + Base64.UrlSafe.encode(claims.encodeToByteArray()).trimEnd('=') + ".s"
        }

        fun pair(
            token: String,
            refresh: String,
        ) = """{"data":{"access_token":"$token","refresh_token":"$refresh","token_type":"Bearer","expires_in":900,"vuse":"v"}}"""

        fun refusal(
            code: String,
            details: String = "{}",
            message: String = "",
        ) = """{"error":{"code":"$code","message":"$message","details":$details}}"""
    }
}

/** Answers in the time of the test. Otherwise every request would run into its limit of virtual time. */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun TestScope.server(answer: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData) =
    TestServer(StandardTestDispatcher(testScheduler), answer)

internal fun MockRequestHandleScope.json(
    body: String,
    status: Int = 200,
    vararg headers: Pair<String, String>,
): HttpResponseData = respond(
    body,
    HttpStatusCode.fromValue(status),
    headersOf(HttpHeaders.ContentType to listOf("application/json"), *headers.map { it.first to listOf(it.second) }.toTypedArray()),
)

internal val HttpRequestData.bearer: String? get() = headers[HttpHeaders.Authorization]?.removePrefix("Bearer ")

internal suspend fun HttpRequestData.text(): String = body.toByteArray().decodeToString()

internal class MapStorage : SecureStorage {
    private val map = mutableMapOf<String, String>()

    override fun putString(
        key: String,
        value: String,
    ) {
        map[key] = value
    }

    override fun getString(key: String): String? = map[key]

    override fun remove(key: String) {
        map.remove(key)
    }

    override fun clear() = map.clear()

    override fun contains(key: String): Boolean = key in map
}

private class ListLogger(
    private val lines: MutableList<String>,
) : AppLogger {
    override fun verbose(
        message: String,
        throwable: Throwable?,
        tag: String?,
    ) = add(message)

    override fun debug(
        message: String,
        throwable: Throwable?,
        tag: String?,
    ) = add(message)

    override fun info(
        message: String,
        throwable: Throwable?,
        tag: String?,
    ) = add(message)

    override fun warn(
        message: String,
        throwable: Throwable?,
        tag: String?,
    ) = add(message)

    override fun error(
        message: String,
        throwable: Throwable?,
        tag: String?,
    ) = add(message)

    private fun add(line: String) {
        lines += line
    }
}
