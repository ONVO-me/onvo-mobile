package me.onvo.data.session

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.data.TestServer
import me.onvo.data.bearer
import me.onvo.data.http.StorageKeys
import me.onvo.data.json
import me.onvo.data.server
import me.onvo.domain.session.LoginEnding

class TokenRenewalTest {
    private val fresh = TestServer.token("7", mark = "fresh")
    private val refresh = "/v3/auth/refresh"

    /** Pages that guests can read too answer an old token as if nobody were signed in, so it never leaves. */
    @Test
    fun anOldTokenIsRenewedBeforeItIsUsed() = runTest {
        val server =
            server { if (it.url.encodedPath == refresh) json(TestServer.pair(fresh, "next")) else json("""{"data":{}}""") }
        server.signIn(expiresAt = 1000)
        List(5) { async { server.api.get("feed") { it } } }.awaitAll()
        assertEquals(1, server.paths.count { it == refresh })
        assertEquals(
            setOf<String?>(fresh),
            server.requests
                .filter { it.url.encodedPath == "/v3/feed" }
                .map { it.bearer }
                .toSet(),
        )
        assertEquals("next", server.storage.getString(StorageKeys.REFRESH_TOKEN))
    }

    @Test
    fun aRefusedRenewalEndsTheLogin() = runTest {
        for ((code, status, ending) in listOf(
            Triple("unauthorized", 401, LoginEnding.Expired),
            Triple("suspended", 403, LoginEnding.Blocked),
        )) {
            val server =
                server { if (it.url.encodedPath == refresh) json(TestServer.refusal(code), status) else json("""{"data":{}}""") }
            server.signIn(expiresAt = 1000)
            assertIs<AppResult.Success<*>>(server.api.get("feed") { it })
            assertNull(server.requests.last().bearer, "the answer is one for a guest")
            assertEquals(ending, server.signals.ended.value)
            assertNull(server.storage.getString(StorageKeys.ACCESS_TOKEN))
            assertNull(server.storage.getString(StorageKeys.REFRESH_TOKEN))
        }
    }

    @Test
    fun aServerInTroubleDoesNotEndTheLogin() = runTest {
        val server =
            server {
                if (it.url.encodedPath ==
                    refresh
                ) {
                    json("", 503)
                } else {
                    json(TestServer.refusal("token_expired", """{"refresh":true}"""), 401)
                }
            }
        server.signIn()
        val error = assertIs<AppResult.Failure<AppError>>(server.api.get("feed") { it }).error
        assertEquals(503, assertIs<AppError.Network.ServerError>(error).statusCode)
        assertNull(server.signals.ended.value)
        assertEquals("refresh-a", server.storage.getString(StorageKeys.REFRESH_TOKEN))
    }

    /** The refresh token works once, so its answer has to arrive even when nobody waits any more. */
    @Test
    fun aClosedScreenDoesNotLoseTheNewToken() = runTest {
        val asked = CompletableDeferred<Unit>()
        val answer = CompletableDeferred<Unit>()
        val server =
            server {
                if (it.url.encodedPath != refresh) return@server json("""{"data":{}}""")
                asked.complete(Unit)
                answer.await()
                json(TestServer.pair(fresh, "next"))
            }
        server.signIn(expiresAt = 1000)
        val screen = launch { server.api.get("feed") { it } }
        asked.await()
        screen.cancel()
        answer.complete(Unit)
        screen.cancelAndJoin()
        assertEquals(fresh, server.storage.getString(StorageKeys.ACCESS_TOKEN))
        assertEquals("next", server.storage.getString(StorageKeys.REFRESH_TOKEN))
        assertTrue(server.requests.none { it.url.encodedPath == "/v3/feed" })
    }

    @Test
    fun theAccountInAToken() {
        assertEquals("7", AccessToken.read(TestServer.token("7"))?.subject)
        for (text in listOf(null, "", "a.b", "a.%%%.c", "a.e30.c")) assertNull(AccessToken.read(text), text)
        val token = AccessToken.read(TestServer.token("7", expiresAt = 100))
        assertEquals(listOf(false, true), listOf(69_000L, 71_000L).map { token?.isAboutToExpire(it) })
    }

    @Test
    fun aRefusedRegion() = runTest {
        val server = server { json(TestServer.refusal("region_blocked"), 451) }
        assertIs<AppResult.Failure<AppError>>(server.api.get("feed") { it })
        assertTrue(server.signals.isRegionBlocked.value)
    }
}
