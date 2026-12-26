package me.onvo.play.session

import me.onvo.play.contract.DocumentMeta
import me.onvo.play.contract.DocumentStore
import me.onvo.play.contract.PlayError
import me.onvo.play.json.JSONSlices
import me.onvo.play.json.RawJSON
import me.onvo.play.network.DocumentRules
import me.onvo.play.room.RoomRules

/**
 * One storage call of a game. The game names a key and a value; which documents those are is
 * never its choice.
 */
internal class StorageRequest(
    payload: RawJSON?,
) {
    sealed interface Scope {
        /** The player's own documents for this game. */
        data object Own : Scope

        /** The creator's documents for everybody. */
        data object Shared : Scope

        data class Room(
            val collection: String,
        ) : Scope
    }

    /** Checked only when the request runs, so that every mistake counts against the limit. */
    private val fields: JSONSlices = payload?.let { JSONSlices.orNull(it) } ?: throw PlayError("invalid_command")

    val scope: Scope

    /** The group the game believed to be in. */
    val groupScope: String? = fields.string("groupScope")

    init {
        val isShared = fields.string("op").let { it == "sharedList" || it == "sharedGet" }
        scope =
            if (fields.string("scope") == "room") {
                if (isShared) throw PlayError("invalid_command")
                val collection = fields.string("collection")
                if (collection == null || !RoomRules.isCollection(collection)) throw PlayError("validation_failed")
                Scope.Room(collection)
            } else if (isShared) {
                Scope.Shared
            } else {
                Scope.Own
            }
    }

    /** @param store null when there is nothing to read, as for shared documents in a preview. */
    suspend fun run(store: DocumentStore?): RawJSON = when (fields.string("op")) {
        "list", "sharedList" -> RawJSON.arrayOf(store?.list().orEmpty().map { json(it) })
        "get", "sharedGet" -> {
            val key = key()
            store?.get(key)?.let { json(it.meta, it.value) } ?: RawJSON.Null
        }
        "set" -> {
            val key = key()
            val value = field("value")
            // Creating needs an explicit null. A forgotten revision must not create anything.
            val revision = if (field("revision").isNull) null else revision()
            json(writable(store).set(key, value, revision))
        }
        "delete" -> {
            val key = key()
            val revision = revision()
            writable(store).delete(key, revision)
            RawJSON.objectOf("ok" to RawJSON.of(true))
        }
        else -> throw PlayError("invalid_command")
    }

    private fun writable(store: DocumentStore?) = store ?: throw PlayError("invalid_command")

    private fun field(name: String) = fields[name] ?: throw PlayError("validation_failed")

    private fun key(): String {
        val key = fields.string("key") ?: throw PlayError("validation_failed")
        DocumentRules.checkKey(key)
        return key
    }

    private fun revision(): String {
        val revision = fields.string("revision") ?: throw PlayError("validation_failed")
        DocumentRules.checkRevision(revision)
        return revision
    }

    private fun json(
        meta: DocumentMeta,
        value: RawJSON? = null,
    ) = RawJSON.objectOf(
        "key" to RawJSON.of(meta.key),
        "revision" to RawJSON.of(meta.revision),
        "bytes" to RawJSON.of(meta.bytes),
        "updated_at" to RawJSON.of(meta.updatedAt),
        "owner" to meta.owner?.let { RawJSON.of(it) },
        "value" to value,
    )
}
