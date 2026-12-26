package me.onvo.play.network

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

data class HTTPRequest(
    val url: String,
    val method: String,
    val headers: Map<String, String> = emptyMap(),
    val body: String? = null,
) {
    /** The headers carry grants, so only their names are shown. */
    override fun toString() = "$method $url ${headers.keys}"
}

class HTTPResponse(
    val status: Int,
    val body: String,
    /** Several cookies are joined with commas. */
    val setCookie: String? = null,
)

/**
 * Requests to the play service. An answer of any status is a response. A `PlayError` such as
 * `offline` or `timeout` means that nothing is known about the outcome.
 */
fun interface PlayTransport {
    suspend fun send(request: HTTPRequest): HTTPResponse
}

/** What the play service client needs from the outside world. */
class PlayEnvironment(
    val transport: PlayTransport,
    val dialer: PlaySocketDialer,
    val time: PlayTime = SystemTime,
    /** Where rooms work. Each of them takes one lane of it. */
    val dispatcher: CoroutineDispatcher = Dispatchers.Default,
) {
    companion object
}
