package me.onvo.play.bundles

import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import me.onvo.play.contract.PlayError
import me.onvo.play.crypto.SHA256Digest
import me.onvo.play.crypto.SHA256Hasher
import me.onvo.play.storage.AtomicFile
import me.onvo.play.storage.StorageFailure

/**
 * The games on disk, by the digest of their release. The modification date is the last play.
 *
 *     <digest>.bundle    a game of the older kind, one text
 *     <digest>.game/     a game with files: `list`, `content`, and `seal`, the digest of both
 *     <digest>.part      the first piece of an archive whose download was cut
 *     .<id>.draft/       something unfinished
 *
 * @param capacity bytes to keep.
 * @param now milliseconds since 1970.
 * @param freeBytes bytes that are free on the disk, when the system tells.
 */
internal class GameShelf(
    private val directory: File,
    private val capacity: Long,
    private val now: () -> Long,
    private val freeBytes: () -> Long?,
) {
    private class Shelved(
        val file: File,
        val size: Long,
        val played: Long,
    ) {
        val digest: String get() = file.nameWithoutExtension
    }

    // Bundles

    /** The bytes when they are still the ones that were stored. A damaged file is removed. */
    fun readBundle(digest: String): ByteArray? {
        val file = bundleFile(digest)
        if (!file.isFile) return null
        val data =
            try {
                file.readBytes()
            } catch (_: IOException) {
                return null
            }
        if (SHA256Digest.hex(data) == digest) return data
        file.delete()
        return null
    }

    fun writeBundle(
        data: ByteArray,
        digest: String,
    ) {
        AtomicFile.write(data, bundleFile(digest))
        touch(digest)
    }

    // Files

    /** A folder for a game that is on its way. It shows up as a game only through [publish]. */
    fun makeDraft(): File {
        val draft = File(directory, ".${UUID.randomUUID()}.draft")
        if (!draft.mkdirs()) throw PlayError("storage_unavailable")
        return draft
    }

    /**
     * Where a draft keeps its archive. What an earlier download left of it is there already. It
     * moves into the draft, so that two downloads never write to the same file.
     */
    fun takePart(
        digest: String,
        draft: File,
    ): File = File(draft, "$digest.part").also { File(directory, it.name).renameTo(it) }

    /** Keeps the archive of a draft for the next download, when that saves a real wait. */
    fun keepPart(part: File) {
        val kept = File(directory, part.name)
        if (part.length() >= maxOf(PART_WORTH_KEEPING, kept.length() + 1)) part.renameTo(kept)
    }

    /** Where a draft keeps the bytes of its files. */
    fun contentFile(folder: File) = File(folder, "content")

    /** Starts the seal. The files' bytes come after their list. */
    fun beginSeal(files: List<GameArchive.File>) = SHA256Hasher().apply { update(encode(files)) }

    /** Turns a finished draft into a game, all at once. */
    fun publish(
        draft: File,
        files: List<GameArchive.File>,
        seal: SHA256Hasher,
        digest: String,
    ) {
        try {
            listFile(draft).writeBytes(encode(files))
            sealFile(draft).writeText(seal.finalize())
        } catch (error: IOException) {
            throw StorageFailure.of(error)
        }
        val game = gameFolder(digest)
        game.deleteRecursively()
        if (!draft.renameTo(game)) throw PlayError("storage_unavailable")
        touch(digest)
    }

    /** The files when nothing about them has changed. A damaged game is removed. */
    fun openGame(digest: String): InstalledGame? {
        val folder = gameFolder(digest)
        if (!folder.exists()) return null
        try {
            return openChecked(folder)
        } catch (_: IOException) {
            // Something is missing.
        } catch (_: PlayError) {
            // Something is not what it was.
        } catch (_: SerializationException) {
            // The list is broken.
        }
        folder.deleteRecursively()
        return null
    }

    private fun openChecked(folder: File): InstalledGame {
        val encoded = listFile(folder).readBytes()
        val expected = sealFile(folder).readText()
        val files = Json.decodeFromString<List<GameArchive.File>>(encoded.decodeToString())
        val game = InstalledGame(files, contentFile(folder))
        try {
            val seal = SHA256Hasher().apply { update(encoded) }
            game.holder.content.forEachChunk(1 shl 18) { bytes, count -> seal.update(bytes, 0, count) }
            if (seal.finalize() != expected) throw PlayError("wrong_release")
            return game
        } catch (error: Throwable) {
            game.close()
            throw error
        }
    }

    // Keeping order

    fun contains(digest: String) = bundleFile(digest).exists() || gameFolder(digest).exists()

    fun touch(digest: String) {
        for (file in listOf(bundleFile(digest), gameFolder(digest))) file.setLastModified(now())
    }

    fun size(digest: String): Long? = games().filter { it.digest == digest }.takeIf { it.isNotEmpty() }?.sumOf { it.size }

    /** Whether nothing of the game is left. */
    fun remove(digest: String): Boolean {
        bundleFile(digest).delete()
        gameFolder(digest).deleteRecursively()
        File(directory, "$digest.part").delete()
        return !contains(digest)
    }

    fun usage(): Long = games().sumOf { it.size } + parts().sumOf { it.length() }

    fun clear(kept: Set<String>) {
        parts().forEach { it.delete() }
        for (game in games()) if (game.digest !in kept) game.file.deleteRecursively()
    }

    /** Unfinished work of an app that was stopped. Call it before anything new begins. */
    fun removeDrafts() {
        for (draft in contents(directory).filter { it.extension == "draft" }) {
            contents(draft).filter { it.extension == "part" }.forEach(::keepPart)
            draft.deleteRecursively()
        }
        for (part in parts()) if (now() - part.lastModified() > PART_LIFE_MILLIS) part.delete()
    }

    /** Removes the games played least recently until the rest fits. */
    fun evict(kept: Set<String>) {
        if (usage() > capacity) parts().forEach { it.delete() }
        val all = games()
        var total = all.sumOf { it.size }
        for (game in all.sortedBy { it.played }) {
            if (total <= capacity) return
            if (game.digest in kept) continue
            game.file.deleteRecursively()
            total -= game.size
        }
    }

    /**
     * Makes sure that a download can end well before it begins, if need be with the space of games
     * played long ago. They stay when even all of them would not be enough.
     * @param kept games that may not go. Null keeps every game.
     */
    fun makeRoom(
        bytes: Long,
        kept: Set<String>?,
    ) {
        // Zero is also what the system says when it does not know.
        val free = freeBytes()?.takeIf { it > 0 } ?: return
        var missing = bytes + RESERVE - free
        if (missing <= 0) return
        val parts = if (kept == null) emptyList() else parts()
        val old = if (kept == null) emptyList() else games().filter { it.digest !in kept }
        if (old.sumOf { it.size } + parts.sumOf { it.length() } < missing) throw PlayError("storage_full")
        for (part in parts) {
            missing -= part.length()
            part.delete()
        }
        for (game in old.sortedBy { it.played }) {
            if (missing <= 0) return
            game.file.deleteRecursively()
            missing -= game.size
        }
    }

    private fun games(): List<Shelved> = contents(directory).filter { it.extension == "bundle" || it.extension == "game" }.map { file ->
        val parts = if (file.extension == "game") contents(file) else listOf(file)
        Shelved(file, parts.sumOf { it.length() }, file.lastModified())
    }

    private fun parts(): List<File> = contents(directory).filter { it.extension == "part" }

    private fun contents(folder: File): List<File> = folder.listFiles()?.asList().orEmpty()

    private fun bundleFile(digest: String) = File(directory, "$digest.bundle")

    private fun gameFolder(digest: String) = File(directory, "$digest.game")

    private fun listFile(folder: File) = File(folder, "list")

    private fun sealFile(folder: File) = File(folder, "seal")

    private fun encode(files: List<GameArchive.File>) = Json.encodeToString(files).encodeToByteArray()

    companion object {
        /** Left to the phone when a game is about to fill it. */
        private const val RESERVE = 50L shl 20
        private const val PART_WORTH_KEEPING = 4L shl 20
        private const val PART_LIFE_MILLIS = 24L * 60 * 60 * 1000

        /** What the volume of `directory` can take. The folder itself may not exist yet. */
        fun freeBytes(directory: File): Long? = generateSequence(directory) { it.parentFile }.firstOrNull { it.exists() }?.usableSpace
    }
}
