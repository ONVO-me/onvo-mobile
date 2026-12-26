package me.onvo.data.games

import io.ktor.client.HttpClient
import io.ktor.client.plugins.timeout
import io.ktor.client.request.accept
import io.ktor.client.request.prepareRequest
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.utils.io.readUTF8Line
import kotlin.random.Random
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.serialization.json.JsonObject
import me.onvo.core.error.Refusal
import me.onvo.data.api.ApiJson
import me.onvo.data.api.ApiRequest
import me.onvo.data.api.Auth
import me.onvo.data.api.JsonRow
import me.onvo.data.api.describe
import me.onvo.domain.games.ReleaseNotice

/** Tells an open game that its creator released a new version. */
class GameReleases(
    private val http: HttpClient,
    private val chance: () -> Double = { Random.nextDouble() },
) {
    /**
     * Ends only with its collector. The first notice is the version that is live now: compare it
     * with the one on screen.
     */
    fun of(game: String): Flow<ReleaseNotice> = channelFlow {
        while (true) {
            // Also when the game is not live: it may be again.
            val asked = listen(game) { trySend(it) }
            // Nobody is in a hurry here, and a popular game has many open pages.
            delay(maxOf(PAUSE * (1 + chance()), asked ?: Duration.ZERO))
        }
    }.conflate().distinctUntilChanged()

    /** Returns when the connection is over, with the pause that the server asked for. */
    private suspend fun listen(
        game: String,
        onNotice: (ReleaseNotice) -> Unit,
    ): Duration? = try {
        http
            .prepareRequest {
                describe(ApiRequest.get("games/$game/updates", auth = Auth.None))
                accept(ContentType.Text.EventStream)
                timeout {
                    requestTimeoutMillis = Long.MAX_VALUE
                    connectTimeoutMillis = 10_000
                    // A sign of life comes every 25 seconds.
                    socketTimeoutMillis = 65_000
                }
            }.execute { response ->
                val isStream = response.contentType()?.match(ContentType.Text.EventStream) == true
                if (response.status == HttpStatusCode.OK && isStream) {
                    val body = response.bodyAsChannel()
                    while (true) {
                        // An event of this route is one short line.
                        val line = body.readUTF8Line(LONGEST_LINE) ?: break
                        if (line.startsWith("data:")) notice(line.removePrefix("data:"))?.let(onNotice)
                    }
                }
                Refusal.retryAfter(response.headers[HttpHeaders.RetryAfter], emptyMap())
            }
    } catch (cancelled: CancellationException) {
        currentCoroutineContext().ensureActive()
        // The account changed. This page is still open.
        null
    } catch (_: Exception) {
        null
    }

    private fun notice(text: String): ReleaseNotice? = try {
        (ApiJson.parseToJsonElement(text) as? JsonObject)?.let { JsonRow(it).releaseNotice() }
    } catch (_: IllegalArgumentException) {
        null
    }

    private companion object {
        val PAUSE = 30.seconds
        const val LONGEST_LINE = 1024
    }
}
