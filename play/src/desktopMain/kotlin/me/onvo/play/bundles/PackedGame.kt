package me.onvo.play.bundles

import java.io.File
import java.security.SecureRandom
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import me.onvo.play.contract.PlayError
import me.onvo.play.crypto.SHA256Digest
import me.onvo.play.crypto.SHA256Hasher
import me.onvo.play.storage.ReadableFile
import me.onvo.play.storage.WritableFile

/**
 * A game that is ready to upload: its archive on disk, and what the server wants to know about it.
 * Packing the same files again gives another key and another archive, so keep this until the upload
 * is over.
 */
@Serializable
data class PackedGame(
    val files: List<GameArchive.File>,
    val size: Long,
    val sha256: String,
    /** Opens the archive. It goes to the server with the finished upload and nowhere else. */
    val key: String,
) {
    /** One file of the game and where its bytes are now. */
    class Source(
        /** Relative to the folder with `index.html`. */
        val path: String,
        val file: File,
    )

    /** The server compares the key with this when the upload is finished. */
    val keySHA256: String get() = SHA256Digest.hex(key.encodeToByteArray())

    override fun toString() = "PackedGame($size bytes, ${files.size} files)"

    companion object {
        /**
         * Packs the files on a background thread.
         * @param sources `index.html` first, or `game.js` alone.
         * @param archive a new file. It is removed again when this fails or is cancelled.
         * @throws PlayError `validation_failed` when the server would refuse these files.
         */
        suspend fun pack(
            sources: List<Source>,
            archive: File,
            progress: (Double) -> Unit = {},
        ): PackedGame = withContext(Dispatchers.IO) {
            val context = currentCoroutineContext()
            val random = SecureRandom()
            val key = SHA256Digest.hexEncoding(ByteArray(32).also(random::nextBytes))
            val salt = ByteArray(ArchiveFormat.saltBytes).also(random::nextBytes)
            pack(sources, archive, key, salt) {
                context.ensureActive()
                progress(it)
            }
        }

        internal fun pack(
            sources: List<Source>,
            archive: File,
            key: String,
            salt: ByteArray,
            progress: (Double) -> Unit = {},
        ): PackedGame {
            val files = sources.map { source -> GameArchive.File(source.path, ReadableFile(source.file).use { it.size }) }
            try {
                GameArchive.validate(files)
            } catch (_: PlayError) {
                throw PlayError.validationFailed
            }
            try {
                WritableFile(archive).use { output ->
                    val digest = SHA256Hasher()
                    ArchiveFile.pack(sources.map { it.file }.zip(files.map { it.bytes }), key, salt, output, digest, progress)
                    output.finish()
                    return PackedGame(files, output.count, digest.finalize(), key)
                }
            } catch (error: Throwable) {
                archive.delete()
                throw error
            }
        }
    }
}
