@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package me.onvo.feature.player

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import me.onvo.core.result.AppResult
import me.onvo.domain.games.Game
import me.onvo.feature.player.host.GameDocument
import me.onvo.feature.player.host.GameHost
import me.onvo.feature.player.host.GameHostFactory
import me.onvo.feature.player.host.IosGameDocument
import me.onvo.feature.player.host.IosWebGameHost
import me.onvo.feature.player.service.PlaySystem
import me.onvo.feature.player.service.QuietPlaySystem
import me.onvo.feature.player.session.AppState
import me.onvo.feature.player.session.PlayCatalog
import me.onvo.feature.player.session.PlayEngine
import me.onvo.feature.player.session.PlayFailure
import me.onvo.feature.player.session.PlayFailureException
import me.onvo.feature.player.session.PlayLaunch
import me.onvo.feature.player.session.PlayLauncher
import me.onvo.feature.player.session.PlayParts
import me.onvo.feature.player.session.PlayPreferences
import me.onvo.feature.player.session.toPlayGame
import me.onvo.feature.player.voice.UnavailableVoiceTransport
import me.onvo.play.contract.DocumentMeta
import me.onvo.play.contract.DocumentStore
import me.onvo.play.contract.PlayError
import me.onvo.play.contract.PlayService
import me.onvo.play.contract.RoomBenefits
import me.onvo.play.contract.RoomJoinOptions
import me.onvo.play.contract.RoomLink
import me.onvo.play.contract.RoomListing
import me.onvo.play.contract.RoomOptions
import me.onvo.play.contract.RoomPerson
import me.onvo.play.contract.RoomSeatProfile
import me.onvo.play.contract.RoomWait
import me.onvo.play.contract.SoloSaveStore
import me.onvo.play.contract.StoredDocument
import me.onvo.play.json.RawJSON
import me.onvo.play.session.GameSession
import org.koin.core.module.Module
import org.koin.dsl.module
import platform.CoreCrypto.CC_SHA256
import platform.CoreCrypto.CC_SHA256_DIGEST_LENGTH
import platform.Foundation.NSData
import platform.Foundation.NSDate
import platform.Foundation.NSISO8601DateFormatter
import platform.Foundation.NSURL
import platform.Foundation.NSUserDefaults
import platform.Foundation.dataWithContentsOfURL
import platform.posix.memcpy

internal actual val playerSystemModule: Module =
    module {
        single<PlaySystem> { QuietPlaySystem().apply { appState.value = AppState.Active } }
        single {
            PlayParts(
                launcher = IosPlayLauncher(catalog = get()),
                hosts =
                    object : GameHostFactory {
                        override fun create(session: GameSession): GameHost = IosWebGameHost()
                    },
                account = get(),
                catalog = get(),
                system = get(),
                haptics = get(),
                preferences = IosPlayPreferences(),
                transport = { UnavailableVoiceTransport() },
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
    private val catalog: PlayCatalog,
) : PlayLauncher {
    private val cache = mutableMapOf<String, ByteArray>()

    override suspend fun launch(
        gameId: String,
        previewVersion: Int?,
        card: Game?,
        needsCurrent: Boolean,
        isSignedIn: Boolean,
        progress: (Double) -> Unit,
    ): PlayLaunch {
        val resolved =
            when {
                previewVersion != null -> {
                    when (val r = catalog.preview(gameId, previewVersion)) {
                        is AppResult.Success -> r.value
                        is AppResult.Failure -> throw PlayFailureException(PlayFailure.of(r.error))
                    }
                }
                card != null && !needsCurrent -> card
                else -> {
                    when (val r = catalog.card(gameId, fresh = needsCurrent)) {
                        is AppResult.Success -> r.value
                        is AppResult.Failure -> card ?: throw PlayFailureException(PlayFailure.of(r.error))
                    }
                }
            }
        progress(0.3)
        val doc = downloadAndVerify(resolved, isPreview = previewVersion != null)
        progress(1.0)
        return PlayLaunch(game = resolved, document = doc, isOffline = false)
    }

    override suspend fun document(
        game: Game,
        isPreview: Boolean,
    ): GameDocument = downloadAndVerify(game, isPreview = isPreview)

    override fun engine(
        game: Game,
        isPreview: Boolean,
        sessionID: String?,
        accountID: String?,
    ): PlayEngine {
        val playGame = game.toPlayGame(isPreview = isPreview)
        val deviceDocs = MemoryDocumentStore()
        val solo = MemorySoloSaveStore()
        val service = IosOfflinePlayService()
        val session = GameSession(playGame, service, deviceDocs, solo)
        return PlayEngine(game = playGame, session = session, service = service)
    }

    override suspend fun prefetch(game: Game) {
        runCatching { downloadAndVerify(game, isPreview = false) }
    }

    override suspend fun size(game: Game): Long? = cache[cacheKey(game)]?.size?.toLong()

    override suspend fun remove(game: Game): Boolean = cache.remove(cacheKey(game)) != null

    private fun cacheKey(game: Game): String = "${game.id}@${game.version}"

    private suspend fun downloadAndVerify(
        game: Game,
        isPreview: Boolean,
    ): IosGameDocument {
        val key = cacheKey(game)
        val cached = cache[key]
        if (cached != null) {
            return IosGameDocument(html = cached.decodeToString(), title = game.title)
        }
        val pageUrl = game.pageUrl?.takeIf(String::isNotBlank)
        if (pageUrl != null) {
            val url = NSURL.URLWithString(pageUrl)
            val data = url?.let { NSData.dataWithContentsOfURL(it) }
            if (data != null && data.length.toInt() > 0) {
                val bytes = data.toByteArray()
                val expectedSha = game.sha256.trim().lowercase()
                if (expectedSha.isNotEmpty() && expectedSha.length == 64) {
                    val actual = sha256Hex(bytes)
                    if (actual != expectedSha) {
                        throw PlayFailureException(PlayFailure.Service)
                    }
                }
                cache[key] = bytes
                return IosGameDocument(html = bytes.decodeToString(), title = game.title)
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

private class IosOfflinePlayService : PlayService {
    override val hasAccount: Boolean = false
    override val accountDocuments: DocumentStore? = null
    override val sharedDocuments: DocumentStore? = null

    override suspend fun me(): RoomPerson = throw PlayError.offline

    override suspend fun people(room: String): List<RoomSeatProfile> = emptyList()

    override suspend fun rooms(): List<RoomListing> = emptyList()

    override suspend fun benefits(): RoomBenefits = throw PlayError.offline

    override suspend fun info(room: String): RoomListing = throw PlayError.offline

    override suspend fun create(
        options: RoomOptions,
        progress: (RoomWait) -> Unit,
    ): RoomLink = throw PlayError.offline

    override suspend fun join(
        room: String,
        options: RoomJoinOptions,
        progress: (RoomWait) -> Unit,
    ): RoomLink = throw PlayError.offline
}
