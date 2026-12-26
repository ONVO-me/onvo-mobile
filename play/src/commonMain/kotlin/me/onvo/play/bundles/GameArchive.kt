@file:OptIn(ExperimentalSerializationApi::class)

package me.onvo.play.bundles

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonNames
import me.onvo.play.contract.PlayError
import me.onvo.play.json.JSONString

/**
 * Describes one build of a game: which files it has, and the encrypted archive on the CDN that
 * holds them. The release's `sha256` is the digest of this description, so whoever has checked it
 * can trust everything in it.
 */
@Serializable
data class GameArchive(
    /** As the server wrote it, because the digest covers every character. */
    val url: String,
    @SerialName("file_id") @JsonNames("fileId") val fileID: String,
    /** Size and SHA-256 of the archive as it is on the CDN. */
    val size: Long,
    val sha256: String,
    /** 64 hex digits. The text itself is the password, not the bytes it stands for. */
    val key: String,
    val files: List<File>,
) {
    /**
     * Paths are relative to the folder with `index.html`. The bytes of all files lie in the
     * archive one after the other, in this order.
     */
    @Serializable
    data class File(
        val path: String,
        val bytes: Long,
    )

    /** What the server accepts as one build. */
    object Limits {
        const val files = 2048

        /** All files of a game together. */
        const val bytes = 512L shl 20

        /** In UTF-16 units, as JavaScript counts. */
        const val path = 256
    }

    /** Bytes of all files together. */
    val plainBytes: Long get() = files.sumOf { it.bytes }

    /** What `JSON.stringify` writes on the server, byte for byte. */
    internal val canonicalJSON: String
        get() {
            fun text(value: String) = "\"${JSONString(value).escaped}\""
            val list = files.joinToString(",") { """{"path":${text(it.path)},"bytes":${it.bytes}}""" }
            return """{"url":${text(
                url,
            )},"file_id":${text(fileID)},"size":$size,"sha256":${text(sha256)},"key":${text(key)},"files":[$list]}"""
        }

    /** @throws PlayError when no honest server would have sent this. */
    fun validate() {
        val bytes = validate(files)
        val isValid =
            size > bytes && size <= bytes + ArchiveFormat.maximumOverhead && isReleaseDigest(sha256) && ArchiveFormat.isKey(key)
        if (!isValid) throw PlayError("wrong_release")
    }

    /** The key opens the archive, so it stays out of logs. */
    override fun toString() = "GameArchive($fileID, $size bytes, ${files.size} files)"

    companion object {
        /**
         * The rules for the files of a build, the same as on the server.
         * @return the bytes of all files together.
         */
        fun validate(files: List<File>): Long {
            val first = files.firstOrNull() ?: throw PlayError("wrong_release")
            val isGame = first.path == "index.html" || (first.path == "game.js" && files.size == 1)
            if (files.size > Limits.files || first.bytes <= 0 || !isGame) throw PlayError("wrong_release")
            val known = HashSet<String>()
            var total = 0L
            for (file in files) {
                if (!isValid(file.path) || !known.add(file.path)) throw PlayError("wrong_release")
                if (file.bytes !in 0..Limits.bytes || total + file.bytes > Limits.bytes) throw PlayError("wrong_release")
                total += file.bytes
            }
            return total
        }

        private fun isValid(path: String): Boolean = path.length <= Limits.path &&
            path.none { it < ' ' || it in "\\?#%:" } &&
            path.split('/').none { it.isEmpty() || it == "." || it == ".." } &&
            // Half of a surrogate pair has no form in an address.
            runCatching { path.encodeToByteArray(throwOnInvalidSequence = true) }.isSuccess
    }
}
