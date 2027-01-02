@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package me.onvo.feature.player

import kotlin.concurrent.Volatile
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.domain.games.Game
import me.onvo.domain.games.GamePackage
import me.onvo.feature.player.host.GameDocument
import me.onvo.feature.player.host.GameHost
import me.onvo.feature.player.host.GameHostFactory
import me.onvo.feature.player.host.IosGameDocument
import me.onvo.feature.player.host.IosWebGameHost
import me.onvo.feature.player.service.PlaySystem
import me.onvo.feature.player.service.QuietPlaySystem
import me.onvo.feature.player.session.AppState
import me.onvo.feature.player.session.IosBundleStore
import me.onvo.feature.player.session.PlayAccount
import me.onvo.feature.player.session.PlayCatalog
import me.onvo.feature.player.session.PlayEngine
import me.onvo.feature.player.session.PlayFailure
import me.onvo.feature.player.session.PlayFailureException
import me.onvo.feature.player.session.PlayLaunch
import me.onvo.feature.player.session.PlayLauncher
import me.onvo.feature.player.session.PlayParts
import me.onvo.feature.player.session.PlayPreferences
import me.onvo.feature.player.session.toPlayGame
import me.onvo.feature.player.voice.IosLiveKitVoiceTransport
import me.onvo.play.bundles.GameArchive
import me.onvo.play.contract.DocumentMeta
import me.onvo.play.contract.DocumentStore
import me.onvo.play.contract.PlayError
import me.onvo.play.contract.PlayGame
import me.onvo.play.contract.PlayService
import me.onvo.play.contract.SoloSaveStore
import me.onvo.play.contract.StoredDocument
import me.onvo.play.json.RawJSON
import me.onvo.play.network.HTTPRequest
import me.onvo.play.network.HTTPResponse
import me.onvo.play.network.PlayClient
import me.onvo.play.network.PlayEnvironment
import me.onvo.play.network.PlaySocket
import me.onvo.play.network.PlaySocketDialer
import me.onvo.play.network.PlayTransport
import me.onvo.play.network.SocketEvent
import me.onvo.play.session.GameSession
import org.koin.core.module.Module
import org.koin.dsl.module
import platform.CoreCrypto.CC_SHA256
import platform.CoreCrypto.CC_SHA256_DIGEST_LENGTH
import platform.Foundation.NSData
import platform.Foundation.NSDate
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSISO8601DateFormatter
import platform.Foundation.NSLock
import platform.Foundation.NSMutableURLRequest
import platform.Foundation.NSString
import platform.Foundation.NSURL
import platform.Foundation.NSURLRequestReloadIgnoringLocalCacheData
import platform.Foundation.NSURLSession
import platform.Foundation.NSURLSessionConfiguration
import platform.Foundation.NSURLSessionWebSocketCloseCodeNormalClosure
import platform.Foundation.NSURLSessionWebSocketMessage
import platform.Foundation.NSURLSessionWebSocketMessageTypeData
import platform.Foundation.NSURLSessionWebSocketMessageTypeString
import platform.Foundation.NSURLSessionWebSocketTask
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUserDefaults
import platform.Foundation.create
import platform.Foundation.dataTaskWithRequest
import platform.Foundation.dataUsingEncoding
import platform.Foundation.dataWithContentsOfURL
import platform.Foundation.setHTTPBody
import platform.Foundation.setHTTPMethod
import platform.Foundation.setValue
import platform.posix.memcpy

internal actual val playerSystemModule: Module =
    module {
        single<PlaySystem> { QuietPlaySystem().apply { appState.value = AppState.Active } }
        single { IosBundleStore() }
        single {
            val services = IosPlayServices(addresses = get(), account = get())
            PlayParts(
                launcher = IosPlayLauncher(store = get(), catalog = get(), addresses = get(), service = services::service),
                hosts =
                    object : GameHostFactory {
                        override fun create(session: GameSession): GameHost = IosWebGameHost(session)
                    },
                account = get(),
                catalog = get(),
                system = get(),
                haptics = get(),
                preferences = IosPlayPreferences(),
                activity = getOrNull(),
                links = getOrNull(),
                transport = { IosLiveKitVoiceTransport() },
            )
        }
    }

private class IosPlayPreferences : PlayPreferences {
    private val defaults = NSUserDefaults.standardUserDefaults

    override fun get(key: String): String? = defaults.stringForKey("onvo.play.$key")

    override fun set(
        key: String,
        value: String?,
    ) {
        if (value == null) {
            defaults.removeObjectForKey("onvo.play.$key")
        } else {
            defaults.setObject(value, forKey = "onvo.play.$key")
        }
    }
}

private class IosPlayLauncher(
    private val store: IosBundleStore,
    private val catalog: PlayCatalog,
    private val addresses: PlayAddresses,
    private val service: (PlayGame, String?) -> PlayService,
) : PlayLauncher {
    override suspend fun launch(
        gameId: String,
        previewVersion: Int?,
        card: Game?,
        needsCurrent: Boolean,
        isSignedIn: Boolean,
        onResolved: suspend (Game) -> Unit,
        progress: (Double) -> Unit,
    ): PlayLaunch {
        val isPreview = previewVersion != null
        val (resolved, isOffline) =
            when {
                previewVersion != null -> {
                    when (val r = catalog.preview(gameId, previewVersion)) {
                        is AppResult.Success -> r.value to false
                        is AppResult.Failure -> throw PlayFailureException(PlayFailure.of(r.error))
                    }
                }
                card != null && !needsCurrent && store.contains(card.sha256.lowercase()) -> card to false
                else -> {
                    when (val r = catalog.card(gameId, fresh = needsCurrent)) {
                        is AppResult.Success -> r.value to false
                        is AppResult.Failure -> {
                            val cachedCard = card?.takeIf { store.contains(it.sha256.lowercase()) }
                            if (cachedCard != null) cachedCard to true else throw PlayFailureException(PlayFailure.of(r.error))
                        }
                    }
                }
            }
        if (!isSignedIn && (isPreview || !resolved.allowsGuests)) throw PlayFailureException(PlayFailure.SignIn)
        onResolved(resolved)
        progress(0.2)
        val doc = loadDocument(resolved, isPreview = isPreview, progress = progress)
        progress(1.0)
        return PlayLaunch(game = resolved, document = doc, isOffline = isOffline)
    }

    override suspend fun document(
        game: Game,
        isPreview: Boolean,
    ): GameDocument = loadDocument(game, isPreview = isPreview) {}

    override fun engine(
        game: Game,
        isPreview: Boolean,
        sessionID: String?,
        accountID: String?,
    ): PlayEngine {
        val playGame = game.toPlayGame(isPreview = isPreview)
        val deviceDocs = MemoryDocumentStore()
        val solo = MemorySoloSaveStore()
        val playService = service(playGame, sessionID)
        val session = GameSession(playGame, playService, deviceDocs, solo)
        return PlayEngine(game = playGame, session = session, service = playService)
    }

    override suspend fun prefetch(game: Game) {
        try {
            loadDocument(game, isPreview = false) {}
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            // Prefetch is strictly best-effort.
        }
    }

    override suspend fun size(game: Game): Long? = store.size(game)

    override suspend fun remove(game: Game): Boolean = store.remove(game)

    private suspend fun loadDocument(
        game: Game,
        isPreview: Boolean,
        progress: (Double) -> Unit,
    ): IosGameDocument {
        val digest = game.sha256.trim().lowercase().takeIf(IosBundleStore::isDigest)
        if (digest != null) {
            store.storedDocument(digest, game.title)?.let { return it }
        }
        val playGame = game.toPlayGame(isPreview = isPreview)
        // Private / preview builds arrive from `catalog.files(...)` (either Archive or Bundle).
        if (playGame.isPreview) {
            return when (val answer = catalog.files(game.id, game.version.takeIf { isPreview })) {
                is AppResult.Failure -> {
                    val needsSignIn = answer.error is AppError.Auth || answer.error.refusal?.status == 401
                    throw PlayFailureException(if (needsSignIn) PlayFailure.SignIn else PlayFailure.of(answer.error))
                }
                is AppResult.Success -> {
                    val pkg = answer.value
                    if (pkg.game != game.id || pkg.version != game.version || pkg.sha256 != game.sha256) {
                        throw PlayFailureException(PlayFailure.Service)
                    }
                    when (val delivery = pkg.delivery) {
                        is GamePackage.Delivery.Archive -> {
                            val archive =
                                GameArchive(
                                    url = delivery.url,
                                    fileID = delivery.fileId,
                                    size = delivery.size,
                                    sha256 = delivery.sha256,
                                    key = delivery.key,
                                    files = delivery.files.map { GameArchive.File(it.path, it.bytes) },
                                )
                            val targetDigest = digest ?: IosBundleStore.sha256Hex(archive.toString().encodeToByteArray())
                            store.installArchive(archive, targetDigest, game.title, progress)
                        }
                        is GamePackage.Delivery.Bundle -> {
                            store.storeBundle(delivery.text.encodeToByteArray(), digest, game.title)
                        }
                    }
                }
            }
        }
        // Published games: try archive manifest on CDN/web first (matching `BundleStore` + `GameDownload`),
        // then fall back to `pageUrl` bundle (which may itself be HTML, JS, or `.zip`), verified & cached on disk.
        if (digest != null) {
            val webOrigin = addresses.web.trimEnd('/')
            val candidates =
                listOfNotNull(
                    game.pageUrl?.substringBeforeLast('/')?.let { "$it/archive.json" },
                    "$webOrigin/games/${game.id}/${game.version}/archive.json",
                ).distinct()
            for (manifestUrl in candidates) {
                val manifestData = withContext(Dispatchers.IO) { IosBundleStore.fetchHttpsBytes(manifestUrl, maxBytes = 1L shl 20) }
                if (manifestData != null && IosBundleStore.sha256Hex(manifestData) == digest) {
                    val archive = store.tryParseArchive(manifestData)
                    if (archive != null) {
                        return store.installArchive(archive, digest, game.title, progress)
                    }
                }
            }
        }
        val pageUrl = game.pageUrl?.takeIf(String::isNotBlank)
        if (pageUrl != null) {
            val data = withContext(Dispatchers.IO) { IosBundleStore.fetchHttpsBytes(pageUrl) }
            if (data != null && data.isNotEmpty()) {
                return store.storeBundle(data, digest, game.title)
            }
        }
        throw PlayFailureException(PlayFailure.Service)
    }
}

private fun NSData.toByteArray(): ByteArray {
    val len = length.toInt()
    if (len <= 0) return ByteArray(0)
    val out = ByteArray(len)
    out.usePinned { pinned -> memcpy(pinned.addressOf(0), bytes, length) }
    return out
}

private fun sha256Hex(bytes: ByteArray): String {
    val digest = ByteArray(CC_SHA256_DIGEST_LENGTH)
    bytes.usePinned { inPinned ->
        digest.usePinned { outPinned ->
            CC_SHA256(
                if (bytes.isEmpty()) null else inPinned.addressOf(0),
                bytes.size.toUInt(),
                outPinned.addressOf(0).reinterpret(),
            )
        }
    }
    return buildString(digest.size * 2) {
        for (b in digest) {
            val v = b.toInt() and 0xFF
            append("0123456789abcdef"[v ushr 4])
            append("0123456789abcdef"[v and 0x0F])
        }
    }
}

private class MemorySoloSaveStore : SoloSaveStore {
    private var saved: RawJSON? = null

    override suspend fun load(): RawJSON? = saved

    override suspend fun store(save: RawJSON) {
        saved = save
    }

    override suspend fun clear() {
        saved = null
    }
}

private class MemoryDocumentStore : DocumentStore {
    private val map = linkedMapOf<String, StoredDocument>()
    private var revCounter = 0

    override suspend fun list(): List<DocumentMeta> = map.values.map { it.meta }

    override suspend fun get(key: String): StoredDocument? = map[key]

    override suspend fun set(
        key: String,
        value: RawJSON,
        revision: String?,
    ): DocumentMeta {
        val current = map[key]
        if (current != null && current.meta.revision != revision) {
            throw PlayError("conflict")
        }
        revCounter += 1
        val meta =
            DocumentMeta(
                key = key,
                revision = revCounter.toString(),
                bytes = value.toString().encodeToByteArray().size,
                updatedAt = NSISO8601DateFormatter().stringFromDate(NSDate()),
            )
        map[key] = StoredDocument(meta, value)
        return meta
    }

    override suspend fun delete(
        key: String,
        revision: String,
    ) {
        val current = map[key] ?: return
        if (current.meta.revision != revision) throw PlayError("conflict")
        map.remove(key)
    }
}

private class IosPlayServices(
    private val addresses: PlayAddresses,
    private val account: PlayAccount,
) {
    private val httpSession: NSURLSession by lazy {
        val config =
            NSURLSessionConfiguration.ephemeralSessionConfiguration().apply {
                HTTPShouldSetCookies = false
                URLCache = null
                timeoutIntervalForRequest = 8.0
                timeoutIntervalForResource = 8.0
            }
        NSURLSession.sessionWithConfiguration(config)
    }

    /** Long-lived WebSocket session: `timeoutIntervalForResource = 0.0` so room sockets never expire after 8s. */
    private val socketSession: NSURLSession by lazy {
        val config =
            NSURLSessionConfiguration.ephemeralSessionConfiguration().apply {
                HTTPShouldSetCookies = false
                URLCache = null
                timeoutIntervalForRequest = 60.0
                timeoutIntervalForResource = 0.0
            }
        NSURLSession.sessionWithConfiguration(config)
    }

    private val environment by lazy {
        PlayEnvironment(
            transport = IosPlayTransport(httpSession),
            dialer = IosPlaySocketDialer(socketSession),
        )
    }

    fun service(
        game: PlayGame,
        sessionID: String?,
    ): PlayService = PlayClient(game, addresses.api, sessionID, account, environment)
}

private class IosPlayTransport(
    private val session: NSURLSession,
) : PlayTransport {
    override suspend fun send(request: HTTPRequest): HTTPResponse =
        suspendCancellableCoroutine { cont ->
            val url =
                NSURL.URLWithString(request.url)
                    ?: run {
                        cont.resumeWithException(PlayError("invalid_endpoint"))
                        return@suspendCancellableCoroutine
                    }
            val req =
                NSMutableURLRequest.requestWithURL(
                    URL = url,
                    cachePolicy = NSURLRequestReloadIgnoringLocalCacheData,
                    timeoutInterval = 8.0,
                ).apply {
                    setHTTPMethod(request.method)
                    request.headers.forEach { (k, v) -> setValue(v, forHTTPHeaderField = k) }
                    request.body?.let { bodyText ->
                        val bodyData = NSString.create(string = bodyText).dataUsingEncoding(NSUTF8StringEncoding)
                        setHTTPBody(bodyData)
                    }
                }
            val task =
                session.dataTaskWithRequest(req) { data, response, error ->
                    if (!cont.isActive) return@dataTaskWithRequest
                    if (error != null) {
                        val code = error.code
                        val mapped = if (code == -1001L) PlayError.timeout else PlayError.offline
                        cont.resumeWithException(mapped)
                        return@dataTaskWithRequest
                    }
                    val http = response as? NSHTTPURLResponse
                    if (http == null) {
                        cont.resumeWithException(PlayError.serviceUnavailable)
                        return@dataTaskWithRequest
                    }
                    val bytes = data?.toByteArray() ?: ByteArray(0)
                    val setCookie =
                        http.allHeaderFields.entries
                            .firstOrNull { (it.key as? String)?.equals("Set-Cookie", ignoreCase = true) == true }
                            ?.value as? String
                    cont.resume(
                        HTTPResponse(
                            status = http.statusCode.toInt(),
                            body = bytes.decodeToString(),
                            setCookie = setCookie?.takeIf(String::isNotEmpty),
                        ),
                    )
                }
            cont.invokeOnCancellation { task.cancel() }
            task.resume()
        }
}

private class IosPlaySocketDialer(
    private val session: NSURLSession,
) : PlaySocketDialer {
    override fun dial(
        url: String,
        subprotocol: String?,
    ): PlaySocket {
        val nsUrl = NSURL.URLWithString(url) ?: return ClosedPlaySocket()
        val req =
            NSMutableURLRequest.requestWithURL(nsUrl).apply {
                if (!subprotocol.isNullOrBlank()) {
                    setValue(subprotocol, forHTTPHeaderField = "Sec-WebSocket-Protocol")
                }
            }
        val task = session.webSocketTaskWithRequest(req)
        return IosPlaySocket(task)
    }
}

private class ClosedPlaySocket : PlaySocket {
    private val channel =
        Channel<SocketEvent>(Channel.BUFFERED).apply {
            trySend(SocketEvent.Closed(1006, "invalid_url"))
            close()
        }

    override val events: ReceiveChannel<SocketEvent> = channel
    override val bufferedBytes: Int = 0

    override fun send(text: String) = Unit

    override fun send(bytes: ByteArray) = Unit

    override fun ping(answer: (Boolean) -> Unit) = answer(false)

    override fun close(
        code: Int,
        reason: String,
    ) = Unit
}

private class IosPlaySocket(
    private val task: NSURLSessionWebSocketTask,
) : PlaySocket {
    private val stateLock = NSLock()
    private val channel = Channel<SocketEvent>(capacity = 64, onBufferOverflow = BufferOverflow.SUSPEND)

    @Volatile
    private var closed = false

    @Volatile
    private var queuedBytes = 0

    override val events: ReceiveChannel<SocketEvent> = channel
    override val bufferedBytes: Int get() = queuedBytes

    init {
        task.resume()
        channel.trySend(SocketEvent.Opened)
        receiveNext()
    }

    private fun addBuffered(delta: Int) {
        stateLock.lock()
        queuedBytes = (queuedBytes + delta).coerceAtLeast(0)
        stateLock.unlock()
    }

    private fun receiveNext() {
        if (closed) return
        task.receiveMessageWithCompletionHandler { message, error ->
            if (closed) return@receiveMessageWithCompletionHandler
            if (error != null) {
                finish(1006, error.localizedDescription)
                return@receiveMessageWithCompletionHandler
            }
            if (message != null) {
                when (message.type) {
                    NSURLSessionWebSocketMessageTypeString ->
                        message.string?.let { channel.trySend(SocketEvent.Text(it)) }
                    NSURLSessionWebSocketMessageTypeData ->
                        message.data?.toByteArray()?.let { channel.trySend(SocketEvent.Binary(it)) }
                    else -> Unit
                }
            }
            receiveNext()
        }
    }

    override fun send(text: String) {
        if (closed) return
        val size = text.encodeToByteArray().size
        addBuffered(size)
        task.sendMessage(NSURLSessionWebSocketMessage(string = text)) { error ->
            addBuffered(-size)
            if (error != null) finish(1006, error.localizedDescription)
        }
    }

    override fun send(bytes: ByteArray) {
        if (closed) return
        val size = bytes.size
        addBuffered(size)
        val data =
            bytes.usePinned { pinned ->
                NSData.create(
                    bytes = if (bytes.isEmpty()) null else pinned.addressOf(0),
                    length = bytes.size.toULong(),
                )
            }
        task.sendMessage(NSURLSessionWebSocketMessage(data = data)) { error ->
            addBuffered(-size)
            if (error != null) finish(1006, error.localizedDescription)
        }
    }

    override fun ping(answer: (Boolean) -> Unit) {
        if (closed) {
            answer(false)
            return
        }
        task.sendPingWithPongReceiveHandler { error ->
            answer(error == null && !closed)
        }
    }

    override fun close(
        code: Int,
        reason: String,
    ) {
        stateLock.lock()
        if (closed) {
            stateLock.unlock()
            return
        }
        closed = true
        queuedBytes = 0
        stateLock.unlock()
        val reasonData = reason.takeIf(String::isNotEmpty)?.let { NSString.create(string = it).dataUsingEncoding(NSUTF8StringEncoding) }
        task.cancelWithCloseCode(
            closeCode = if (code == 1000) NSURLSessionWebSocketCloseCodeNormalClosure else code.toLong(),
            reason = reasonData,
        )
        channel.close()
    }

    private fun finish(
        code: Int,
        reason: String,
    ) {
        stateLock.lock()
        if (closed) {
            stateLock.unlock()
            return
        }
        closed = true
        queuedBytes = 0
        stateLock.unlock()
        channel.trySend(SocketEvent.Closed(code, reason))
        channel.close()
    }
}
