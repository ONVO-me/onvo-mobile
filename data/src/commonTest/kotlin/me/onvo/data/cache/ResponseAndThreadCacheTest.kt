package me.onvo.data.cache

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.url
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import io.ktor.utils.io.errors.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.test.runTest
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.data.http.StorageKeys
import me.onvo.data.repository.MessagingRepositoryImpl
import me.onvo.domain.common.PageCursor
import me.onvo.domain.feature.messaging.InboxBucket
import me.onvo.domain.feature.messaging.InboxTab
import me.onvo.platform.storage.SecureStorage

class ResponseAndThreadCacheTest {
    @Test
    fun sha256MatchesStandardTestVectors() {
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            Sha256.hex(""),
        )
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            Sha256.hex("abc"),
        )
    }

    @Test
    fun responseCacheScopesByVuseThenAnonVuseThenGuest() = runTest {
        val secure = MapSecureStorage()
        val storage = FakeCacheStorage()
        val cache = ResponseCache(secureStorage = secure, storage = storage, nowMillis = { 1_000L })

        // 1. Guest scope
        cache.writeText("GET auth/status", "guest-data")
        assertEquals("guest-data", cache.readText("GET auth/status"))
        assertEquals(Sha256.hex("guest"), storage.listAll().single().scopeDir)

        // 2. Anon vuse scope isolates from guest
        secure.putString(StorageKeys.ANON_VUSE, "anon_v_1")
        assertNull(cache.readText("GET auth/status"))
        cache.writeText("GET auth/status", "anon-data")
        assertEquals("anon-data", cache.readText("GET auth/status"))

        // 3. User vuse scope isolates from anon
        secure.putString(StorageKeys.VUSE, "user_v_1")
        assertNull(cache.readText("GET auth/status"))
        cache.writeText("GET auth/status", "user-data")
        assertEquals("user-data", cache.readText("GET auth/status"))

        // Logout wipes everything
        cache.clearSession()
        assertEquals(0, storage.listAll().size)
    }

    @Test
    fun responseCacheEnforcesFourteenDayTtl() = runTest {
        val secure = MapSecureStorage().apply { putString(StorageKeys.VUSE, "u1") }
        val storage = FakeCacheStorage()
        var now = 10_000L
        val cache = ResponseCache(secureStorage = secure, storage = storage, nowMillis = { now })

        cache.writeText("GET posts/inbox", """{"data":{"items":[]}}""")
        now = 10_000L + ResponseCache.MAX_AGE_MILLIS - 1L
        assertNotNull(cache.readText("GET posts/inbox"))

        now = 10_000L + ResponseCache.MAX_AGE_MILLIS
        assertNull(cache.readText("GET posts/inbox"))
    }

    @Test
    fun responseCacheEvictsOldestFilesPastSixMiBCap() = runTest {
        val secure = MapSecureStorage().apply { putString(StorageKeys.VUSE, "u1") }
        val storage = FakeCacheStorage()
        var now = 1_000L
        val cache =
            ResponseCache(
                secureStorage = secure,
                storage = storage,
                nowMillis = { now },
                maxBytes = 100L,
                trimEvery = 3,
            )

        cache.write("k1", ByteArray(40))
        now = 2_000L
        cache.write("k2", ByteArray(40))
        now = 3_000L
        // 3rd write triggers trim (total 120 > 100 -> evicts oldest k1 -> total 80 <= 100).
        cache.write("k3", ByteArray(40))

        assertNull(cache.read("k1"))
        assertNotNull(cache.read("k2"))
        assertNotNull(cache.read("k3"))
    }

    @Test
    fun inboxAndSentFallBackToResponseCacheOnlyOnNetworkErrors() = runTest {
        val secure = MapSecureStorage().apply { putString(StorageKeys.VUSE, "v1") }
        val cache = ResponseCache(secureStorage = secure, storage = FakeCacheStorage(), nowMillis = { 5_000L })
        var mode = "ok"
        val http =
            HttpClient(
                MockEngine { request ->
                    when (mode) {
                        "network_error" -> throw IOException("offline")
                        "http_500" ->
                            respond(
                                content = """{"error":{"code":"internal_error","message":"boom"}}""",
                                status = HttpStatusCode.InternalServerError,
                                headers = headersOf(HttpHeaders.ContentType, "application/json"),
                            )
                        else -> {
                            val id = if (request.url.encodedPath.endsWith("/sent")) "s1" else "m1"
                            val itemJson =
                                """{"id":"$id","body":"cached hello","created_at":"2026-01-01T00:00:00Z"}"""
                            respond(
                                content = """{"data":{"items":[$itemJson],"has_more":false}}""",
                                status = HttpStatusCode.OK,
                                headers = headersOf(HttpHeaders.ContentType, "application/json"),
                            )
                        }
                    }
                },
            ) {
                expectSuccess = false
                install(ContentNegotiation) { json() }
                defaultRequest {
                    url("https://api.test/v3/")
                    contentType(ContentType.Application.Json)
                }
            }

        val repo = MessagingRepositoryImpl(http, responseCache = cache)
        // Populate cache for Inbox and Sent
        val inboxOnline = assertIs<AppResult.Success<InboxBucket>>(repo.fetchInbox(InboxTab.Inbox, PageCursor.FirstPage)).value
        assertEquals("m1", inboxOnline.conversations.single().id)
        val sentOnline = assertIs<AppResult.Success<InboxBucket>>(repo.fetchInbox(InboxTab.Sent, PageCursor.FirstPage)).value
        assertEquals("s1", sentOnline.conversations.single().id)

        // Network error -> serves cached data for both Inbox and Sent
        mode = "network_error"
        val inboxCached = assertIs<AppResult.Success<InboxBucket>>(repo.fetchInbox(InboxTab.Inbox, PageCursor.FirstPage)).value
        assertEquals("m1", inboxCached.conversations.single().id)
        val sentCached = assertIs<AppResult.Success<InboxBucket>>(repo.fetchInbox(InboxTab.Sent, PageCursor.FirstPage)).value
        assertEquals("s1", sentCached.conversations.single().id)

        // HTTP 500 -> MUST NOT fall back to cache
        mode = "http_500"
        val err = assertIs<AppResult.Failure<AppError>>(repo.fetchInbox(InboxTab.Inbox, PageCursor.FirstPage)).error
        assertIs<AppError.Network.ServerError>(err)
        http.close()
    }

    @Test
    fun threadCacheEnforcesFifoCap80AndClearsOnLogoutAndRelationshipChange() {
        val cache = ThreadCache()
        // Non-root and blank entries are ignored
        cache.put("", "a1", isRoot = true)
        cache.put("p0", "a0", isRoot = false)
        assertEquals(0, cache.size)

        for (i in 1..85) {
            cache.put("p$i", "a$i")
        }
        assertEquals(80, cache.size)
        // Oldest 5 (p1..p5) evicted FIFO
        assertNull(cache.answerId("p1"))
        assertNull(cache.answerId("p5"))
        assertEquals("a6", cache.answerId("p6"))
        assertEquals("a85", cache.answerId("p85"))

        cache.remove("p6")
        assertNull(cache.answerId("p6"))

        cache.onRelationshipChanged()
        assertEquals(0, cache.size)

        cache.put("p99", "a99")
        cache.clearSession()
        assertEquals(0, cache.size)
    }

    private class FakeCacheStorage : ResponseCacheStorage {
        private val files = mutableMapOf<Pair<String, String>, CachedFileRecord>()

        override fun write(
            scopeDir: String,
            fileName: String,
            bytes: ByteArray,
            nowMillis: Long,
        ) {
            files[scopeDir to fileName] = CachedFileRecord(bytes.copyOf(), nowMillis)
        }

        override fun read(
            scopeDir: String,
            fileName: String,
        ): CachedFileRecord? = files[scopeDir to fileName]

        override fun listAll(): List<CachedFileMeta> =
            files.map { (key, rec) ->
                CachedFileMeta(key.first, key.second, rec.bytes.size.toLong(), rec.modifiedAtMillis)
            }

        override fun delete(
            scopeDir: String,
            fileName: String,
        ) {
            files.remove(scopeDir to fileName)
        }

        override fun clearAll() {
            files.clear()
        }
    }

    private class MapSecureStorage : SecureStorage {
        private val map = mutableMapOf<String, String>()
        override fun putString(key: String, value: String) {
            map[key] = value
        }
        override fun getString(key: String): String? = map[key]
        override fun remove(key: String) {
            map.remove(key)
        }
        override fun clear() {
            map.clear()
        }
        override fun contains(key: String): Boolean = key in map
    }
}
