package me.onvo.play.network

import java.io.EOFException
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ProtocolException
import java.net.SocketException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLPeerUnverifiedException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.onvo.play.contract.PlayError
import okhttp3.Call
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.internal.http2.StreamResetException

/** Requests to the play service over OkHttp. */
class OkHttpTransport(
    client: OkHttpClient = PlayHTTP.client,
) : PlayTransport {
    private val client = client.newBuilder().callTimeout(DEADLINE_SECONDS, TimeUnit.SECONDS).build()

    override suspend fun send(request: HTTPRequest): HTTPResponse {
        val body = request.body?.encodeToByteArray()?.toRequestBody()
        val outgoing = Request.Builder().url(address(request.url) ?: throw PlayError("invalid_endpoint")).method(request.method, body)
        for ((name, value) in request.headers) outgoing.header(name, value)
        return client.newCall(outgoing.build()).perform { response ->
            val source = response.body.source()
            // Far above any answer of the play service.
            if (source.request(MAX_RESPONSE_BYTES + 1)) throw PlayError.serviceUnavailable
            HTTPResponse(
                status = response.code,
                body = source.readUtf8(),
                setCookie = response.headers("Set-Cookie").joinToString(", ").ifEmpty { null },
            )
        }
    }

    private companion object {
        const val DEADLINE_SECONDS = 8L
        const val MAX_RESPONSE_BYTES = 4L shl 20
    }
}

/** Null for the few addresses that look fine and still have no meaning, such as `https://a..b`. */
internal fun address(url: String): HttpUrl? = url.toHttpUrlOrNull()

/** The connections of the game engine, shared by all of its parts. */
object PlayHTTP {
    /**
     * Nothing is remembered between requests: no cookies, no cache, no credentials. [GuestPass]
     * keeps the only cookie the service needs. A redirect is an answer, so a credential never
     * follows one.
     */
    val client: OkHttpClient by lazy {
        OkHttpClient
            .Builder()
            .cookieJar(CookieJar.NO_COOKIES)
            .cache(null)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }
}

/**
 * Runs a call on a background thread. Cancelling the coroutine ends the connection at once, and
 * this only returns after `read` has stopped, so nobody writes to a file that was given up.
 */
internal suspend fun <Value> Call.perform(read: (Response) -> Value): Value = withContext(Dispatchers.IO) {
    coroutineScope {
        val watcher =
            // It has to stand ready before the call begins to block this thread.
            launch(start = CoroutineStart.UNDISPATCHED) {
                try {
                    awaitCancellation()
                } finally {
                    this@perform.cancel()
                }
            }
        try {
            execute().use(read)
        } catch (error: IOException) {
            ensureActive()
            throw playError(error)
        } finally {
            watcher.cancel()
        }
    }
}

/** A failure without an answer. Mostly it is the connection, not the server. */
private fun playError(error: IOException): PlayError = when (error) {
    // A deadline of the whole call, or silence on the connection.
    is InterruptedIOException -> PlayError.timeout
    // Another certificate than expected, for example from the sign-in page of a Wi-Fi.
    is SSLHandshakeException, is SSLPeerUnverifiedException -> PlayError.serviceUnavailable
    is SocketException, is UnknownHostException, is EOFException, is ProtocolException, is StreamResetException,
    is SSLException,
    -> PlayError.offline
    else -> if (error.message.orEmpty().startsWith("unexpected end of stream")) PlayError.offline else PlayError.serviceUnavailable
}
