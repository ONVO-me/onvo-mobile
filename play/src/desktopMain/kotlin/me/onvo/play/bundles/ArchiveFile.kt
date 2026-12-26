package me.onvo.play.bundles

import java.io.File
import java.security.MessageDigest
import me.onvo.play.contract.PlayError
import me.onvo.play.crypto.SHA256Hasher
import me.onvo.play.storage.ReadableFile
import me.onvo.play.storage.WritableFile

/**
 * Turns an archive into the bytes of a game and back, from file to file. A game may be 512 MiB, so
 * there is never more than a small piece of it in memory.
 */
internal object ArchiveFile {
    /** Whole blocks of the cipher. */
    private const val chunkBytes = 1 shl 18

    /**
     * Writes the files of the game to `output`, one after the other.
     *
     * `output` holds unchecked bytes until this returns: the code at the end of the archive covers
     * all of them. Nobody may use the file before, or after an error.
     * @param plainBytes size of all files together.
     * @param digest also takes in the decrypted bytes.
     * @param progress is called after every piece and may throw to stop the work.
     */
    fun unpack(
        archive: ReadableFile,
        key: String,
        plainBytes: Long,
        output: WritableFile,
        digest: SHA256Hasher,
        progress: (Double) -> Unit = {},
    ) {
        val start = ArchiveFormat.locateData(archive, archive.size, plainBytes)
        val salt = archive.read(start, ArchiveFormat.saltBytes)
        val cipher = ArchiveCipher(key, salt, chunkBytes)
        val verifier = archive.read(start + salt.size, ArchiveFormat.verifierBytes)
        if (!MessageDigest.isEqual(verifier, cipher.verifier)) throw PlayError("wrong_release")

        val content = start + salt.size + verifier.size
        val chunk = ByteArray(minOf(chunkBytes.toLong(), plainBytes).toInt())
        var offset = 0L
        while (offset < plainBytes) {
            val count = minOf(chunk.size.toLong(), plainBytes - offset).toInt()
            archive.read(content + offset, chunk, 0, count)
            cipher.decrypt(chunk, count)
            digest.update(chunk, 0, count)
            output.write(chunk, 0, count)
            offset += count
            progress(offset.toDouble() / plainBytes)
        }
        val code = archive.read(content + plainBytes, ArchiveFormat.codeBytes)
        if (!MessageDigest.isEqual(code, cipher.finish())) throw PlayError("wrong_release")
    }

    /**
     * Writes the files of a game into a new archive, in the given order. They are opened one by
     * one, because an app may not have many files open at once.
     * @param files each with the size it was declared with.
     */
    fun pack(
        files: List<Pair<File, Long>>,
        key: String,
        salt: ByteArray,
        output: WritableFile,
        digest: SHA256Hasher,
        progress: (Double) -> Unit = {},
    ) {
        fun add(
            bytes: ByteArray,
            count: Int = bytes.size,
        ) {
            digest.update(bytes, 0, count)
            output.write(bytes, 0, count)
        }
        val plainBytes = files.sumOf { it.second }
        val cipher = ArchiveCipher(key, salt, chunkBytes)
        add(ArchiveFormat.opening(plainBytes) + salt + cipher.verifier)

        // Files end anywhere, the cipher wants whole blocks.
        val chunk = ByteArray(chunkBytes)
        var filled = 0
        var done = 0L
        for ((source, bytes) in files) {
            ReadableFile(source).use { file ->
                if (file.size != bytes) throw PlayError.validationFailed
                var start = 0L
                while (start < file.size) {
                    val count = minOf((chunk.size - filled).toLong(), file.size - start).toInt()
                    file.read(start, chunk, filled, count)
                    start += count
                    filled += count
                    if (filled < chunk.size) continue
                    cipher.encrypt(chunk)
                    add(chunk)
                    done += filled
                    filled = 0
                    progress(done.toDouble() / plainBytes)
                }
            }
        }
        cipher.encrypt(chunk, filled)
        add(chunk, filled)
        add(cipher.finish() + ArchiveFormat.closing(plainBytes))
        progress(1.0)
    }
}
