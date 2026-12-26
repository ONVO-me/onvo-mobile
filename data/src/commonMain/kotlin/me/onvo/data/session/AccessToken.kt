package me.onvo.data.session

import kotlin.io.encoding.Base64
import kotlinx.serialization.json.JsonObject
import me.onvo.data.api.ApiJson
import me.onvo.data.api.JsonRow
import me.onvo.data.http.StorageKeys
import me.onvo.platform.storage.SecureStorage

/**
 * The readable part of an access token. Only the server can judge whether it is genuine. Here it
 * just names an account, and says when a new token is due.
 */
internal class AccessToken private constructor(
    /** The account, "anon" for a guest. */
    val subject: String,
    /** Unix seconds. */
    val expiresAt: Long?,
) {
    fun isAboutToExpire(nowMillis: Long): Boolean = expiresAt != null && nowMillis / 1000 > expiresAt - EARLY_SECONDS

    companion object {
        private const val EARLY_SECONDS = 30
        private val base64 = Base64.UrlSafe.withPadding(Base64.PaddingOption.PRESENT_OPTIONAL)

        fun read(token: String?): AccessToken? {
            val parts = token?.split('.')?.takeIf { it.size == 3 } ?: return null
            return try {
                val claims = JsonRow(ApiJson.parseToJsonElement(base64.decode(parts[1]).decodeToString()) as? JsonObject ?: return null)
                AccessToken(claims.id("sub") ?: return null, claims.long("exp"))
            } catch (_: IllegalArgumentException) {
                null
            }
        }
    }
}

/** Reads the account that is signed in on this device, also before anything is loaded. */
fun accountOf(storage: SecureStorage): () -> String? {
    var known: Pair<String, String?>? = null
    return {
        val token = storage.getString(StorageKeys.ACCESS_TOKEN)?.takeIf { it.isNotEmpty() }
        val last = known
        when {
            token == null -> null
            last?.first == token -> last.second
            else -> AccessToken.read(token)?.subject.also { known = token to it }
        }
    }
}
