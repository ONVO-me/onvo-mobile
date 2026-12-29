package me.onvo.platform.http

import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.HttpClientEngineFactory
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.engine.okhttp.OkHttpConfig
import java.util.concurrent.TimeUnit
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient

/**
 * Single shared OkHttp connection pool & dispatcher reused across Ktor (API, refresh, MindWire SSE,
 * WebSockets) and Coil image loading on Android. Each consumer derives its own client via
 * [OkHttpClient.newBuilder] so per-request/per-feature timeouts never conflict while HTTP/2
 * connections, TLS sessions, and worker threads are pooled.
 */
object SharedAndroidOkHttp {
    private val connectionPool = ConnectionPool(16, 5, TimeUnit.MINUTES)
    private val dispatcher =
        Dispatcher().apply {
            maxRequests = 64
            maxRequestsPerHost = 12
        }

    val client: OkHttpClient by lazy {
        OkHttpClient
            .Builder()
            .connectionPool(connectionPool)
            .dispatcher(dispatcher)
            .retryOnConnectionFailure(true)
            .build()
    }

    /** Derived Coil client sharing [connectionPool] and [dispatcher] with image-appropriate timeouts. */
    val coilClient: OkHttpClient by lazy {
        client
            .newBuilder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    }
}

private object SharedOkHttpEngineFactory : HttpClientEngineFactory<OkHttpConfig> {
    override fun create(block: OkHttpConfig.() -> Unit): HttpClientEngine = OkHttp.create {
        preconfigured = SharedAndroidOkHttp.client
        block()
    }
}

actual fun providePlatformHttpEngineFactory(): HttpClientEngineFactory<*> = SharedOkHttpEngineFactory
