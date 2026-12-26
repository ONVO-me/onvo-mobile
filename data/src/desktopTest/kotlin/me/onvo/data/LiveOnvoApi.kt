package me.onvo.data

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import me.onvo.core.log.AppLogger
import me.onvo.data.config.BaseUrlProvider
import me.onvo.data.config.StaticBaseUrlProvider
import me.onvo.data.http.ApiClientFactory
import me.onvo.data.http.StorageKeys
import me.onvo.platform.fingerprint.DeviceFingerprintGenerator
import me.onvo.platform.storage.SecureStorage

/**
 * Shared harness for LOCAL onvo-new-api (`/v3`) integration tests (toggle-gated). Builds a real
 * Ktor client pointed at the test stack, `http://127.0.0.1:41851/`, and logs in via `POST /v3/auth/login` with the
 * seeded dev account (`you` / `password123`). Never touches production.
 */
internal object LiveOnvoApi {
    /** Seeded dev login (any of: you, maya, sana, ava, leo, diego, kenji) / password123. */
    const val DEV_IDENTIFIER = "you"
    const val DEV_PASSWORD = "password123"

    val enabled: Boolean =
        (System.getProperty("onvo.liveTests") in setOf("1", "true")) ||
            (System.getenv("ONVO_LIVE_TESTS") in setOf("1", "true"))

    private val json =
        Json {
            ignoreUnknownKeys = true
            isLenient = true
        }

    /**
     * A [BaseUrlProvider] pinned to LOCAL onvo-new-api (override with ONVO_API_BASE_URL if needed).
     * NEVER defaults to production.
     */
    fun baseUrlProvider(): BaseUrlProvider {
        val env = (System.getProperty("onvo.apiBaseUrl") ?: System.getenv("ONVO_API_BASE_URL"))?.takeIf { it.isNotBlank() }
        val config =
            me.onvo.data.config
                .resolveBackendConfig(env ?: "http://127.0.0.1:41851/", null, null)
        return StaticBaseUrlProvider(config)
    }

    // Token cache keyed by identifier. The dev server caps sessions per IP (SESSION_LIMIT_PER_IP)
    // and rate-limits /auth/login, so logging in afresh in every test trips eviction/429 once the
    // full suite runs together. We log in ONCE per identifier and reuse the (access, refresh) pair
    // across every test client — one session per user for the whole run.
    private val tokenCache = mutableMapOf<String, Pair<String, String>>()
    private val cacheMutex = Mutex()

    /** Build a client and bind its session to the seeded dev account. */
    suspend fun loggedInClient(): HttpClient = clientLoggedInAs(DEV_IDENTIFIER, DEV_PASSWORD)

    /** Build a client logged in as [identifier] / [rawPassword], reusing a cached token if present. */
    suspend fun clientLoggedInAs(
        identifier: String,
        rawPassword: String,
    ): HttpClient {
        val storage = MemStorage()
        val http =
            ApiClientFactory(
                engineFactory = CIO,
                baseUrlProvider = baseUrlProvider(),
                secureStorage = storage,
                fingerprintGenerator = FixedFp(),
                logger = NoLog(),
            ).create()
        val tokens =
            cacheMutex.withLock {
                tokenCache[identifier] ?: run {
                    val res =
                        http.post {
                            url("auth/login")
                            setBody(mapOf("identifier" to identifier, "password" to rawPassword))
                        }
                    val data = json.parseToJsonElement(res.bodyAsText()).jsonObject["data"]?.jsonObject
                    val access = data?.get("access_token")?.jsonPrimitive?.content
                    val refresh = data?.get("refresh_token")?.jsonPrimitive?.content
                    if (access != null && refresh != null) {
                        (access to refresh).also { tokenCache[identifier] = it }
                    } else {
                        null
                    }
                }
            }
        // Persist the cached access/refresh tokens into this client's storage so authPlugin attaches them.
        tokens?.let {
            storage.putString(StorageKeys.ACCESS_TOKEN, it.first)
            storage.putString(StorageKeys.REFRESH_TOKEN, it.second)
        }
        return http
    }

    private class MemStorage : SecureStorage {
        private val m = mutableMapOf<String, String>()

        override fun putString(
            key: String,
            value: String,
        ) {
            m[key] = value
        }

        override fun getString(key: String): String? = m[key]

        override fun remove(key: String) {
            m.remove(key)
        }

        override fun clear() = m.clear()

        override fun contains(key: String): Boolean = key in m
    }

    private class FixedFp : DeviceFingerprintGenerator {
        override suspend fun getOrCreate(): String = "live-it-fp"
    }

    private class NoLog : AppLogger {
        override fun verbose(
            message: String,
            throwable: Throwable?,
            tag: String?,
        ) = Unit

        override fun debug(
            message: String,
            throwable: Throwable?,
            tag: String?,
        ) = Unit

        override fun info(
            message: String,
            throwable: Throwable?,
            tag: String?,
        ) = Unit

        override fun warn(
            message: String,
            throwable: Throwable?,
            tag: String?,
        ) = Unit

        override fun error(
            message: String,
            throwable: Throwable?,
            tag: String?,
        ) = Unit
    }
}
