package me.onvo.play.network

import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import me.onvo.play.bundles.assertPlayError
import me.onvo.play.bundles.eventually
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.SocketEffect
import okhttp3.OkHttpClient

class OkHttpTransportTests {
    private val server = MockWebServer().apply { start() }
    private val transport = OkHttpTransport()

    @AfterTest
    fun stop() = server.close()

    private fun url(path: String = "/v3/play/test/rooms") = server.url(path).toString()

    private fun answer() = MockResponse.Builder()

    @Test
    fun sendsAndReadsEverything() = runBlocking {
        server.enqueue(
            answer()
                .code(429)
                .addHeader("Set-Cookie", "a=1; Path=/")
                .addHeader("Set-Cookie", "onvo_play_guest=b")
                .body("{\"é\":1}")
                .build(),
        )
        val headers = mapOf("Authorization" to "Bearer grant", "Content-Type" to "application/json")
        val response = transport.send(HTTPRequest(url(), "PUT", headers, "{\"value\":\"é\"}"))
        assertEquals(listOf(429, "{\"é\":1}", "a=1; Path=/, onvo_play_guest=b"), listOf(response.status, response.body, response.setCookie))
        val request = server.takeRequest()
        assertEquals("PUT", request.method)
        assertEquals("{\"value\":\"é\"}", request.body?.utf8())
        assertEquals("Bearer grant", request.headers["Authorization"])
        assertEquals(listOf("application/json"), request.headers.values("Content-Type"))
    }

    /** The grant belongs to one server, and a cookie of one player must not reach the next. */
    @Test
    fun followsNothingAndRemembersNothing() = runBlocking {
        server.enqueue(
            answer()
                .code(302)
                .addHeader("Location", url("/elsewhere"))
                .addHeader("Set-Cookie", "a=1")
                .build(),
        )
        server.enqueue(answer().body("{}").build())
        assertEquals(302, transport.send(HTTPRequest(url(), "GET", mapOf("Authorization" to "Bearer grant"))).status)
        assertNull(transport.send(HTTPRequest(url(), "GET")).setCookie)
        assertEquals(2, server.requestCount)
        server.takeRequest()
        assertNull(server.takeRequest().headers["Cookie"])
    }

    @Test
    fun anEndlessAnswerIsRefused() = runBlocking {
        server.enqueue(answer().body("a".repeat((4 shl 20) + 1)).build())
        assertPlayError("service_unavailable") { transport.send(HTTPRequest(url(), "GET")) }
        Unit
    }

    @Test
    fun namesWhatWentWrong() = runBlocking {
        server.enqueue(answer().body("a".repeat(100_000)).onResponseBody(SocketEffect.CloseSocket()).build())
        assertPlayError("offline") { transport.send(HTTPRequest(url(), "GET")) }

        server.enqueue(answer().onResponseStart(SocketEffect.Stall).build())
        val impatient = OkHttpTransport(OkHttpClient.Builder().readTimeout(100, TimeUnit.MILLISECONDS).build())
        assertPlayError("timeout") { impatient.send(HTTPRequest(url(), "GET")) }

        val gone = url()
        server.close()
        assertPlayError("offline") { transport.send(HTTPRequest(gone, "GET")) }
        assertPlayError("offline") { transport.send(HTTPRequest("https://nowhere.invalid/", "GET")) }
        assertPlayError("invalid_endpoint") { transport.send(HTTPRequest("https://a..b/", "GET")) }
        Unit
    }

    @Test
    fun cancellingEndsTheCallAtOnce() = runBlocking {
        server.enqueue(answer().onResponseStart(SocketEffect.Stall).build())
        val call = async { transport.send(HTTPRequest(url(), "GET")) }
        eventually("the request") { server.requestCount == 1 }
        val time =
            measureTime {
                call.cancel()
                assertFailsWith<CancellationException> { call.await() }
                call.join()
            }
        assertTrue(time < 2.seconds, "$time")
    }
}
