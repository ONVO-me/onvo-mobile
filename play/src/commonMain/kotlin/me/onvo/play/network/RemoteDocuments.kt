package me.onvo.play.network

import kotlinx.serialization.Serializable
import me.onvo.play.contract.DocumentMeta
import me.onvo.play.contract.DocumentStore
import me.onvo.play.contract.PlayError
import me.onvo.play.contract.StoredDocument
import me.onvo.play.json.JSONSlices
import me.onvo.play.json.RawJSON

/**
 * Documents behind the play service. Everything is checked here first, with the same answers as
 * the service, so a mistake in a game costs no request.
 */
class RemoteDocuments(
    private val isReadOnly: Boolean = false,
    private val request: suspend (suffix: String, method: String, body: RawJSON?) -> RawJSON,
) : DocumentStore {
    @Serializable
    private class Listing(
        val items: List<DocumentMeta>,
    )

    override suspend fun list(): List<DocumentMeta> = request("", "GET", null).decoded<Listing>().items

    override suspend fun get(key: String): StoredDocument? {
        DocumentRules.checkKey(key)
        val document = JSONSlices.orNull(request("/$key", "GET", null))?.get("document") ?: throw PlayError.serviceUnavailable
        if (document.isNull) return null
        val value = JSONSlices.orNull(document)?.get("value") ?: throw PlayError.serviceUnavailable
        return StoredDocument(document.decoded(), value)
    }

    override suspend fun set(
        key: String,
        value: RawJSON,
        revision: String?,
    ): DocumentMeta {
        checkWritable()
        DocumentRules.checkKey(key)
        if (revision != null) DocumentRules.checkRevision(revision)
        DocumentRules.bytesOf(value)
        val body = RawJSON.objectOf("value" to value, "revision" to (revision?.let { RawJSON.of(it) } ?: RawJSON.Null))
        return request("/$key", "PUT", body).decoded()
    }

    override suspend fun delete(
        key: String,
        revision: String,
    ) {
        checkWritable()
        DocumentRules.checkKey(key)
        DocumentRules.checkRevision(revision)
        request("/$key", "DELETE", RawJSON.objectOf("revision" to RawJSON.of(revision)))
    }

    private fun checkWritable() {
        if (isReadOnly) throw PlayError("forbidden")
    }
}
