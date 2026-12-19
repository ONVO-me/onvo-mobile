package me.onvo.data.cache

import io.ktor.client.network.sockets.ConnectTimeoutException
import io.ktor.client.network.sockets.SocketTimeoutException
import io.ktor.utils.io.errors.IOException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import me.onvo.core.error.AppError
import me.onvo.data.http.StorageKeys
import me.onvo.data.http.currentEpochMillis
import me.onvo.domain.session.SessionScopedCache
import me.onvo.platform.storage.SecureStorage

/**
 * Disk cache of raw successful API response envelopes, scoped per identity
 * (`sha256(vuse ?: anonVuse ?: "guest")`).
 *
 * Mirrors iOS `ResponseCache.swift`:
 *  - Soft cap of 6 MiB total across all scopes; oldest files are evicted past the cap,
 *    amortized every 25 writes.
 *  - 14-day TTL; entries older than 14 days are ignored.
 *  - Fallback ONLY on network/connectivity errors (never on HTTP 4xx/5xx responses).
 *  - Used for `GET auth/status`, `GET posts/inbox` (list), and `GET posts/sent`.
 *  - Cleared on logout via [SessionScopedCache].
 */
class ResponseCache(
    private val secureStorage: SecureStorage,
    private val storage: ResponseCacheStorage = platformResponseCacheStorage(),
    private val nowMillis: () -> Long = { currentEpochMillis() },
    private val maxBytes: Long = MAX_BYTES,
    private val maxAgeMillis: Long = MAX_AGE_MILLIS,
    private val trimEvery: Int = TRIM_EVERY,
) : SessionScopedCache {
    private val mutex = Mutex()
    private var writesSinceTrim = 0

    suspend fun write(
        key: String,
        bytes: ByteArray,
    ) {
        mutex.withLock {
            val scopeDir = currentScopeDir()
            val fileName = "${Sha256.hex(key)}.json"
            storage.write(scopeDir, fileName, bytes, nowMillis())
            writesSinceTrim += 1
            if (writesSinceTrim >= trimEvery) {
                writesSinceTrim = 0
                trimIfNeededLocked()
            }
        }
    }

    suspend fun writeText(
        key: String,
        text: String,
    ) {
        write(key, text.encodeToByteArray())
    }

    suspend fun read(key: String): ByteArray? = mutex.withLock {
        val scopeDir = currentScopeDir()
        val fileName = "${Sha256.hex(key)}.json"
        val record = storage.read(scopeDir, fileName) ?: return@withLock null
        val age = nowMillis() - record.modifiedAtMillis
        if (age < 0L || age >= maxAgeMillis) {
            return@withLock null
        }
        record.bytes
    }

    suspend fun readText(key: String): String? = read(key)?.decodeToString()

    suspend fun clearAll() {
        mutex.withLock {
            writesSinceTrim = 0
            storage.clearAll()
        }
    }

    override fun clearSession() {
        writesSinceTrim = 0
        storage.clearAll()
    }

    private fun currentScopeDir(): String {
        val scope =
            secureStorage.getString(StorageKeys.VUSE)?.takeIf { it.isNotBlank() }
                ?: secureStorage.getString(StorageKeys.ANON_VUSE)?.takeIf { it.isNotBlank() }
                ?: DEFAULT_GUEST_SCOPE
        return Sha256.hex(scope)
    }

    private fun trimIfNeededLocked() {
        val files = storage.listAll()
        var total = files.sumOf { it.sizeBytes }
        if (total <= maxBytes) return
        for (file in files.sortedBy { it.modifiedAtMillis }) {
            storage.delete(file.scopeDir, file.fileName)
            total -= file.sizeBytes
            if (total <= maxBytes) break
        }
    }

    companion object {
        const val MAX_BYTES: Long = 6L * 1024L * 1024L
        const val MAX_AGE_MILLIS: Long = 14L * 24L * 60L * 60L * 1000L
        const val TRIM_EVERY: Int = 25
        private const val DEFAULT_GUEST_SCOPE = "guest"

        /** Stable cache key: `METHOD path?sortedQuery` (matches iOS `APIClient.cacheKey`). */
        fun cacheKey(
            method: String,
            path: String,
            query: Map<String, String?> = emptyMap(),
        ): String {
            val normalizedMethod = method.uppercase()
            val normalizedPath = path.trimStart('/')
            val sortedQuery =
                query.entries
                    .filter { !it.value.isNullOrEmpty() }
                    .sortedBy { it.key }
                    .joinToString("&") { "${it.key}=${it.value}" }
            return if (sortedQuery.isEmpty()) {
                "$normalizedMethod $normalizedPath"
            } else {
                "$normalizedMethod $normalizedPath?$sortedQuery"
            }
        }

        /** True only for transport/connectivity failures — never HTTP 4xx/5xx errors. */
        fun isNetworkThrowable(t: Throwable): Boolean =
            t is IOException || t is ConnectTimeoutException || t is SocketTimeoutException

        /** True only for connectivity/timeout [AppError]s — never HTTP errors. */
        fun isNetworkError(error: AppError): Boolean =
            error is AppError.Network.NoConnection || error is AppError.Network.Timeout
    }
}
