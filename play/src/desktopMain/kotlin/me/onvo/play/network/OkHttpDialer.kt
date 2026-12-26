package me.onvo.play.network

import java.net.InetAddress
import java.net.Socket
import java.util.concurrent.TimeUnit
import javax.net.SocketFactory
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import okhttp3.ConnectionPool
import okhttp3.CookieJar
import okhttp3.OkHttpClient
import okhttp3.Protocol

/** Opens room sockets. Shares the settings of [client] that have to do with the network and with trust. */
class OkHttpDialer(
    client: OkHttpClient = OkHttpClient(),
    /** After this long without a sign of life the socket asks for one. The service sends one every ten seconds. */
    private val quietLimit: Duration = 15.seconds,
    /** How long it then waits for any answer. */
    private val answerLimit: Duration = 10.seconds,
    /** For connecting, and then again for the answer to the upgrade. */
    openLimit: Duration = 10.seconds,
) : PlaySocketDialer {
    private val client =
        client
            .newBuilder()
            .protocols(listOf(Protocol.HTTP_1_1))
            // Never a connection from the pool: it may belong to a network that is gone.
            .connectionPool(ConnectionPool(0, 1, TimeUnit.SECONDS))
            .socketFactory(PromptSocketFactory(client.socketFactory))
            .followRedirects(false)
            .followSslRedirects(false)
            .cookieJar(CookieJar.NO_COOKIES)
            .cache(null)
            .callTimeout(0, TimeUnit.SECONDS)
            .connectTimeout(openLimit.inWholeMilliseconds, TimeUnit.MILLISECONDS)
            .readTimeout(openLimit.inWholeMilliseconds, TimeUnit.MILLISECONDS)
            .build()

    override fun dial(
        url: String,
        subprotocol: String?,
    ): PlaySocket = OkHttpSocket(client, url, subprotocol, quietLimit, answerLimit).also { it.start() }
}

/** Sends every write at once. Otherwise a small packet waits for the answer to the one before. */
private class PromptSocketFactory(
    private val base: SocketFactory,
) : SocketFactory() {
    override fun createSocket(): Socket = prompt(base.createSocket())

    override fun createSocket(
        host: String,
        port: Int,
    ): Socket = prompt(base.createSocket(host, port))

    override fun createSocket(
        host: String,
        port: Int,
        localHost: InetAddress,
        localPort: Int,
    ): Socket = prompt(base.createSocket(host, port, localHost, localPort))

    override fun createSocket(
        host: InetAddress,
        port: Int,
    ): Socket = prompt(base.createSocket(host, port))

    override fun createSocket(
        address: InetAddress,
        port: Int,
        localAddress: InetAddress,
        localPort: Int,
    ): Socket = prompt(base.createSocket(address, port, localAddress, localPort))

    private fun prompt(socket: Socket): Socket = socket.apply { tcpNoDelay = true }
}
