package me.onvo.data.games

import com.russhwolf.settings.MapSettings
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.io.files.Path
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import me.onvo.core.result.AppResult
import me.onvo.data.api.Api
import me.onvo.data.api.ApiJson
import me.onvo.data.api.JsonRow
import me.onvo.data.api.ResponseCache
import me.onvo.data.rooms.InvitesRepositoryImpl
import me.onvo.data.rooms.RoomsRepositoryImpl
import me.onvo.data.settings.KvStore
import me.onvo.domain.games.Game
import me.onvo.domain.people.Author
import me.onvo.domain.session.SessionState

/** One request that reached the server. [route] has no version, and its query is in [query]. */
class Call(
    request: HttpRequestData,
    val at: Long,
) {
    val route = request.method.value + " " + request.url.encodedPath.removePrefix("/v3/")
    val query: Map<String, String> =
        request.url.parameters
            .entries()
            .associate { it.key to it.value.first() }
    val body: JsonObject? = (request.body as? TextContent)?.text?.let { ApiJson.parseToJsonElement(it).jsonObject }
    val authorization: String? = request.headers[HttpHeaders.Authorization]
}

class Reply(
    val body: String,
    val status: Int = 200,
    val takes: Long = 20,
    val type: String = "application/json",
    val retryAfter: Int? = null,
)

class LostAnswer : IOException("lost")

fun data(
    json: String,
    takes: Long = 20,
) = Reply("""{"data":$json}""", takes = takes)

fun refusal(
    status: Int,
    code: String = "refused",
    message: String = "",
    retryAfter: Int? = null,
) = Reply("""{"error":{"code":"$code","message":"$message"}}""", status, retryAfter = retryAfter)

fun fixture(path: String) = Reply(checkNotNull(Call::class.java.getResource("/fixtures/$path.json")) { path }.readText())

/** The API in virtual time. A route without an answer says "not found". */
@OptIn(ExperimentalCoroutinesApi::class)
class FakeServer(
    private val test: TestScope,
) {
    val calls = mutableListOf<Call>()
    private val routes = HashMap<String, (Call) -> Reply>()

    fun on(
        route: String,
        reply: (Call) -> Reply,
    ) {
        routes[route] = reply
    }

    fun count(route: String) = calls.count { it.route == route }

    val http =
        HttpClient(MockEngine) {
            expectSuccess = false
            engine {
                dispatcher = StandardTestDispatcher(test.testScheduler)
                addHandler { request ->
                    val call = Call(request, test.currentTime)
                    calls += call
                    val reply = routes[call.route]?.invoke(call) ?: refusal(404, "not_found")
                    delay(reply.takes)
                    val headers =
                        listOfNotNull(
                            HttpHeaders.ContentType to listOf(reply.type),
                            reply.retryAfter?.let { HttpHeaders.RetryAfter to listOf(it.toString()) },
                        )
                    respond(reply.body, HttpStatusCode.fromValue(reply.status), headersOf(*headers.toTypedArray()))
                }
            }
            defaultRequest {
                url("https://api.test/v3/")
                contentType(ContentType.Application.Json)
            }
        }
}

/** Everything about games on top of a [FakeServer], as the app puts it together. */
@OptIn(ExperimentalCoroutinesApi::class)
class GamesWorld(
    private val test: TestScope,
    folder: Path? = null,
    val settings: KvStore = KvStore(MapSettings()),
    member: String? = "7",
) {
    val server = FakeServer(test)
    val session = MutableStateFlow(state(member))
    val me = MutableStateFlow(member)
    private val scope: CoroutineScope = test.backgroundScope
    private val clock = { test.currentTime }
    val wallClock = { START + test.currentTime.milliseconds }
    private val io = StandardTestDispatcher(test.testScheduler)
    val api = Api(server.http, ResponseCache(folder, io, account = { me.value }))
    val book = GameBook(clock)
    val lists = GameLists(api, book, scope)
    val games = GamesRepositoryImpl(api, book, lists, scope, me, GameReleases(server.http) { 0.0 }::of)
    val library = LibraryRepositoryImpl(api, book, lists, scope)
    val ratings = RatingsRepositoryImpl(api, book, scope, me)
    val comments = GameCommentsRepositoryImpl(api, book, scope) { me.value?.let { Author(it, "sam", "Sam") } }
    val rooms = RoomsRepositoryImpl(api, server.http, book, games, settings, session, scope, wallClock)
    val invites = InvitesRepositoryImpl(api, settings, session, scope, clock = clock, wallClock = wallClock)
    val all = GamesSession(scope, me, book, lists, games, ratings, comments, library, rooms, invites)

    fun signIn(id: String?) {
        me.value = id
        session.value = state(id)
    }

    /** Puts a game into the app the way a list does. */
    fun show(game: Game): Game = book.take(game, book.now())

    companion object {
        val START = Instant.parse("2026-12-25T10:00:00Z")

        fun state(member: String?): SessionState =
            if (member == null) SessionState.Guest else SessionState.Member(Author(member, "sam", "Sam"))
    }
}

/** The row of a game with only what every server sends, and [more] fields. */
fun row(
    id: String,
    more: String = "",
) = """{"game":"$id","version":1,"sha256":"aa","title":"$id","description":"","category":"party","online":true,"capacity":8,""" +
    """"guests":true,"creator":"studio","creator_profile":{"id":"53"}${if (more.isEmpty()) "" else ",$more"}}"""

fun rows(
    vararg rows: String,
    hasMore: Boolean = false,
) = data("""{"items":[${rows.joinToString(",")}],"has_more":$hasMore}""")

fun <T> AppResult<T, *>.ok(): T = when (this) {
    is AppResult.Success -> value
    is AppResult.Failure -> error("Failed: $error")
}

/** The game of a [row]. */
fun game(
    id: String,
    more: String = "",
): Game = JsonRow(ApiJson.parseToJsonElement(row(id, more)).jsonObject).game()
