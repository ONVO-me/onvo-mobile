package me.onvo.play.network

import me.onvo.play.contract.PlayError
import me.onvo.play.json.JSONError
import me.onvo.play.json.JSONValue
import me.onvo.play.json.RawJSON

/** What a document may look like, on the device, in the account and in a room. The same as on the server. */
object DocumentRules {
    const val maxKeys = 64
    const val maxDocumentBytes = 128 * 1024

    /** All documents of one player in one game. The service allows a room collection more. */
    const val maxBucketBytes = 256 * 1024
    const val maxDepth = 32

    private val key = Regex("[A-Za-z0-9][A-Za-z0-9_.-]{0,63}")
    private val revision = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")

    fun checkKey(key: String) {
        if (!this.key.matches(key)) throw PlayError.validationFailed
    }

    /** A lowercase UUID. */
    fun checkRevision(revision: String) {
        if (!this.revision.matches(revision)) throw PlayError.validationFailed
    }

    /** The size of a value as the service counts it. Throws `validation_failed` above the limits. */
    fun bytesOf(value: RawJSON): Int {
        // Values may be 32 levels below the top, so a scalar can sit inside 32 containers and an
        // empty container one deeper.
        val parsed =
            try {
                JSONValue.parse(value, maxDepth + 1)
            } catch (_: JSONError) {
                throw PlayError.validationFailed
            }
        if (!isAllowed(parsed, 0)) throw PlayError.validationFailed
        val count = parsed.encodedCount
        if (count > maxDocumentBytes) throw PlayError.validationFailed
        return count
    }

    private fun isAllowed(
        value: JSONValue,
        depth: Int,
    ): Boolean = depth <= maxDepth &&
        when (value) {
            is JSONValue.Number -> value.value.isFinite()
            is JSONValue.Array -> value.items.all { isAllowed(it, depth + 1) }
            is JSONValue.Object -> value.members.all { isAllowed(it.value, depth + 1) }
            else -> true
        }
}
