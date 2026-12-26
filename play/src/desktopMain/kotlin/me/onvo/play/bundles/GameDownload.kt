package me.onvo.play.bundles

import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.SerializationException
import me.onvo.play.contract.PlayError
import me.onvo.play.contract.PlayGame
import me.onvo.play.crypto.SHA256Digest
import me.onvo.play.crypto.SHA256Hasher
import me.onvo.play.network.PlayCoding
import me.onvo.play.storage.ReadableFile
import me.onvo.play.storage.WritableFile

/**
 * The way of one game onto the device: finding out what its release is, and getting that. It knows
 * the network and the disk, but not who else wants the same game.
 */
internal class GameDownload(
    private val web: String,
    private val shelf: GameShelf,
    private val limits: Limits,
    /** Nobody waits for the game yet. */
    private val isAhead: Boolean,
    private val network: BundleDownload,
) {
    class Limits(
        /** Decoded bytes of an older bundle: 8 MiB of assets, plus base64 and the manifest. */
        val bundle: Long = 12L shl 20,
        val description: Long = 4L shl 20,
        /** The largest archive that is worth loading before anybody asked for it. */
        val ahead: Long = 20L shl 20,
        val rules: BundleDownload.Rules = BundleDownload.Rules(),
    )

    /** What a release turned out to be. */
    sealed interface Release {
        class Bundle(
            val data: ByteArray,
        ) : Release

        class Archive(
            val archive: GameArchive,
        ) : Release
    }

    /** Asks one place after the other. Which file fits the digest decides what kind of game it is. */
    suspend fun release(
        game: PlayGame,
        progress: (Double) -> Unit,
    ): Release {
        var failure = PlayError("missing")
        for (source in BundleSource.all(game, web)) {
            try {
                return release(game, source, progress)
            } catch (error: PlayError) {
                // The edge can lag behind a release or be down. The site has the last word.
                failure = error
            }
        }
        throw failure
    }

    private suspend fun release(
        game: PlayGame,
        source: BundleSource,
        progress: (Double) -> Unit,
    ): Release {
        val digest = game.sha256
        if (digest != null) {
            try {
                val data = network.fetch(source.archive, limits.description)
                if (SHA256Digest.hex(data) == digest) return Release.Archive(archive(data))
            } catch (error: PlayError) {
                // A place that does not answer has nothing else either.
                if (error.code != "missing" && error.code != "too_large") throw error
            }
        }
        val data = network.fetch(source.bundle, limits.bundle, progress)
        if (digest != null && SHA256Digest.hex(data) != digest) throw PlayError("wrong_release")
        return Release.Bundle(data)
    }

    private fun archive(data: ByteArray): GameArchive = try {
        PlayCoding.decodeFromString<GameArchive>(data.decodeToString())
    } catch (_: SerializationException) {
        throw PlayError("wrong_release")
    }

    /**
     * Downloads an archive, checks it and puts the game on the shelf.
     * @param digest of the release, which names the game on disk.
     * @param kept games that may not go to make room.
     */
    suspend fun install(
        archive: GameArchive,
        digest: String,
        kept: Set<String>,
        progress: (Double) -> Unit,
    ): InstalledGame {
        archive.validate()
        if (!BundleSource.isArchiveHost(archive.url, web)) throw PlayError("wrong_release")
        if (isAhead && archive.size > limits.ahead) throw PlayError("too_large")
        val draft = shelf.makeDraft()
        val packed = shelf.takePart(digest, draft)
        try {
            // The archive and the files lie next to each other until the last one is written. No
            // game goes for one that nobody has asked for.
            shelf.makeRoom(archive.size + archive.plainBytes - packed.length(), if (isAhead) null else kept)
            download(archive, packed) { progress(it * DOWNLOAD_SHARE) }
            val seal = shelf.beginSeal(archive.files)
            unpack(archive, packed, shelf.contentFile(draft), seal) { progress(DOWNLOAD_SHARE + it * (1 - DOWNLOAD_SHARE)) }
            packed.delete()
            val files = InstalledGame(archive.files, shelf.contentFile(draft))
            try {
                shelf.publish(draft, archive.files, seal, digest)
            } catch (error: Throwable) {
                files.close()
                throw error
            }
            return files
        } catch (error: Throwable) {
            // The connection ended or the player left. The next try goes on from here.
            if (error is CancellationException || (error as? PlayError)?.code in cuts) shelf.keepPart(packed)
            throw error
        } finally {
            // Nothing is left of it when the game was published.
            draft.deleteRecursively()
        }
    }

    private suspend fun download(
        archive: GameArchive,
        file: File,
        progress: (Double) -> Unit,
    ) {
        if (file.length() > 0) {
            try {
                if (arrives(archive, file, progress)) return
            } catch (error: PlayError) {
                // The server is fine, but it can not go on from there. 416 says the same.
                val isRefused = error.code == "unavailable" && error.status == null
                if (!isRefused && error.status != 416) throw error
            }
            file.delete()
        }
        if (!arrives(archive, file, progress)) throw PlayError("wrong_release")
    }

    /** Fetches what `file` lacks. False when the whole is not the archive it should be. */
    private suspend fun arrives(
        archive: GameArchive,
        file: File,
        progress: (Double) -> Unit,
    ): Boolean = WritableFile(file, isContinued = true).use { output ->
        val digest = SHA256Hasher()
        if (output.count > 0) ReadableFile(file).use { it.forEachChunk(1 shl 18) { bytes, count -> digest.update(bytes, 0, count) } }
        network.fetch(archive.url, output, archive.size, digest, progress)
        output.count == archive.size && digest.finalize() == archive.sha256
    }

    private suspend fun unpack(
        archive: GameArchive,
        packed: File,
        content: File,
        seal: SHA256Hasher,
        progress: (Double) -> Unit,
    ) {
        val context = currentCoroutineContext()
        ReadableFile(packed).use { source ->
            WritableFile(content).use { output ->
                ArchiveFile.unpack(source, archive.key, archive.plainBytes, output, seal) {
                    context.ensureActive()
                    progress(it)
                }
                output.finish()
            }
        }
    }

    private companion object {
        /** The archive counts for almost all of the bar. Taking it apart is quick, but not nothing. */
        const val DOWNLOAD_SHARE = 0.95
        val cuts = setOf("offline", "timeout", "unavailable")
    }
}
