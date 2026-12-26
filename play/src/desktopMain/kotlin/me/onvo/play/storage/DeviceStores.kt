package me.onvo.play.storage

import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.onvo.play.contract.DocumentMeta
import me.onvo.play.contract.DocumentStore
import me.onvo.play.contract.PlayError
import me.onvo.play.contract.PlayGame
import me.onvo.play.contract.SoloSaveStore
import me.onvo.play.contract.StoredDocument
import me.onvo.play.crypto.SHA256Digest
import me.onvo.play.json.JSONError
import me.onvo.play.json.JSONValue
import me.onvo.play.json.RawJSON
import me.onvo.play.network.DocumentRules

/**
 * Where the saves of all games live on this device.
 *
 * People who share a phone do not share progress, and a private build never touches the saves of
 * the published game.
 * @param directory inside the files folder of the app, not the cache.
 */
class DeviceStores(
    private val directory: File,
) {
    /** @param account the id of who is signed in. Null for a guest. */
    fun documents(
        game: PlayGame,
        account: String?,
    ) = DeviceDocuments(File(directory, "Documents"), bucket(game, account))

    /** @param account the id of who is signed in. Null for a guest. */
    fun soloSave(
        game: PlayGame,
        account: String?,
    ) = DeviceSoloSave(File(directory, "Solo"), bucket(game, account))

    companion object {
        fun bucket(
            game: PlayGame,
            account: String?,
        ): String = when {
            game.isPreview -> "preview:${game.version ?: 0}:${game.id}"
            account != null -> "account:$account:${game.id}"
            else -> "guest:${game.id}"
        }
    }
}

/**
 * Documents on this device, with the same revisions and limits as account saves. One file per
 * bucket, replaced atomically.
 * @param bucket any name; it separates games, previews and builds from each other.
 * @param now milliseconds since 1970.
 */
class DeviceDocuments(
    directory: File,
    bucket: String,
    private val now: () -> Long = System::currentTimeMillis,
) : DocumentStore {
    private val file = DocumentFile(directory, bucket)

    // One call after the other. Several threads would mix up two changes a game made in a row.
    private val queue = Dispatchers.IO.limitedParallelism(1)

    override suspend fun list(): List<DocumentMeta> = withContext(queue) { file.read().map { it.meta }.sortedBy { it.key } }

    override suspend fun get(key: String): StoredDocument? {
        DocumentRules.checkKey(key)
        val record = withContext(queue) { file.read() }.firstOrNull { it.key == key } ?: return null
        try {
            return StoredDocument(record.meta, RawJSON.validating(record.value))
        } catch (_: JSONError) {
            // The file can be intact around a damaged value. The game may still replace or delete it.
            throw PlayError("storage_unavailable")
        }
    }

    override suspend fun set(
        key: String,
        value: RawJSON,
        revision: String?,
    ): DocumentMeta {
        DocumentRules.checkKey(key)
        if (revision != null) DocumentRules.checkRevision(revision)
        val bytes = DocumentRules.bytesOf(value)
        // The size counts compact text, so that is what the file gets.
        val compact = if (bytes == value.byteCount) value else JSONValue.parse(value, DocumentRules.maxDepth + 1).raw
        val record = DocumentFile.Record(key, UUID.randomUUID().toString(), bytes, timestamp(now()), compact.text)
        return withContext(queue) {
            file.change { records ->
                val place = records.indexOfFirst { it.key == key }
                val old = records.getOrNull(place)
                if (old?.revision != revision) throw PlayError("conflict")
                val total = records.sumOf { it.bytes } - (old?.bytes ?: 0) + bytes
                val isFull = old == null && records.size >= DocumentRules.maxKeys
                if (isFull || total > DocumentRules.maxBucketBytes) throw PlayError("quota_exceeded")
                if (old == null) records += record else records[place] = record
                record.meta
            }
        }
    }

    override suspend fun delete(
        key: String,
        revision: String,
    ) {
        DocumentRules.checkKey(key)
        DocumentRules.checkRevision(revision)
        withContext(queue) {
            file.change { records ->
                if (!records.removeAll { it.key == key && it.revision == revision }) throw PlayError("conflict")
            }
        }
    }

    /** ISO 8601 with milliseconds, like the service writes it. */
    private fun timestamp(millis: Long): String =
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date(millis))
}

/** The solo save as one file with the game's JSON in it. */
class DeviceSoloSave(
    directory: File,
    bucket: String,
) : SoloSaveStore {
    private val file = File(directory, SHA256Digest.hex(bucket.encodeToByteArray()) + ".solo")

    /** Null when there is no save, or when the file does not hold one. */
    override suspend fun load(): RawJSON? = withContext(Dispatchers.IO) {
        try {
            val text = synchronized(lock) { file.readBytes() }.decodeToString()
            RawJSON.validating(text, maxBytes = Int.MAX_VALUE, maxDepth = Int.MAX_VALUE)
        } catch (_: IOException) {
            null
        } catch (_: JSONError) {
            null
        }
    }

    /** A save that cannot be written only costs progress after a restart, so the game goes on. */
    override suspend fun store(save: RawJSON) = withContext(Dispatchers.IO) {
        try {
            synchronized(lock) { AtomicFile.write(save.text.encodeToByteArray(), file) }
        } catch (_: PlayError) {
            // The save before stays.
        }
    }

    override suspend fun clear() {
        withContext(Dispatchers.IO) { synchronized(lock) { file.delete() } }
    }

    private companion object {
        /**
         * A game that is opened again at once reads while the last session still writes. It waits for
         * that write, because it would otherwise go on from the save before.
         */
        val lock = Any()
    }
}
