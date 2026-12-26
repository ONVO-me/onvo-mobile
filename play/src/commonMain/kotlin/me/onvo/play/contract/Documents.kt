package me.onvo.play.contract

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import me.onvo.play.json.RawJSON

@Serializable
data class DocumentMeta(
    val key: String,
    val revision: String,
    val bytes: Int,
    /** ISO 8601, as the service writes it. */
    @SerialName("updated_at") val updatedAt: String,
    /** The owner of a room document. */
    val owner: String? = null,
)

data class StoredDocument(
    val meta: DocumentMeta,
    val value: RawJSON,
)

/**
 * Small JSON documents with optimistic revisions. The same rules apply on the device, in the
 * account and in a room: 64 keys, 128 KiB each, 32 levels deep, and 256 KiB together or 1 MiB
 * in a room collection. Every call throws [PlayError] when it is refused.
 */
interface DocumentStore {
    suspend fun list(): List<DocumentMeta>

    /** Null when the document does not exist. A stored JSON `null` is a document. */
    suspend fun get(key: String): StoredDocument?

    /** A null revision creates. An existing key needs its current revision, or this throws `conflict`. */
    suspend fun set(
        key: String,
        value: RawJSON,
        revision: String?,
    ): DocumentMeta

    suspend fun delete(
        key: String,
        revision: String,
    )
}

/** The one save slot a game uses when it plays alone. */
interface SoloSaveStore {
    suspend fun load(): RawJSON?

    suspend fun store(save: RawJSON)

    suspend fun clear()
}
