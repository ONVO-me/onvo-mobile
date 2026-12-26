package me.onvo.data.api

import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import me.onvo.core.error.AppError
import me.onvo.core.error.PlanReason
import me.onvo.core.error.field
import me.onvo.core.error.planReason
import me.onvo.core.error.retryAfter
import me.onvo.core.paging.PagedList
import me.onvo.core.result.AppResult
import me.onvo.data.TestServer
import me.onvo.data.bearer
import me.onvo.data.http.appError
import me.onvo.data.json
import me.onvo.data.server
import me.onvo.data.text
import me.onvo.domain.session.SessionGeneration

class ApiTest {
    private fun <T> AppResult<T, AppError>.value(): T = assertIs<AppResult.Success<T>>(this).value

    private fun AppResult<*, AppError>.error(): AppError = assertIs<AppResult.Failure<AppError>>(this).error

    private val one = """{"data":{"id":1}}"""

    @Test
    fun whatIsSent() = runTest {
        val server = server { json(one) }
        server.signIn()
        server.api.get("users/a b\u00fc%2F", "q" to "x&y", "cursor" to null, "limit" to 5) { it.id("id") }.value()
        server.api.put("games/x/library", jsonBody("saved" to true, "note" to null)).value()
        server.api.post("posts/1/view").value()
        val (get, put, post) = server.requests
        assertEquals("/v3/users/a%20b%C3%BC%252F", get.url.encodedPath)
        assertEquals("q=x%26y&limit=5", get.url.encodedQuery)
        assertEquals("""{"saved":true}""", put.text())
        assertEquals("application/json", put.body.contentType.toString())
        assertEquals("", post.text())
        assertEquals("ONVO-Android/1.2.3 (Android 16; Mker X1)", get.headers[HttpHeaders.UserAgent])
        assertEquals("ar", get.headers[HttpHeaders.AcceptLanguage])
        assertEquals("1.2.3", get.headers["X-Onvo-App-Version"])
        val token = assertNotNull(get.bearer)
        assertTrue(server.logs.isNotEmpty() && server.logs.none { token in it }, "no token in the log")
    }

    @Test
    fun anIdCanNotLeadToAnotherRoute() = runTest {
        val server = server { json(one) }
        for (id in listOf("..", ".", "", "a/../b")) server.api.get("users/$id") { it }.error()
        assertEquals(0, server.requests.size)
    }

    @Test
    fun bothFormsOfAList() = runTest {
        val server =
            server { request ->
                val cursor = request.url.parameters["cursor"]
                when {
                    request.url.encodedPath.endsWith("bare") ->
                        json("""{"data":[{"id":1},{"no":1},{"id":2}],"meta":{"cursor":"n","has_more":true,"total":9}}""")
                    cursor == null -> json("""{"data":{"items":[{"id":1}],"next_cursor":"n","has_more":true}}""")
                    else -> json("""{"data":{"items":[{"id":2}],"next_cursor":"m","has_more":false}}""")
                }
            }
        val bare =
            server.api
                .page({ ApiRequest.get("bare", "cursor" to it) }) { it.id("id") }
                .load(null)
                .value()
        assertEquals(listOf("1", "2"), bare.items)
        assertEquals("n", bare.next)
        val list = PagedList(this, server.api.page({ ApiRequest.get("wrapped", "cursor" to it) }) { it.id("id") }) { it }
        list.load().join()
        list.loadMore().join()
        assertEquals(listOf("1", "2"), list.items)
        assertNull(server.requests[1].url.parameters["cursor"])
        assertEquals("n", server.requests[2].url.parameters["cursor"])
        assertEquals(false, list.state.value.hasMore)
    }

    /** The server counts rows that this build can not read. */
    @Test
    fun offsetsCountEveryRow() = runTest {
        val server =
            server { request ->
                if (request.url.parameters["offset"] == "0") {
                    json("""{"data":{"items":[{"id":1},{}],"has_more":true}}""")
                } else {
                    json("""{"data":{"items":[{"id":3}],"has_more":false}}""")
                }
            }
        val list = PagedList(this, server.api.offsetPage({ ApiRequest.get("rows", "offset" to it) }) { it.id("id") }) { it }
        list.load().join()
        list.loadMore().join()
        assertEquals(listOf("1", "3"), list.items)
        assertEquals(listOf("0", "2"), server.requests.map { it.url.parameters["offset"] })
    }

    @Test
    fun answersNobodyCanRead() = runTest {
        val bodies = ArrayDeque(listOf("<html>", "[]", """{"data":[]}""", """{"data":{}}"""))
        val server = server { json(bodies.removeFirst()) }
        repeat(4) { assertIs<AppError.Network.Serialization>(server.api.get("a") { it.id("id") }.error()) }
    }

    @Test
    fun anEmptyAnswerIsFineForAnAction() = runTest {
        val server = server { json("", 204) }
        server.api.delete("posts/1").value()
    }

    @Test
    fun aDroppedConnectionIsTriedOnceMore() = runTest {
        val server = server { throw IOException("closed") }
        assertIs<AppError.Network.NoConnection>(server.api.get("a") { it }.error())
        assertEquals(2, server.requests.size)
        server.api.post("messages", jsonBody("body" to "hi")).error()
        assertEquals(3, server.requests.size, "a message must not be sent twice")
        server.api.send(ApiRequest(HttpMethod.Post, "seen", isRepeatable = true)).error()
        assertEquals(5, server.requests.size)
    }

    @Test
    fun savedAnswers() = runTest {
        var mode = "good"
        val server =
            server {
                when (mode) {
                    "good" -> json(one)
                    "offline" -> throw IOException("no route")
                    "forbidden" -> json(TestServer.refusal("forbidden"), 403)
                    else -> json("", 500)
                }
            }
        server.signIn("7")
        val request = ApiRequest.get("a", "b" to 1, cached = true)

        suspend fun ask() = server.api.load(request) { it.id("id") }
        assertNull(server.api.cached(request) { it.id("id") })
        ask().value()
        mode = "broken"
        assertIs<AppError.Network.ServerError>(ask().error(), "only a lost connection makes an old answer right")
        mode = "offline"
        assertEquals("1", ask().value())
        assertIs<AppError.Network.NoConnection>(
            server.api
                .answer(request)
                .value()
                .savedBecause,
        )
        assertIs<AppError.Network.NoConnection>(server.api.fresh(request) { it }.error())
        assertIs<AppError.Network.NoConnection>(server.api.get("a", "b" to 2, cached = true) { it }.error(), "another page")

        server.signIn("8")
        assertIs<AppError.Network.NoConnection>(ask().error(), "another account")
        server.signIn("7")
        assertEquals("1", ask().value())
        mode = "forbidden"
        ask().error()
        mode = "offline"
        assertIs<AppError.Network.NoConnection>(ask().error(), "what may not be read any more is gone")
    }

    @Test
    fun aSignOutDeletesSavedAnswers() = runTest {
        val server = server { json(one) }
        server.signIn()
        val request = ApiRequest.get("a", cached = true)
        server.api.load(request) { it }.value()
        assertNotNull(server.api.peek(request))

        // An answer that is still on its way when the login ends.
        val late = assertNotNull(server.cache.begin("late"))
        server.cache.clearSession()
        SessionGeneration.advance()
        assertNull(server.api.peek(request))
        server.cache.finish(late, one)
        assertNull(server.cache.read("late"))
    }

    @Test
    fun theNewestRequestOwnsTheFile() = runTest {
        val server = server { json(one) }
        server.signIn()
        val old = assertNotNull(server.cache.begin("k"))
        val new = assertNotNull(server.cache.begin("k"))
        server.cache.finish(new, "new")
        server.cache.finish(old, "old")
        assertEquals("new", server.cache.read("k"))
    }

    @Test
    fun refusals() {
        fun error(
            status: Int,
            code: String,
            details: String = "{}",
            message: String = "",
        ) = appError(status, TestServer.refusal(code, details, message))

        assertIs<AppError.Auth.SessionExpired>(error(401, "unauthorized"))
        assertIs<AppError.Auth.AccountLocked>(error(403, "suspended"))
        assertEquals(403, assertIs<AppError.Network.ClientError>(error(403, "forbidden")).statusCode)
        assertEquals("username", error(422, "validation_failed", """{"path":"/username"}""").field)
        assertIs<AppError.Network.Conflict>(error(409, "conflict"))
        assertIs<AppError.Network.RegionBlocked>(error(451, "region_blocked"))
        assertIs<AppError.Network.ServerError>(error(503, "worker_unavailable"))
        val limit = error(429, "rate_limited", """{"reason":"story_limit","retryAfterMs":2500,"limit":3}""")
        assertEquals("story_limit", limit.refusal?.reason)
        assertEquals(3, limit.refusal?.number("limit"))
        assertEquals(2500, limit.retryAfter?.inWholeMilliseconds)
        assertEquals(30, appError(429, null, "30").retryAfter?.inWholeSeconds)

        assertEquals(PlanReason.Storage, error(403, "forbidden", message = "Storage quota reached for your plan").planReason)
        assertEquals(PlanReason.MonthlyUploads, error(403, "forbidden", message = "Monthly upload quota reached").planReason)
        assertEquals(PlanReason.Stories, error(403, "forbidden", message = "Multiple stories require Plus").planReason)
        assertEquals(PlanReason.Creator, error(403, "forbidden", message = "An active Creator plan is required").planReason)
        assertEquals(PlanReason.Plus, error(403, "forbidden", message = "ONVO Plus required").planReason)
        assertEquals(PlanReason.Voice, error(403, "voice_plus_required").planReason)
        assertEquals("invalid_guest_name", error(400, "invalid_guest_name").refusal?.code)

        // A proxy in between answers with a page of its own.
        assertIs<AppError.Network.ServerError>(appError(502, "<html>Bad gateway</html>"))
        assertEquals("not_found", appError(404, "").refusal?.code)
    }

    @Test
    fun guestsAskForOneToken() = runTest {
        val guest = TestServer.token("anon")
        val server =
            server { request ->
                if (request.url.encodedPath == "/v3/auth/token") json("""{"data":{"token":"$guest","vuse":"g"}}""") else json(one)
            }
        List(5) { async { server.api.get("questions", auth = Auth.AnonOrUser) { it } } }.awaitAll()
        assertEquals(1, server.paths.count { it == "/v3/auth/token" })
        assertEquals(List(5) { guest }, server.requests.filter { it.url.encodedPath == "/v3/questions" }.map { it.bearer })
        server.requests.clear()
        server.api.get("feed") { it }
        server.api.get("feed", auth = Auth.None) { it }
        assertEquals(listOf<String?>(null, null), server.requests.map { it.bearer }, "guests read without a token")
        server.signIn()
        server.api.get("questions", auth = Auth.AnonOrUser) { it }
        server.api.get("feed", auth = Auth.None) { it }
        assertEquals(listOf(TestServer.token("7", mark = "a"), null), server.requests.takeLast(2).map { it.bearer })
    }

    @Test
    fun aServerWithoutGuestTokensIsNotAskedAgainAtOnce() = runTest {
        val server = server { if (it.url.encodedPath == "/v3/auth/token") json("", 503) else json(one) }
        repeat(3) { server.api.get("a", auth = Auth.AnonOrUser) { it }.value() }
        assertEquals(1, server.paths.count { it == "/v3/auth/token" })
    }
}
