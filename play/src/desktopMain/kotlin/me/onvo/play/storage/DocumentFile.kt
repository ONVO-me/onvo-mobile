package me.onvo.play.storage

import java.io.File
import java.io.IOException
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import me.onvo.play.contract.DocumentMeta
import me.onvo.play.contract.PlayError
import me.onvo.play.crypto.SHA256Digest

/** All documents of one bucket in one file, so a change is either complete or did not happen. */
internal class DocumentFile(
    directory: File,
    bucket: String,
) {
    @Serializable
    data class Record(
        val key: String,
        val revision: String,
        val bytes: Int,
        val updatedAt: String,
        val value: String,
    ) {
        val meta: DocumentMeta get() = DocumentMeta(key, revision, bytes, updatedAt)
    }

    @Serializable
    private class Content(
        val documents: List<Record>,
    )

    /** A bucket name is free text. Its digest is a safe name of fixed length. */
    val file = File(directory, SHA256Digest.hex(bucket.encodeToByteArray()) + ".documents")

    fun read(): List<Record> = synchronized(lock) { load() }

    fun <Result> change(decide: (MutableList<Record>) -> Result): Result = synchronized(lock) {
        val records = load().toMutableList()
        val result = decide(records)
        AtomicFile.write(Json.encodeToString(Content(records)).encodeToByteArray(), file)
        result
    }

    private fun load(): List<Record> {
        val data =
            try {
                file.readBytes()
            } catch (_: IOException) {
                if (!file.exists()) return emptyList()
                // For example before the first unlock after a restart. The documents are still there.
                throw PlayError("storage_unavailable")
            }
        try {
            return Json.decodeFromString<Content>(data.decodeToString()).documents
        } catch (_: SerializationException) {
            // Damage would otherwise lock the player out for good. The file is set aside, not deleted.
            val damaged = File(file.path + ".damaged")
            damaged.delete()
            if (!file.renameTo(damaged)) throw PlayError("storage_unavailable")
            return emptyList()
        }
    }

    private companion object {
        /**
         * Two sessions of the same game can overlap while one closes. Changes read, decide and
         * write under this lock, so neither can undo the other's.
         */
        val lock = Any()
    }
}
