package me.onvo.play.bundles

import java.io.File
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import me.onvo.play.contract.PlayError
import me.onvo.play.contract.PlayGame
import me.onvo.play.crypto.SHA256Digest

/**
 * Downloaded games, kept by the SHA-256 of their release. A game is checked when it is written and
 * again before it runs, so a damaged or swapped file is never executed.
 *
 * There is one store for the whole app, because two would delete each other's files. All calls may
 * come from any thread and do their work on background threads. Refusals are thrown as [PlayError]:
 * `missing`, `offline`, `timeout`, `unavailable`, `too_large`, `wrong_release`, `storage_full` or
 * `storage_unavailable`.
 *
 * Whoever gets a [GameContent] closes it when the game stops. Until then its files stay.
 */
class BundleStore internal constructor(
    private val web: String,
    private val shelf: GameShelf,
    private val limits: GameDownload.Limits,
    private val mayPrefetch: () -> Boolean = { true },
) {
    /**
     * @param directory inside the cache folder of the app, so that the system may reclaim it.
     * @param capacity bytes to keep. The games played least recently go first.
     * @param web origin of the ONVO site, the fallback source for published games. Games from
     *   servers without HTTPS are only accepted when this one is a local server itself.
     * @param mayPrefetch whether the network costs nothing right now. Asked again during a download.
     * @param freeBytes what the disk can take. Null when that is not known.
     */
    constructor(
        directory: File,
        capacity: Long,
        web: String,
        mayPrefetch: () -> Boolean = { true },
        freeBytes: () -> Long? = { GameShelf.freeBytes(directory) },
    ) : this(web, GameShelf(directory, capacity, System::currentTimeMillis, freeBytes), GameDownload.Limits(), mayPrefetch)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Guards everything below and changes of the shelf. */
    private val state = Mutex()

    /** Games whose files somebody holds. Weak, so that a forgotten one can go as well. */
    private val open = HashMap<String, WeakReference<GameFiles>>()

    /** Games that are being read and checked. Whoever wants the same one waits for the same result. */
    private val openings = SharedWorks<GameContent?>(scope, state)
    private val downloads = SharedWorks<GameContent?>(scope, state)
    private var hasTidied = false

    /**
     * The last bundle handed in for a game without a digest. It is never written to disk, because
     * nothing could prove later that the file is still the same.
     */
    private var unverified: Pair<String, ByteArray>? = null

    /** Downloads somebody waits for. Those ahead of time stand back meanwhile. */
    private val urgent = AtomicInteger()
    private val prefetching = Mutex()

    // Games

    /**
     * A published game: from disk, from the edge, or from the ONVO site.
     * @param progress from 0 to 1 while downloading, when the size is known. Comes from any thread.
     */
    suspend fun content(
        game: PlayGame,
        progress: (Double) -> Unit = {},
    ): GameContent = stored(game) ?: download(key(game), isAhead = false, progress) { published(game, it) }

    /** A private build, whose description came with the answer of the API. */
    suspend fun content(
        archive: GameArchive,
        game: PlayGame,
        progress: (Double) -> Unit = {},
    ): GameContent {
        val digest = archive.digest
        if (game.sha256 != null && game.sha256 != digest) throw PlayError("wrong_release")
        return stored(digest) ?: download(digest, isAhead = false, progress) { install(archive, digest, it) }
    }

    /** The game when it is on this device and undamaged. */
    suspend fun stored(game: PlayGame): GameContent? {
        val digest = game.sha256
        if (digest != null) return stored(digest)
        return state.withLock { unverified?.takeIf { it.first == key(game) }?.let { GameContent.Bundle(it.second) } }
    }

    private suspend fun stored(digest: String): GameContent? {
        // The digest names a file as well.
        if (!isReleaseDigest(digest)) throw PlayError("wrong_release")
        val known =
            withContext(Dispatchers.IO) {
                state.withLock {
                    shelf.touch(digest)
                    open[digest]?.get()?.share()?.let { GameContent.Files(it) }
                        ?: shelf.readBundle(digest)?.let { GameContent.Bundle(it) }
                }
            }
        return known ?: openings.join(digest, isAhead = false) { _ ->
            shelf.openGame(digest)?.let { opened(digest, it) }
        }
    }

    private suspend fun opened(
        digest: String,
        files: InstalledGame,
    ): GameContent {
        state.withLock { open[digest] = WeakReference(files.holder) }
        return GameContent.Files(files)
    }

    /**
     * Keeps a bundle that arrived another way, such as inside a private play link. Without a digest
     * it is only remembered until the next one.
     */
    suspend fun store(
        bundle: ByteArray,
        game: PlayGame,
    ) {
        if (bundle.size > limits.bundle) throw PlayError("too_large")
        val digest = game.sha256
        if (digest == null) {
            state.withLock { unverified = key(game) to bundle }
            return
        }
        withContext(Dispatchers.IO) {
            if (SHA256Digest.hex(bundle) != digest) throw PlayError("wrong_release")
            write(bundle, digest)
        }
    }

    suspend fun contains(game: PlayGame): Boolean {
        val digest = game.sha256?.takeIf(::isReleaseDigest) ?: return false
        return withContext(Dispatchers.IO) { shelf.contains(digest) }
    }

    /**
     * Downloads ahead of time, unless the game is large. It only uses a network that costs nothing,
     * one game after the other, and waits while somebody wants to play another one. Errors are
     * ignored; a later [content] tries again.
     */
    suspend fun prefetch(game: PlayGame) {
        val digest = game.sha256?.takeIf(::isReleaseDigest) ?: return
        prefetching.withLock {
            if (!mayPrefetch() || contains(game)) return
            try {
                download(digest, isAhead = true, progress = {}) { published(game, it) }.close()
            } catch (_: PlayError) {
                // Nobody waits for it.
            }
        }
    }

    suspend fun usage(): Long = withContext(Dispatchers.IO) { shelf.usage() }

    /** The bytes this game takes on the disk. Null when it is not stored. */
    suspend fun size(game: PlayGame): Long? {
        val digest = game.sha256?.takeIf(::isReleaseDigest) ?: return null
        return withContext(Dispatchers.IO) { shelf.size(digest) }
    }

    /**
     * Removes one game. The saves of its players are kept elsewhere and stay.
     * @return false when it is still there, because its files are in use or on their way.
     */
    suspend fun remove(game: PlayGame): Boolean {
        val digest = game.sha256?.takeIf(::isReleaseDigest) ?: return true
        return withContext(Dispatchers.IO) {
            state.withLock { digest !in running() && digest !in downloads.keys && shelf.remove(digest) }
        }
    }

    /** Removes everything except games that are running. */
    suspend fun clear() = withContext(Dispatchers.IO) {
        state.withLock {
            shelf.clear(running())
            unverified = null
        }
    }

    /** Call it with the lock. */
    private fun running(): Set<String> {
        open.entries.removeAll { it.value.get()?.isOpen != true }
        return open.keys + openings.keys
    }

    // Getting a game

    private suspend fun published(
        game: PlayGame,
        job: SharedWork<*>,
    ): GameContent {
        val download = gameDownload(job)
        return when (val release = download.release(game, job::report)) {
            is GameDownload.Release.Archive -> install(release.archive, key(game), job, download)
            is GameDownload.Release.Bundle -> {
                try {
                    game.sha256?.let { write(release.data, it) }
                } catch (_: PlayError) {
                    // A full disk must not keep anyone from playing.
                }
                GameContent.Bundle(release.data)
            }
        }
    }

    private suspend fun install(
        archive: GameArchive,
        digest: String,
        job: SharedWork<*>,
        download: GameDownload = gameDownload(job),
    ): GameContent {
        val kept = state.withLock { running() }
        val files = download.install(archive, digest, kept, job::report)
        val content = opened(digest, files)
        state.withLock { shelf.evict(running()) }
        return content
    }

    private suspend fun write(
        bundle: ByteArray,
        digest: String,
    ) = state.withLock {
        tidy()
        shelf.writeBundle(bundle, digest)
        shelf.evict(running() + digest)
    }

    /** Call it with the lock, before anything new begins. */
    private fun tidy() {
        if (hasTidied) return
        hasTidied = true
        shelf.removeDrafts()
    }

    private fun gameDownload(job: SharedWork<*>): GameDownload {
        val rules = BundleDownload.Rules(limits.rules.patience, limits.rules.pauses) { if (job.isAhead) standBack(job) }
        return GameDownload(web, shelf, limits, job.isAhead, BundleDownload(rules))
    }

    /** Keeps a download that nobody waits for out of the way. */
    private fun standBack(job: SharedWork<*>) {
        while (!job.isWanted && urgent.get() > 0 && job.isActive) Thread.sleep(STAND_BACK_MILLIS)
        if (!mayPrefetch()) throw PlayError.offline
    }

    private suspend fun download(
        key: String,
        isAhead: Boolean,
        progress: (Double) -> Unit,
        work: suspend (SharedWork<*>) -> GameContent,
    ): GameContent {
        if (!isAhead) urgent.incrementAndGet()
        try {
            val content =
                downloads.join(key, isAhead, progress) { job ->
                    state.withLock { tidy() }
                    work(job)
                }
            return content ?: throw PlayError("missing")
        } finally {
            if (!isAhead) urgent.decrementAndGet()
        }
    }

    private companion object {
        const val STAND_BACK_MILLIS = 50L

        fun key(game: PlayGame) = game.sha256 ?: "${game.id}@${game.version ?: ""}"
    }
}

/** The digest that a release has for this description. */
val GameArchive.digest: String get() = SHA256Digest.hex(canonicalJSON.encodeToByteArray())
